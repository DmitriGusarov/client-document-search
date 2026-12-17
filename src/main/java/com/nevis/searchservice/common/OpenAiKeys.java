package com.nevis.searchservice.common;

/**
 * One rule for what counts as a real OpenAI key, shared by the AI gateways and the demo startup
 * check: compose passes {@value #PLACEHOLDER} when the key is missing, and a blank value happens
 * outside compose (ARCHITECTURE.md, "Running without an OpenAI key").
 */
public final class OpenAiKeys {

  public static final String PLACEHOLDER = "not-set";

  private OpenAiKeys() {}

  public static boolean isUsable(String key) {
    return key != null && !key.isBlank() && !key.strip().equals(PLACEHOLDER);
  }
}
