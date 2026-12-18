package com.nevis.searchservice.document;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * A stored document, as the API returns it: the brief's fields plus the enrichment, which is null
 * (and the tags empty) when enrichment failed.
 */
public record Document(
    UUID id,
    UUID clientId,
    String title,
    String content,
    OffsetDateTime createdAt,
    String summary,
    String documentType,
    List<String> tags) {}
