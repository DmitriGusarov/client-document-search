package com.nevis.searchservice.ai;

/** The model could not be used: no key, a failed call, or output the app cannot use. */
public class AiUnavailableException extends RuntimeException {

  public AiUnavailableException(String message) {
    super(message);
  }

  public AiUnavailableException(String message, Throwable cause) {
    super(message, cause);
  }

  static AiUnavailableException noKey() {
    return new AiUnavailableException("OPENAI_API_KEY is not set, so the model is not called.");
  }
}
