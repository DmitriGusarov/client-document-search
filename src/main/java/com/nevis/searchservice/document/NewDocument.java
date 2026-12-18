package com.nevis.searchservice.document;

import java.util.List;
import java.util.UUID;

/** A document to store; summary and type are null and tags empty when enrichment failed. */
public record NewDocument(
    UUID clientId,
    String title,
    String content,
    String summary,
    String documentType,
    List<String> tags) {

  public NewDocument {
    tags = List.copyOf(tags);
  }
}
