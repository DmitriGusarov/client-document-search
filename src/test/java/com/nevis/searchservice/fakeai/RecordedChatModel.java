package com.nevis.searchservice.fakeai;

import java.util.List;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.openai.OpenAiChatOptions;

/**
 * Spring AI's ChatModel served from {@link FakeOpenAi}, keyed by the whole prompt. Like the real
 * OpenAiChatModel, it offers OpenAI options and refuses a prompt that carries options of any other
 * kind.
 */
public class RecordedChatModel implements ChatModel {

  private final FakeOpenAi fake;

  public RecordedChatModel(FakeOpenAi fake) {
    this.fake = fake;
  }

  @Override
  public ChatOptions getOptions() {
    return OpenAiChatOptions.builder().build();
  }

  @Override
  public ChatResponse call(Prompt prompt) {
    var options = prompt.getOptions();
    if (options != null && !(options instanceof OpenAiChatOptions)) {
      throw new IllegalArgumentException(
          "Prompt options must be OpenAiChatOptions type, as the real model requires; got "
              + options.getClass().getName());
    }
    String answer = fake.chat(Recordings.chatKey(prompt));
    return new ChatResponse(List.of(new Generation(new AssistantMessage(answer))));
  }
}
