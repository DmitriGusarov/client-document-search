package com.nevis.searchservice.client;

import java.util.List;

/** A client to create. A missing list of social links is stored as an empty one. */
public record NewClient(
    String firstName, String lastName, String email, String description, List<String> socialLinks) {

  public NewClient {
    socialLinks = socialLinks == null ? List.of() : List.copyOf(socialLinks);
  }
}
