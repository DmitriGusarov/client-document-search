package com.nevis.searchservice.document;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** A document's fields for a search hit, with a ts_headline excerpt of its content for q. */
public record FoundDocument(
    UUID id,
    UUID clientId,
    String title,
    String documentType,
    String summary,
    OffsetDateTime createdAt,
    String headline) {

  public DocumentMatch toMatch(String snippet, List<String> matchedBy) {
    return new DocumentMatch(
        id, clientId, title, documentType, summary, createdAt, snippet, matchedBy);
  }
}
