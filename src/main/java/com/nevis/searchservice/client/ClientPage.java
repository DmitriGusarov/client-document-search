package com.nevis.searchservice.client;

import java.util.List;

/** One page of client search results, and how many clients match in all. */
public record ClientPage(List<ClientMatch> matches, int total) {}
