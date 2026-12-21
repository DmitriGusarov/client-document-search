package com.nevis.searchservice.fakeai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nevis.searchservice.ai.EmbeddingGateway;
import com.nevis.searchservice.ai.EnrichmentGateway;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.prompt.Prompt;

class FakeOpenAiTest {

  private static final float[] VECTOR = FakeOpenAi.vectorFor("anything");
  private static final Prompt PROMPT = new Prompt("Describe the document.");

  private final FakeOpenAi fake =
      new FakeOpenAi(
          new Recordings(
              Map.of("utility bill", VECTOR),
              Map.of(Recordings.chatKey(PROMPT), "{\"summary\": \"recorded\"}")));

  @Test
  void returnsTheRecordedVectorWhenTheTextWasRecorded() {
    assertThat(new RecordedEmbeddingModel(fake).embed("utility bill")).isEqualTo(VECTOR);
  }

  @Test
  void returnsTheRecordedAnswerWhenThePromptWasRecorded() {
    var response = new RecordedChatModel(fake).call(PROMPT);

    assertThat(response.getResult().getOutput().getText()).isEqualTo("{\"summary\": \"recorded\"}");
  }

  @Test
  void matchesARecordedPromptWhenItsLineBreaksAreWindowsStyle() {
    var windows = new Prompt("First line.\r\nSecond line.");
    var unix = new Prompt("First line.\nSecond line.");

    assertThat(Recordings.chatKey(windows)).isEqualTo(Recordings.chatKey(unix));
  }

  @Test
  void failsOnAnUnrecordedEmbeddingNamingTheText() {
    assertThatThrownBy(() -> new RecordedEmbeddingModel(fake).embed("passport scan"))
        .isInstanceOf(AssertionError.class)
        .hasMessageContaining("\"passport scan\"")
        .hasMessageContaining("recordFixtures");
  }

  @Test
  void failsOnAnUnrecordedPromptNamingItsText() {
    assertThatThrownBy(() -> new RecordedChatModel(fake).call(new Prompt("Something else.")))
        .isInstanceOf(AssertionError.class)
        .hasMessageContaining("Something else.");
  }

  @Test
  void anUnrecordedTextFailsTheTestInsteadOfPassingThroughTheGatewaysAsAnOutage() {
    // The gateways turn a RuntimeException into AiUnavailableException, which search answers with
    // keyword-only results and document creation with "no enrichment": a stale recording would
    // then pass silently. Search embeds q on another thread, which must not wrap the Error either.
    assertThatThrownBy(() ->
            new EmbeddingGateway(new RecordedEmbeddingModel(fake), "test")
                .embed("unrecorded", Duration.ofSeconds(2)))
        .isInstanceOf(AssertionError.class);
    assertThatThrownBy(() ->
            new EmbeddingGateway(new RecordedEmbeddingModel(fake), "test")
                .embed(List.of("unrecorded")))
        .isInstanceOf(AssertionError.class);
    assertThatThrownBy(() ->
            new EnrichmentGateway(new RecordedChatModel(fake), "test")
                .enrich("Unrecorded", "Text."))
        .isInstanceOf(AssertionError.class);
  }

  @Test
  void failsOnlyTheNextCallAfterTheFailureSwitch() {
    var model = new RecordedEmbeddingModel(fake);
    fake.failNextCall();

    assertThatThrownBy(() -> model.embed("utility bill")).isInstanceOf(IllegalStateException.class);
    assertThat(model.embed("utility bill")).isEqualTo(VECTOR);
  }

  @Test
  void failsOnlyTheNextEmbeddingCallAfterTheEmbeddingSwitchAndLeavesChatWorking() {
    var model = new RecordedEmbeddingModel(fake);
    fake.failNextEmbeddingCall();

    assertThat(new RecordedChatModel(fake).call(PROMPT).getResult().getOutput().getText())
        .isEqualTo("{\"summary\": \"recorded\"}");
    assertThatThrownBy(() -> model.embed("utility bill"))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("failure switch");
    assertThat(model.embed("utility bill")).isEqualTo(VECTOR);
  }

  @Test
  void resetClearsTheSwitchesAndDeterministicModeAndTheCallCount() {
    var model = new RecordedEmbeddingModel(fake);
    fake.useDeterministic();
    model.embed("unrecorded");
    fake.failNextCall();
    fake.failNextEmbeddingCall();

    fake.reset();

    assertThat(fake.calls()).isZero();
    assertThat(model.embed("utility bill")).isEqualTo(VECTOR);
    assertThatThrownBy(() -> model.embed("unrecorded")).hasMessageContaining("\"unrecorded\"");
  }

  @Test
  void returnsStableDistinctFullSizeVectorsInDeterministicMode() {
    var model = new RecordedEmbeddingModel(FakeOpenAi.deterministic());

    float[] first = model.embed("passport scan");

    assertThat(first).hasSize(EmbeddingGateway.DIMENSIONS).isEqualTo(model.embed("passport scan"));
    assertThat(first).isNotEqualTo(model.embed("passport scans"));
  }

  @Test
  void returnsAnEnrichmentTheGatewayAcceptsInDeterministicMode() {
    var gateway = new EnrichmentGateway(new RecordedChatModel(FakeOpenAi.deterministic()), "test");

    assertThat(gateway.enrich("Passport scan", "Passport number YA1234567").tags())
        .hasSizeBetween(3, 8);
  }
}
