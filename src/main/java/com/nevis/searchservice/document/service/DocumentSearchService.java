package com.nevis.searchservice.document.service;

import com.nevis.searchservice.ai.AiUnavailableException;
import com.nevis.searchservice.ai.EmbeddingGateway;
import com.nevis.searchservice.ai.OpenAiKeyNotSetException;
import com.nevis.searchservice.document.DocumentMatch;
import com.nevis.searchservice.document.DocumentSearchResult;
import com.nevis.searchservice.document.FoundDocument;
import com.nevis.searchservice.document.NearestChunk;
import com.nevis.searchservice.document.repository.DocumentRepository;
import com.nevis.searchservice.document.service.HybridRanking.Fused;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Service;

/**
 * Hybrid document search: a semantic leg over chunk embeddings and a keyword leg over each
 * document's tsv, merged by Reciprocal Rank Fusion. Without a query embedding it is keyword-only.
 */
@Service
@EnableConfigurationProperties(DocumentSearchProperties.class)
public class DocumentSearchService {

  private static final Logger log = LoggerFactory.getLogger(DocumentSearchService.class);

  private final DocumentRepository documentRepository;
  private final EmbeddingGateway embeddingGateway;
  private final DocumentSearchProperties properties;

  DocumentSearchService(
      DocumentRepository documentRepository,
      EmbeddingGateway embeddingGateway,
      DocumentSearchProperties properties) {
    this.documentRepository = documentRepository;
    this.embeddingGateway = embeddingGateway;
    this.properties = properties;
  }

  public DocumentSearchResult search(String q) {
    // Embedded before the repository transaction opens, so no transaction waits on OpenAI.
    float[] vector = embedOrNull(q);
    List<NearestChunk> candidates =
        vector == null
            ? List.of()
            : documentRepository.nearestChunks(
                vector,
                properties.vectorCandidates(),
                properties.vectorChunkScan(),
                properties.efSearch());
    List<Fused> fused =
        HybridRanking.fuse(
            HybridRanking.semanticRanking(candidates, properties.similarityThreshold()),
            documentRepository.keywordRanking(q, properties.keywordCandidates()),
            properties.rrfK(),
            properties.documentLimit());
    Map<UUID, FoundDocument> found =
        documentRepository.findForHits(fused.stream().map(Fused::id).toList(), q).stream()
            .collect(Collectors.toMap(FoundDocument::id, Function.identity()));
    List<DocumentMatch> matches =
        fused.stream()
            .map(hit -> {
              var document = found.get(hit.id());
              return document.toMatch(
                  HybridRanking.chunkSnippet(hit, candidates).orElse(document.headline()),
                  hit.matchedBy());
            })
            .toList();
    return new DocumentSearchResult(matches, vector == null);
  }

  /**
   * Null when q cannot be embedded within the budget: search then runs on keywords alone, so an
   * OpenAI outage costs a search at most the budget.
   */
  private float[] embedOrNull(String q) {
    try {
      return embeddingGateway.embed(q, properties.queryEmbeddingTimeout());
    } catch (OpenAiKeyNotSetException e) {
      // The app warned at startup that the key is not set; a line per search adds nothing.
      return null;
    } catch (AiUnavailableException e) {
      log.warn("Query embedding failed; searching by keyword only: {}", e.getMessage());
      return null;
    }
  }
}
