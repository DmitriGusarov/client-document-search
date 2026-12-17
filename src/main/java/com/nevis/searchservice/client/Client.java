package com.nevis.searchservice.client;

import java.util.List;
import java.util.UUID;

/** A stored client, as the API returns it. */
public record Client(
    UUID id,
    String firstName,
    String lastName,
    String email,
    String description,
    List<String> socialLinks) {}
