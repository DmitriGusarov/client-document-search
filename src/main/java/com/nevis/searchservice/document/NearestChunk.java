package com.nevis.searchservice.document;

import java.util.UUID;

/**
 * One of the chunks nearest to a query vector: its document, kind ("content" or "profile"), text,
 * and cosine similarity to the query.
 */
public record NearestChunk(UUID documentId, String kind, String content, double similarity) {}
