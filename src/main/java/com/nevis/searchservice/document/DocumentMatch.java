package com.nevis.searchservice.document;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * A document found by search, without its content: a snippet stands in for it, and matchedBy names
 * the legs that found it ("keyword", "semantic").
 */
public record DocumentMatch(
    UUID id,
    UUID clientId,
    String title,
    String documentType,
    String summary,
    OffsetDateTime createdAt,
    String snippet,
    List<String> matchedBy) {}
