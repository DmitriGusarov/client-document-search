package com.nevis.searchservice.search;

/** One item of the /search list; {@code type} says which entity it carries. */
public sealed interface SearchHit permits ClientHit, DocumentHit {

  String type();
}
