package com.nevis.searchservice.fakeai;

import com.nevis.searchservice.ai.EmbeddingGateway;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.List;
import java.util.SplittableRandom;

/**
 * The state behind the fake models (docs/TESTING.md, "Fakes and fixtures"): recorded outputs, a
 * switch that fails the next call, and an opt-in deterministic mode. Spring tests get one shared
 * instance, reset after every test by {@link FakeOpenAiResetListener}.
 */
public final class FakeOpenAi {

  static final String CANNED_ENRICHMENT =
      """
      {"summary": "A document used in a test.", "documentType": "test document", \
      "tags": ["test", "fixture", "deterministic"]}\
      """;

  private static final String RECORD_HINT =
      " Add it to src/test/resources/fixtures/corpus.json and ask the human to run"
          + " ./gradlew recordFixtures -PmissingOnly (a full run only after changing a document,"
          + " the chunking, the enrichment prompt or a model).";

  private final Recordings recordings;
  private boolean deterministic;
  private boolean failNext;
  private boolean failNextEmbedding;
  private int calls;

  public FakeOpenAi(Recordings recordings) {
    this.recordings = recordings;
  }

  public static FakeOpenAi deterministic() {
    var fake = new FakeOpenAi(Recordings.empty());
    fake.useDeterministic();
    return fake;
  }

  /** Makes the next model call throw, as a failed OpenAI request would. */
  public synchronized void failNextCall() {
    failNext = true;
  }

  /** Makes the next embedding call throw, while chat calls keep working. */
  public synchronized void failNextEmbeddingCall() {
    failNextEmbedding = true;
  }

  /** Hash-based vectors and a canned enrichment; only for validation, limit and failure tests. */
  public synchronized void useDeterministic() {
    deterministic = true;
  }

  public synchronized void reset() {
    deterministic = false;
    failNext = false;
    failNextEmbedding = false;
    calls = 0;
  }

  public synchronized int calls() {
    return calls;
  }

  synchronized List<float[]> embeddings(List<String> texts) {
    countCall();
    if (failNextEmbedding) {
      failNextEmbedding = false;
      throw new IllegalStateException(
          "FakeOpenAi failure switch: this embedding call fails on purpose.");
    }
    return texts.stream().map(this::embedding).toList();
  }

  synchronized String chat(String promptKey) {
    countCall();
    if (deterministic) {
      return CANNED_ENRICHMENT;
    }
    String answer = recordings.chat().get(promptKey);
    if (answer == null) {
      throw missing("No recorded chat answer for the prompt: \"" + promptKey + "\".");
    }
    return answer;
  }

  private float[] embedding(String text) {
    if (deterministic) {
      return vectorFor(text);
    }
    float[] vector = recordings.embeddings().get(text);
    if (vector == null) {
      throw missing("No recorded embedding for \"" + text + "\".");
    }
    return vector;
  }

  /**
   * An Error, not a RuntimeException: the gateways turn a RuntimeException into an OpenAI outage,
   * which search and document creation absorb, so a stale recording would pass silently.
   */
  private static AssertionError missing(String what) {
    return new AssertionError(what + RECORD_HINT);
  }

  private void countCall() {
    calls++;
    if (failNext) {
      failNext = false;
      throw new IllegalStateException("FakeOpenAi failure switch: this call fails on purpose.");
    }
  }

  /** A unit-length vector seeded by the text's SHA-256, so the same text always gets it. */
  public static float[] vectorFor(String text) {
    var random = new SplittableRandom(seed(text));
    float[] vector = new float[EmbeddingGateway.DIMENSIONS];
    double norm = 0;
    for (int i = 0; i < EmbeddingGateway.DIMENSIONS; i++) {
      vector[i] = (float) (random.nextDouble() * 2 - 1);
      norm += vector[i] * vector[i];
    }
    float scale = (float) (1 / Math.sqrt(norm));
    for (int i = 0; i < EmbeddingGateway.DIMENSIONS; i++) {
      vector[i] *= scale;
    }
    return vector;
  }

  private static long seed(String text) {
    try {
      byte[] hash =
          MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
      long seed = 0;
      for (int i = 0; i < Long.BYTES; i++) {
        seed = (seed << 8) | (hash[i] & 0xff);
      }
      return seed;
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }
}
