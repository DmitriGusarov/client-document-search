package com.nevis.searchservice.fakeai;

import java.util.List;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;

/** Spring AI's ChatModel served from {@link FakeOpenAi}, keyed by the whole prompt. */
public class RecordedChatModel implements ChatModel {

  private final FakeOpenAi fake;

  public RecordedChatModel(FakeOpenAi fake) {
    this.fake = fake;
  }

  @Override
  public ChatResponse call(Prompt prompt) {
    String answer = fake.chat(Recordings.chatKey(prompt));
    return new ChatResponse(List.of(new Generation(new AssistantMessage(answer))));
  }
}
