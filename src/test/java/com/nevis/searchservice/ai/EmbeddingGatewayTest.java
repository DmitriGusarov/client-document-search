package com.nevis.searchservice.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nevis.searchservice.fakeai.FakeOpenAi;
import com.nevis.searchservice.fakeai.RecordedEmbeddingModel;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

@ExtendWith(OutputCaptureExtension.class)
class EmbeddingGatewayTest {

  private final FakeOpenAi fake = FakeOpenAi.deterministic();

  @ParameterizedTest(name = "key [{0}]")
  @ValueSource(strings = {"", "not-set"})
  void failsFastWithoutAModelCallWhenTheKeyIsNotUsable(String key) {
    var gateway = new EmbeddingGateway(new RecordedEmbeddingModel(fake), key);

    assertThatThrownBy(() -> gateway.embed(List.of("text")))
        .isInstanceOf(AiUnavailableException.class)
        .hasMessageContaining("OPENAI_API_KEY");
    assertThatThrownBy(() -> gateway.embed("text", Duration.ofSeconds(2)))
        .isInstanceOf(OpenAiKeyNotSetException.class);
    assertThat(fake.calls()).isZero();
  }

  @Test
  void warnsOnceAtStartupWhenTheKeyIsNotUsable(CapturedOutput output) {
    new EmbeddingGateway(new RecordedEmbeddingModel(fake), "not-set");

    assertThat(output).containsOnlyOnce("OPENAI_API_KEY is not set");
  }

  @Test
  void staysQuietAtStartupWithAUsableKey(CapturedOutput output) {
    new EmbeddingGateway(new RecordedEmbeddingModel(fake), "sk-real-looking");

    assertThat(output).doesNotContain("OPENAI_API_KEY");
  }

  @Test
  void returnsOneVectorPerTextInInputOrder() {
    var gateway = new EmbeddingGateway(new RecordedEmbeddingModel(fake), "test");

    var vectors = gateway.embed(List.of("first", "second", "third"));

    assertThat(vectors)
        .containsExactly(
            FakeOpenAi.vectorFor("first"),
            FakeOpenAi.vectorFor("second"),
            FakeOpenAi.vectorFor("third"));
  }

  @Test
  void failsWhenTheModelReturnsFewerVectorsThanTexts() {
    var gateway =
        new EmbeddingGateway(answering(List.of(new float[EmbeddingGateway.DIMENSIONS])), "test");

    assertThatThrownBy(() -> gateway.embed(List.of("a", "b")))
        .isInstanceOf(AiUnavailableException.class)
        .hasMessageContaining("1 vectors for 2 texts");
  }

  @ParameterizedTest(name = "{0} dimensions")
  @ValueSource(ints = {1535, 1537})
  void failsWhenAVectorHasTheWrongDimension(int dimensions) {
    var gateway = new EmbeddingGateway(answering(List.of(new float[dimensions])), "test");

    assertThatThrownBy(() -> gateway.embed(List.of("a")))
        .isInstanceOf(AiUnavailableException.class)
        .hasMessageContaining(dimensions + " dimensions");
  }

  @Test
  void throwsAiUnavailableWhenTheModelCallFails() {
    var gateway = new EmbeddingGateway(new RecordedEmbeddingModel(fake), "test");
    fake.failNextCall();

    assertThatThrownBy(() -> gateway.embed(List.of("text")))
        .isInstanceOf(AiUnavailableException.class)
        .hasCauseInstanceOf(IllegalStateException.class);
  }

  @Test
  void returnsTheVectorWhenTheModelAnswersWithinTheBudget() {
    var gateway = new EmbeddingGateway(new RecordedEmbeddingModel(fake), "test");

    assertThat(gateway.embed("text", Duration.ofSeconds(2)))
        .isEqualTo(FakeOpenAi.vectorFor("text"));
  }

  @Test
  void givesUpAfterTheBudgetAndInterruptsTheStalledCall() throws InterruptedException {
    var gateway = new EmbeddingGateway(new RecordedEmbeddingModel(fake), "test");
    fake.stallNextEmbeddingCall(Duration.ofSeconds(30));

    // A second, so the stall has surely started before the budget runs out, even on a busy machine.
    long start = System.nanoTime();
    assertThatThrownBy(() -> gateway.embed("text", Duration.ofSeconds(1)))
        .isInstanceOf(AiUnavailableException.class)
        .hasMessage("The embedding took longer than 1000 ms.");
    assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(5));
    // Not left sleeping in the background: an outage must not pile up abandoned calls.
    assertThat(fake.awaitInterruptedStall(Duration.ofSeconds(1))).isTrue();
    assertThat(gateway.embed("next", Duration.ofSeconds(2)))
        .isEqualTo(FakeOpenAi.vectorFor("next"));
  }

  /** For example on shutdown: the search ends as an outage and the interrupt is kept. */
  @Test
  void throwsAiUnavailableAndKeepsTheInterruptWhenTheWaitingThreadIsInterrupted() {
    var gateway = new EmbeddingGateway(new RecordedEmbeddingModel(fake), "test");
    fake.stallNextEmbeddingCall(Duration.ofSeconds(30));

    Thread.currentThread().interrupt();
    try {
      assertThatThrownBy(() -> gateway.embed("text", Duration.ofSeconds(2)))
          .isInstanceOf(AiUnavailableException.class)
          .hasMessage("Interrupted while waiting for the embedding.");
      assertThat(Thread.currentThread().isInterrupted()).isTrue();
    } finally {
      Thread.interrupted();
    }
  }

  @Test
  void throwsAiUnavailableFromTheBudgetedCallWhenTheModelCallFails() {
    var gateway = new EmbeddingGateway(new RecordedEmbeddingModel(fake), "test");
    fake.failNextCall();

    assertThatThrownBy(() -> gateway.embed("text", Duration.ofSeconds(2)))
        .isInstanceOf(AiUnavailableException.class)
        .hasMessageStartingWith("Embedding failed:")
        .hasCauseInstanceOf(IllegalStateException.class);
  }

  /** A model that answers every request with the given vectors, whatever it was asked. */
  private static EmbeddingModel answering(List<float[]> vectors) {
    return new EmbeddingModel() {
      @Override
      public EmbeddingResponse call(EmbeddingRequest request) {
        return new EmbeddingResponse(
            vectors.stream().map(v -> new Embedding(v, vectors.indexOf(v))).toList());
      }

      @Override
      public float[] embed(Document document) {
        throw new UnsupportedOperationException();
      }
    };
  }
}
