package com.nevis.searchservice.document;

import java.util.List;

/** Document hits in fused order; keywordOnly when the query could not be embedded. */
public record DocumentSearchResult(List<DocumentMatch> matches, boolean keywordOnly) {}
