package com.nevis.searchservice.ai;

/** The model could not be used: no key, a failed call, or output the app cannot use. */
public class AiUnavailableException extends RuntimeException {

  public AiUnavailableException(String message) {
    super(message);
  }

  public AiUnavailableException(String message, Throwable cause) {
    super(message, cause);
  }
}
