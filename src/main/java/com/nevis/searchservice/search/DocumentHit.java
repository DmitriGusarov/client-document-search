package com.nevis.searchservice.search;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;
import com.fasterxml.jackson.annotation.JsonUnwrapped;
import com.nevis.searchservice.document.DocumentMatch;

/** A document hit: {@code type}, then the match's fields at the top level. */
@JsonPropertyOrder({"type"})
public record DocumentHit(@JsonUnwrapped DocumentMatch document) implements SearchHit {

  @Override
  @JsonProperty
  public String type() {
    return "document";
  }
}
