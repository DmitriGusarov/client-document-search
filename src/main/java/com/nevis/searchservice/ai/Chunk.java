package com.nevis.searchservice.ai;

/**
 * One piece of a document to embed and store. {@code content} is stored and shown as a snippet;
 * {@code embeddingText} is what the model sees.
 */
public record Chunk(ChunkKind kind, int index, String content, String embeddingText) {}
