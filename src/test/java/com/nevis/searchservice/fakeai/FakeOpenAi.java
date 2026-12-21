package com.nevis.searchservice.fakeai;

import com.nevis.searchservice.ai.EmbeddingGateway;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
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
  private Duration stallNextEmbedding = Duration.ZERO;
  private int interruptedStalls;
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

  /**
   * Makes the next embedding call wait this long before answering, as a slow or unreachable OpenAI
   * would. An interrupt ends the wait with an exception.
   */
  public synchronized void stallNextEmbeddingCall(Duration stall) {
    stallNextEmbedding = stall;
  }

  /** Hash-based vectors and a canned enrichment; only for validation, limit and failure tests. */
  public synchronized void useDeterministic() {
    deterministic = true;
  }

  public synchronized void reset() {
    deterministic = false;
    failNext = false;
    failNextEmbedding = false;
    stallNextEmbedding = Duration.ZERO;
    interruptedStalls = 0;
    calls = 0;
  }

  /**
   * Waits up to the given time for a stalled call to be interrupted, as a caller that gave up
   * should do, and says whether one was.
   */
  public synchronized boolean awaitInterruptedStall(Duration within) throws InterruptedException {
    long deadline = System.nanoTime() + within.toNanos();
    while (interruptedStalls == 0) {
      long left = deadline - System.nanoTime();
      if (left <= 0) {
        return false;
      }
      wait(Math.max(1, left / 1_000_000));
    }
    return true;
  }

  public synchronized int calls() {
    return calls;
  }

  /** Not synchronized: a stalled call must not block the other calls on the lock. */
  List<float[]> embeddings(List<String> texts) {
    stall(takeEmbeddingStall());
    return answerEmbeddings(texts);
  }

  private synchronized Duration takeEmbeddingStall() {
    Duration stall = stallNextEmbedding;
    stallNextEmbedding = Duration.ZERO;
    return stall;
  }

  private void stall(Duration stall) {
    if (stall.isZero()) {
      return;
    }
    try {
      Thread.sleep(stall);
    } catch (InterruptedException e) {
      recordInterruptedStall();
      Thread.currentThread().interrupt();
      throw new IllegalStateException("FakeOpenAi stall: interrupted while waiting.", e);
    }
  }

  private synchronized void recordInterruptedStall() {
    interruptedStalls++;
    notifyAll();
  }

  private synchronized List<float[]> answerEmbeddings(List<String> texts) {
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

  /**
   * A unit vector between the query and an unrelated text's vector, for tests that need a known
   * similarity order: the more weight on the other text, the less similar to the query.
   */
  public static float[] near(float[] query, String other, double weight) {
    float[] noise = vectorFor(other);
    float[] mixed = new float[query.length];
    double norm = 0;
    for (int i = 0; i < query.length; i++) {
      mixed[i] = (float) ((1 - weight) * query[i] + weight * noise[i]);
      norm += mixed[i] * mixed[i];
    }
    float scale = (float) (1 / Math.sqrt(norm));
    for (int i = 0; i < mixed.length; i++) {
      mixed[i] *= scale;
    }
    return mixed;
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
