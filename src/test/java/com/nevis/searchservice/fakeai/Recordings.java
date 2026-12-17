package com.nevis.searchservice.fakeai;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;
import org.springframework.ai.chat.prompt.Prompt;
import tools.jackson.databind.json.JsonMapper;

/**
 * Recorded OpenAI outputs, keyed by the exact input: embeddings by text, chat answers by {@link
 * #chatKey(Prompt)}. Sorted maps keep a re-recorded file's diff readable.
 */
public record Recordings(Map<String, float[]> embeddings, Map<String, String> chat) {

  private static final JsonMapper JSON = JsonMapper.builder().build();

  public Recordings {
    embeddings = new TreeMap<>(embeddings);
    chat = new TreeMap<>(chat);
  }

  public static Recordings empty() {
    return new Recordings(Map.of(), Map.of());
  }

  public static Recordings read(Path file) throws IOException {
    return JSON.readValue(Files.readString(file), Recordings.class);
  }

  public void write(Path file) throws IOException {
    Files.writeString(file, JSON.writerWithDefaultPrettyPrinter().writeValueAsString(this) + "\n");
  }

  /**
   * Every message of the prompt with its role, as the model received them. Line breaks are
   * normalized: the output format Spring AI appends may use the platform's line separator, and a
   * recording made on Windows must still match on Linux.
   */
  public static String chatKey(Prompt prompt) {
    return prompt.getInstructions().stream()
        .map(message -> message.getMessageType() + ": " + message.getText())
        .collect(Collectors.joining("\n\n"))
        .replace("\r\n", "\n");
  }
}
