package com.nevis.searchservice.search;

import java.util.List;

/** The /search list, and whether document search ran on keywords alone. */
public record SearchResult(List<SearchHit> hits, boolean keywordOnly) {}
