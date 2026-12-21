package com.nevis.searchservice.document.service;

import com.nevis.searchservice.document.NearestChunk;
import com.nevis.searchservice.document.NewChunk;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The pure part of hybrid document search: semantic ranking from the nearest chunks, Reciprocal
 * Rank Fusion of the two legs, and the choice of a chunk as snippet. Ties are broken by the id's
 * text, which is Postgres's uuid order.
 */
final class HybridRanking {

  static final String SEMANTIC = "semantic";
  static final String KEYWORD = "keyword";

  /** A fused document and the legs that found it, semantic first. */
  record Fused(UUID id, List<String> matchedBy) {}

  private HybridRanking() {}

  /**
   * Documents whose best chunk, of either kind, reaches the threshold, best first. The profile
   * chunk counts here, for ranking only.
   */
  static List<UUID> semanticRanking(List<NearestChunk> candidates, double threshold) {
    Map<UUID, Double> best = new HashMap<>();
    for (var chunk : candidates) {
      best.merge(chunk.documentId(), chunk.similarity(), Math::max);
    }
    return best.entrySet().stream()
        .filter(entry -> entry.getValue() >= threshold)
        .sorted(
            Map.Entry.<UUID, Double>comparingByValue()
                .reversed()
                .thenComparing(entry -> entry.getKey().toString()))
        .map(Map.Entry::getKey)
        .toList();
  }

  /** Reciprocal Rank Fusion: each leg adds 1 / (k + rank), ranks counted from 1. */
  static List<Fused> fuse(List<UUID> semantic, List<UUID> keyword, int k, int limit) {
    Map<UUID, Double> scores = new HashMap<>();
    Map<UUID, List<String>> legs = new LinkedHashMap<>();
    addLeg(semantic, SEMANTIC, k, scores, legs);
    addLeg(keyword, KEYWORD, k, scores, legs);
    return legs.entrySet().stream()
        .sorted(
            Comparator.<Map.Entry<UUID, List<String>>>comparingDouble(
                    entry -> -scores.get(entry.getKey()))
                .thenComparing(entry -> entry.getKey().toString()))
        .limit(limit)
        .map(entry -> new Fused(entry.getKey(), List.copyOf(entry.getValue())))
        .toList();
  }

  private static void addLeg(
      List<UUID> ranked,
      String leg,
      int k,
      Map<UUID, Double> scores,
      Map<UUID, List<String>> legs) {
    for (int i = 0; i < ranked.size(); i++) {
      UUID id = ranked.get(i);
      scores.merge(id, 1.0 / (k + i + 1), Double::sum);
      legs.computeIfAbsent(id, unused -> new ArrayList<>()).add(leg);
    }
  }

  /**
   * A semantic hit's snippet: its best content chunk among the candidates, even one under the
   * threshold. Empty for a keyword-only hit, which shows the matched words instead, and for a hit
   * with no content chunk among the candidates.
   */
  static Optional<String> chunkSnippet(Fused document, List<NearestChunk> candidates) {
    if (!document.matchedBy().contains(SEMANTIC)) {
      return Optional.empty();
    }
    return candidates.stream()
        .filter(chunk -> chunk.documentId().equals(document.id()))
        .filter(chunk -> NewChunk.CONTENT.equals(chunk.kind()))
        .max(Comparator.comparingDouble(NearestChunk::similarity))
        .map(NearestChunk::content);
  }
}
