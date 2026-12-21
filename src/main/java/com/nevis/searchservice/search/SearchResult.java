package com.nevis.searchservice.search;

import java.util.List;

/**
 * The /search list; whether document search ran on keywords alone; how many clients match in all;
 * and the client offset of the next page, if there is one.
 */
public record SearchResult(
    List<SearchHit> hits, boolean keywordOnly, int totalClients, Integer nextClientOffset) {}
