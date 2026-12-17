package com.nevis.searchservice.ai;

import java.util.List;

/** What the chat model says a document is: a summary, a type and 3 to 8 tags. */
public record Enrichment(String summary, String documentType, List<String> tags) {}
