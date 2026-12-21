package com.nevis.searchservice.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nevis.searchservice.fakeai.FakeOpenAi;
import com.nevis.searchservice.fakeai.RecordedChatModel;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;

class EnrichmentGatewayTest {

  @Test
  void sendsTheInstructionsTheTitleAndTheWholeContentToTheModel() {
    var sent = new AtomicReference<Prompt>();
    ChatModel model =
        prompt -> {
          sent.set(prompt);
          return answer(json("s", "t", tags(3)));
        };
    String content = "Line one of the bill.\nLine two.\n".repeat(500) + "Last line.";

    new EnrichmentGateway(model, "test").enrich("Electricity bill", content);

    assertThat(sent.get().getSystemMessage().getText()).isEqualTo(EnrichmentGateway.INSTRUCTIONS);
    assertThat(sent.get().getUserMessage().getText())
        .startsWith("Title: Electricity bill\n\nContent:\n" + content);
  }

  @Test
  void returnsTheEnrichmentWhenTheOutputIsValid() {
    var enrichment =
        gatewayAnswering(json("Monthly electricity bill.", "utility bill", tags(3)))
            .enrich("Electricity bill", "Amount due: CHF 68.40");

    assertThat(enrichment)
        .isEqualTo(new Enrichment("Monthly electricity bill.", "utility bill", tags(3)));
  }

  @ParameterizedTest(name = "{0} tags")
  @ValueSource(ints = {3, 8})
  void acceptsThreeToEightTags(int count) {
    var enrichment = gatewayAnswering(json("s", "t", tags(count))).enrich("T", "C");

    assertThat(enrichment.tags()).hasSize(count);
  }

  @ParameterizedTest(name = "{0} tags")
  @ValueSource(ints = {2, 9})
  void rejectsFewerThanThreeOrMoreThanEightTags(int count) {
    var gateway = gatewayAnswering(json("s", "t", tags(count)));

    assertThatThrownBy(() -> gateway.enrich("T", "C"))
        .isInstanceOf(AiUnavailableException.class)
        .hasMessageContaining(count + " tags");
  }

  @Test
  void rejectsABlankSummary() {
    assertInvalid(json(" ", "t", tags(3)), "summary");
  }

  @Test
  void rejectsABlankDocumentType() {
    assertInvalid(json("s", "", tags(3)), "document type");
  }

  @Test
  void rejectsABlankTag() {
    assertInvalid(json("s", "t", List.of("a", " ", "c")), "blank tag");
  }

  @ParameterizedTest(name = "{0}")
  @ValueSource(
      strings = {
        "null",
        "{\"documentType\": \"t\", \"tags\": [\"a\", \"b\", \"c\"]}",
        "{\"summary\": \"s\", \"tags\": [\"a\", \"b\", \"c\"]}",
        "{\"summary\": \"s\", \"documentType\": \"t\"}",
        "{\"summary\": \"s\", \"documentType\": \"t\", \"tags\": [\"a\", null, \"c\"]}"
      })
  void rejectsOutputWithAMissingOrNullField(String output) {
    var gateway = gatewayAnswering(output);

    assertThatThrownBy(() -> gateway.enrich("T", "C")).isInstanceOf(AiUnavailableException.class);
  }

  @Test
  void rejectsOutputThatIsNotJson() {
    var gateway = gatewayAnswering("Sorry, I cannot help with that.");

    assertThatThrownBy(() -> gateway.enrich("T", "C")).isInstanceOf(AiUnavailableException.class);
  }

  @Test
  void throwsAiUnavailableWhenTheModelCallFails() {
    var fake = FakeOpenAi.deterministic();
    fake.failNextCall();

    assertThatThrownBy(
            () -> new EnrichmentGateway(new RecordedChatModel(fake), "test").enrich("T", "C"))
        .isInstanceOf(AiUnavailableException.class)
        .hasCauseInstanceOf(IllegalStateException.class);
  }

  @ParameterizedTest(name = "key [{0}]")
  @ValueSource(strings = {"", "not-set"})
  void failsFastWithoutAModelCallWhenTheKeyIsNotUsable(String key) {
    var fake = FakeOpenAi.deterministic();
    var gateway = new EnrichmentGateway(new RecordedChatModel(fake), key);

    assertThatThrownBy(() -> gateway.enrich("T", "C"))
        .isInstanceOf(AiUnavailableException.class)
        .hasMessageContaining("OPENAI_API_KEY");
    assertThat(fake.calls()).isZero();
  }

  private void assertInvalid(String output, String problem) {
    assertThatThrownBy(() -> gatewayAnswering(output).enrich("T", "C"))
        .isInstanceOf(AiUnavailableException.class)
        .hasMessageContaining(problem);
  }

  /** A model that gives this exact output, valid or not, which the fakes cannot. */
  private static EnrichmentGateway gatewayAnswering(String output) {
    return new EnrichmentGateway(prompt -> answer(output), "test");
  }

  private static ChatResponse answer(String text) {
    return new ChatResponse(List.of(new Generation(new AssistantMessage(text))));
  }

  private static List<String> tags(int count) {
    return IntStream.rangeClosed(1, count).mapToObj(i -> "tag " + i).toList();
  }

  private static String json(String summary, String type, List<String> tags) {
    return """
    {"summary": "%s", "documentType": "%s", "tags": [%s]}\
    """
        .formatted(
            summary,
            type,
            tags.stream().map(t -> "\"" + t + "\"").collect(Collectors.joining(", ")));
  }
}
