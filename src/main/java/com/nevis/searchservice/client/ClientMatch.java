package com.nevis.searchservice.client;

import java.util.List;

/** A client found by search, with the fields that at least one word matched, in field order. */
public record ClientMatch(Client client, List<String> matchedFields) {}
