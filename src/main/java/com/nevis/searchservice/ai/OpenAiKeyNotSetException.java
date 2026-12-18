package com.nevis.searchservice.ai;

/** No usable OpenAI key is configured, so the model was not called. Callers may say so. */
public class OpenAiKeyNotSetException extends AiUnavailableException {

  OpenAiKeyNotSetException() {
    super("OPENAI_API_KEY is not set, so the model is not called.");
  }
}
