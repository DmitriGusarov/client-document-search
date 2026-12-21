package com.nevis.searchservice.document.service;

import com.nevis.searchservice.ai.AiUnavailableException;
import com.nevis.searchservice.ai.Chunk;
import com.nevis.searchservice.ai.Chunker;
import com.nevis.searchservice.ai.EmbeddingGateway;
import com.nevis.searchservice.ai.Enrichment;
import com.nevis.searchservice.ai.EnrichmentGateway;
import com.nevis.searchservice.ai.OpenAiKeyNotSetException;
import com.nevis.searchservice.client.service.ClientService;
import com.nevis.searchservice.document.Document;
import com.nevis.searchservice.document.NewChunk;
import com.nevis.searchservice.document.NewDocument;
import com.nevis.searchservice.document.repository.DocumentRepository;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Service;

/**
 * Adds a document: the length check and the client check come before any model call, the model
 * calls run outside any transaction, and the repository stores everything in one.
 */
@Service
@EnableConfigurationProperties(DocumentProperties.class)
public class DocumentService {

  private static final Logger log = LoggerFactory.getLogger(DocumentService.class);

  private final DocumentRepository documentRepository;
  private final ClientService clientService;
  private final EnrichmentGateway enrichmentGateway;
  private final Chunker chunker;
  private final EmbeddingGateway embeddingGateway;
  private final DocumentProperties properties;

  DocumentService(
      DocumentRepository documentRepository,
      ClientService clientService,
      EnrichmentGateway enrichmentGateway,
      Chunker chunker,
      EmbeddingGateway embeddingGateway,
      DocumentProperties properties) {
    this.documentRepository = documentRepository;
    this.clientService = clientService;
    this.enrichmentGateway = enrichmentGateway;
    this.chunker = chunker;
    this.embeddingGateway = embeddingGateway;
    this.properties = properties;
  }

  public Document create(UUID clientId, String title, String content) {
    int length = content.codePointCount(0, content.length());
    if (length > properties.maxContentLength()) {
      throw new ContentTooLongException(length, properties.maxContentLength());
    }
    clientService.requireExists(clientId);
    Enrichment enrichment = enrich(title, content);
    List<Chunk> chunks = chunker.chunk(title, content, enrichment);
    List<float[]> vectors = embed(title, chunks);
    List<NewChunk> stored =
        IntStream.range(0, chunks.size())
            .mapToObj(i ->
                new NewChunk(
                    switch (chunks.get(i).kind()) {
                      case CONTENT -> NewChunk.CONTENT;
                      case PROFILE -> NewChunk.PROFILE;
                    },
                    chunks.get(i).index(),
                    chunks.get(i).content(),
                    vectors.get(i)))
            .toList();
    var document =
        enrichment == null
            ? new NewDocument(clientId, title, content, null, null, List.of())
            : new NewDocument(
                clientId,
                title,
                content,
                enrichment.summary(),
                enrichment.documentType(),
                enrichment.tags());
    return documentRepository.insert(document, stored);
  }

  /** A failed enrichment is logged and the document is stored without it. */
  private @Nullable Enrichment enrich(String title, String content) {
    try {
      return enrichmentGateway.enrich(title, content);
    } catch (AiUnavailableException e) {
      log.warn(
          "Enrichment failed for \"{}\"; storing it without summary, type and tags: {}",
          title,
          e.getMessage());
      return null;
    }
  }

  /** The caller learns only that embedding failed; the model's error goes to the log. */
  private List<float[]> embed(String title, List<Chunk> chunks) {
    try {
      return embeddingGateway.embed(chunks.stream().map(Chunk::embeddingText).toList());
    } catch (OpenAiKeyNotSetException e) {
      throw new EmbeddingUnavailableException(
          "Documents cannot be added: OPENAI_API_KEY is not set, so the content cannot be"
              + " embedded. Set it in .env and restart the app.");
    } catch (AiUnavailableException e) {
      log.error("Embedding failed for \"{}\"; nothing was stored", title, e);
      throw new EmbeddingUnavailableException(
          "Documents cannot be added right now: the embedding service failed. Please try again"
              + " later.");
    }
  }
}
