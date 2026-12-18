package com.nevis.searchservice.document.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.nevis.searchservice.document.NearestChunk;
import com.nevis.searchservice.document.service.HybridRanking.Fused;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class HybridRankingTest {

  private static final UUID A = id(1);
  private static final UUID B = id(2);
  private static final UUID C = id(3);
  private static final UUID D = id(4);
  private static final UUID E = id(5);

  private static final List<String> SEMANTIC = List.of("semantic");
  private static final List<String> KEYWORD = List.of("keyword");
  private static final List<String> BOTH = List.of("semantic", "keyword");

  @Test
  void ranksADocumentFoundByBothLegsAboveTheFirstOfEitherLeg() {
    var fused = HybridRanking.fuse(List.of(A, C), List.of(B, C), 60, 20);

    assertThat(ids(fused)).first().isEqualTo(C);
  }

  @Test
  void keepsTheOtherLegsOrderWhenOneLegIsEmpty() {
    assertThat(ids(HybridRanking.fuse(List.of(), List.of(C, A, B), 60, 20)))
        .containsExactly(C, A, B);
    assertThat(ids(HybridRanking.fuse(List.of(C, A, B), List.of(), 60, 20)))
        .containsExactly(C, A, B);
  }

  @Test
  void ordersEqualScoresById() {
    // B first semantically, A first by keyword: equal scores, so A (smaller id) leads.
    assertThat(ids(HybridRanking.fuse(List.of(B), List.of(A), 60, 20))).containsExactly(A, B);
  }

  @ParameterizedTest(name = "{0} documents give {1}")
  @CsvSource({"19, 19", "20, 20", "21, 20"})
  void returnsAtMostTheLimit(int documents, int expected) {
    List<UUID> ranked =
        IntStream.rangeClosed(1, documents).mapToObj(HybridRankingTest::id).toList();

    assertThat(HybridRanking.fuse(ranked, List.of(), 60, 20)).hasSize(expected);
  }

  @Test
  void usesKInTheScore() {
    // E is first in one leg; D is fourth in both. 1/(k+1) against 2/(k+4).
    var semantic = List.of(E, A, B, D);
    var keyword = List.of(A, B, C, D);

    List<UUID> withSmallK = ids(HybridRanking.fuse(semantic, keyword, 1, 20));
    List<UUID> withK60 = ids(HybridRanking.fuse(semantic, keyword, 60, 20));

    assertThat(withSmallK.indexOf(E)).isLessThan(withSmallK.indexOf(D));
    assertThat(withK60.indexOf(D)).isLessThan(withK60.indexOf(E));
  }

  @Test
  void countsRanksFromOne() {
    // k = 1: A, first in one leg, scores 1/2; B, second in both, 1/3 + 1/3. Counted from 0, both
    // would score 1 and the id would put A first.
    assertThat(ids(HybridRanking.fuse(List.of(A, B), List.of(C, B), 1, 20))).startsWith(B, A);
  }

  @Test
  void namesTheLegsThatFoundEachDocumentSemanticFirst() {
    var fused = HybridRanking.fuse(List.of(A, B), List.of(B, C), 60, 20);

    assertThat(fused)
        .containsExactly(new Fused(B, BOTH), new Fused(A, SEMANTIC), new Fused(C, KEYWORD));
  }

  @Test
  void scoresADocumentByItsBestChunkOfEitherKind() {
    var candidates =
        List.of(
            chunk(A, "content", "a1", 0.40),
            chunk(B, "content", "b1", 0.35),
            chunk(B, "profile", "b profile", 0.50),
            chunk(A, "content", "a2", 0.31));

    assertThat(HybridRanking.semanticRanking(candidates, 0.30)).containsExactly(B, A);
  }

  @Test
  void ordersEqualSemanticScoresById() {
    var candidates = List.of(chunk(B, "content", "b", 0.40), chunk(A, "content", "a", 0.40));

    assertThat(HybridRanking.semanticRanking(candidates, 0.30)).containsExactly(A, B);
  }

  @ParameterizedTest(name = "best chunk {0} against threshold 0.30: hit = {1}")
  @CsvSource({"0.29, false", "0.30, true", "0.31, true"})
  void makesADocumentASemanticHitWhenItsBestChunkReachesTheThreshold(
      double similarity, boolean hit) {
    var candidates = List.of(chunk(A, "content", "a", similarity), chunk(A, "content", "a", 0.1));

    assertThat(HybridRanking.semanticRanking(candidates, 0.30).contains(A)).isEqualTo(hit);
  }

  @Test
  void givesAKeywordOnlyHitNoChunkSnippetEvenWithAContentChunkAmongTheCandidates() {
    var candidates = List.of(chunk(A, "content", "a's best chunk", 0.10));

    assertThat(HybridRanking.chunkSnippet(new Fused(A, KEYWORD), candidates)).isEmpty();
  }

  @Test
  void givesASemanticHitItsBestContentChunkEvenUnderTheThresholdAndNeverTheProfile() {
    var candidates =
        List.of(
            chunk(A, "profile", "Summary: tags that made it a hit", 0.60),
            chunk(A, "content", "a weaker chunk", 0.05),
            chunk(A, "content", "a's best content chunk", 0.12),
            chunk(B, "content", "another document's chunk", 0.90));

    assertThat(HybridRanking.chunkSnippet(new Fused(A, BOTH), candidates))
        .contains("a's best content chunk");
  }

  @Test
  void givesASemanticHitWithOnlyItsProfileAmongTheCandidatesNoChunkSnippet() {
    var candidates =
        List.of(chunk(A, "profile", "Summary: tags", 0.60), chunk(B, "content", "b", 0.50));

    assertThat(HybridRanking.chunkSnippet(new Fused(A, SEMANTIC), candidates)).isEmpty();
  }

  private static NearestChunk chunk(UUID document, String kind, String content, double score) {
    return new NearestChunk(document, kind, content, score);
  }

  private static List<UUID> ids(List<Fused> fused) {
    return fused.stream().map(Fused::id).toList();
  }

  private static UUID id(int n) {
    return UUID.fromString("00000000-0000-0000-0000-%012d".formatted(n));
  }
}
