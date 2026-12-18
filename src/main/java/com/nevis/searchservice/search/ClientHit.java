package com.nevis.searchservice.search;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;
import com.fasterxml.jackson.annotation.JsonUnwrapped;
import com.nevis.searchservice.client.Client;
import java.util.List;

/** A client hit: {@code type}, the client's own fields at the top level, and matched_fields. */
@JsonPropertyOrder({"type"})
public record ClientHit(@JsonUnwrapped Client client, List<String> matchedFields)
    implements SearchHit {

  @Override
  @JsonProperty
  public String type() {
    return "client";
  }
}
