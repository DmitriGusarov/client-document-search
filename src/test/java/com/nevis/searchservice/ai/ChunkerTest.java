package com.nevis.searchservice.ai;

import static org.assertj.core.api.Assertions.assertThat;

import com.knuddels.jtokkit.Encodings;
import com.knuddels.jtokkit.api.Encoding;
import com.knuddels.jtokkit.api.EncodingType;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class ChunkerTest {

  private static final Encoding CL100K =
      Encodings.newDefaultEncodingRegistry().getEncoding(EncodingType.CL100K_BASE);
  private static final ChunkingProperties DEFAULTS = new ChunkingProperties(400, 50);

  private final Chunker chunker = new Chunker(DEFAULTS);

  @Test
  void keepsAVeryShortContentAsOneChunk() {
    var chunks = chunker.chunk("Note", "Hi", null);

    assertThat(chunks).extracting(Chunk::content).containsExactly("Hi");
  }

  @Test
  void keepsContentOfExactlyTheChunkSizeInOneChunk() {
    String content = words(400);
    assertThat(CL100K.countTokens(content)).isEqualTo(400);

    assertThat(chunker.chunk("T", content, null)).hasSize(1);
  }

  @Test
  void splitsContentOneTokenOverTheChunkSizeIntoTwoChunks() {
    String content = words(401);
    assertThat(CL100K.countTokens(content)).isEqualTo(401);

    assertThat(chunker.chunk("T", content, null)).hasSize(2);
  }

  @Test
  void overlapsNeighbouringChunksByTheConfiguredTokens() {
    var chunks = chunker.chunk("T", words(1000), null);

    assertThat(chunks).hasSizeGreaterThan(2);
    for (int i = 0; i + 1 < chunks.size(); i++) {
      List<String> current = tokens(chunks.get(i).content());
      List<String> next = tokens(chunks.get(i + 1).content());
      assertThat(current).hasSize(400);
      assertThat(next.subList(0, 50)).isEqualTo(current.subList(350, 400));
    }
  }

  @Test
  void followsTheConfiguredChunkSizeAndOverlap() {
    var chunks = new Chunker(new ChunkingProperties(100, 10)).chunk("T", words(300), null);

    List<String> first = tokens(chunks.get(0).content());
    assertThat(first).hasSize(100);
    assertThat(tokens(chunks.get(1).content()).subList(0, 10)).isEqualTo(first.subList(90, 100));
  }

  @Test
  void prefixesTheTitleOnlyToTheEmbeddedTextOfContentChunks() {
    var chunk = chunker.chunk("Electricity bill March", "Amount due: CHF 68.40", null).get(0);

    assertThat(chunk.kind()).isEqualTo(ChunkKind.CONTENT);
    assertThat(chunk.content()).isEqualTo("Amount due: CHF 68.40");
    assertThat(chunk.embeddingText()).isEqualTo("Electricity bill March\n\nAmount due: CHF 68.40");
  }

  @Test
  void keepsLineBreaksInChunkContent() {
    String content = "Customer: Marco Bianchi\nBilling period: March\nAmount due: CHF 68.40";

    assertThat(chunker.chunk("Bill", content, null).get(0).content()).isEqualTo(content);
  }

  /** A chunk cap would not drop the tail: Spring AI folds the rest into one oversized chunk. */
  @Test
  void coversTheContentToItsEndInChunksOfAtMostTheChunkSizeAtTheMaximumLength() {
    String sentence = "The client reviewed the quarterly statement with the advisor. ";
    String body = sentence.repeat(100_000 / sentence.length());
    String content = body + "Final line of the document.";

    var chunks = chunker.chunk("Long", content, null);

    assertThat(chunks.get(chunks.size() - 1).content()).endsWith("Final line of the document.");
    assertThat(chunks)
        .allSatisfy(c -> assertThat(CL100K.countTokens(c.content())).isLessThanOrEqualTo(400));
  }

  @Test
  void addsOneProfileChunkWithoutTheTitleWhenEnrichmentExists() {
    var enrichment =
        new Enrichment(
            "Monthly electricity bill.", "utility bill", List.of("proof of address", "utility"));

    var chunks = chunker.chunk("Electricity bill March", words(500), enrichment);

    assertThat(chunks)
        .filteredOn(c -> c.kind() == ChunkKind.CONTENT)
        .extracting(Chunk::index)
        .containsExactly(0, 1);
    var profile = chunks.get(chunks.size() - 1);
    String expected =
        "Summary: Monthly electricity bill.\n"
            + "Type: utility bill\n"
            + "Tags: proof of address, utility";
    assertThat(profile.kind()).isEqualTo(ChunkKind.PROFILE);
    assertThat(profile.index()).isZero();
    assertThat(profile.content()).isEqualTo(expected);
    assertThat(profile.embeddingText()).isEqualTo(expected);
    assertThat(chunks).filteredOn(c -> c.kind() == ChunkKind.PROFILE).hasSize(1);
  }

  @Test
  void addsNoProfileChunkWithoutEnrichment() {
    assertThat(chunker.chunk("T", "Some content.", null))
        .extracting(Chunk::kind)
        .containsOnly(ChunkKind.CONTENT);
  }

  /**
   * Single-token words in a cycle of 13: a prime, so a chunk boundary shifted by 10 or 50 tokens
   * lands on different words and the overlap assertions can fail.
   */
  private static final List<String> WORDS =
      List.of(
          "apple", "river", "green", "house", "music", "table", "light", "stone", "cloud", "paper",
          "horse", "glass", "bread");

  private static String words(int count) {
    return IntStream.range(0, count)
        .mapToObj(i -> WORDS.get(i % WORDS.size()))
        .collect(Collectors.joining(" "));
  }

  private static List<String> tokens(String text) {
    return Arrays.asList(text.strip().split("\\s+"));
  }
}
