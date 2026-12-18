package com.nevis.searchservice.search;

import io.swagger.v3.oas.annotations.media.DiscriminatorMapping;
import io.swagger.v3.oas.annotations.media.Schema;

/** One item of the /search list; {@code type} says which entity it carries. */
@Schema(
    oneOf = {ClientHit.class, DocumentHit.class},
    discriminatorProperty = "type",
    discriminatorMapping = {
      @DiscriminatorMapping(value = "client", schema = ClientHit.class),
      @DiscriminatorMapping(value = "document", schema = DocumentHit.class)
    })
public sealed interface SearchHit permits ClientHit, DocumentHit {

  String type();
}
