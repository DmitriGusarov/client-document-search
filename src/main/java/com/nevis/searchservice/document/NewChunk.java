package com.nevis.searchservice.document;

/**
 * A chunk to store: its kind ("content" or "profile"), its index within that kind, the text shown
 * as a snippet (without the title prefix) and the vector of the text that was embedded.
 */
public record NewChunk(String kind, int index, String content, float[] embedding) {

  /** The values of the {@code kind} column of {@code document_chunks}. */
  public static final String CONTENT = "content";

  public static final String PROFILE = "profile";
}
