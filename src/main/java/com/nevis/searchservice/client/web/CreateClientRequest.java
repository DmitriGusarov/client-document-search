package com.nevis.searchservice.client.web;

import com.nevis.searchservice.client.NewClient;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import java.util.List;

record CreateClientRequest(
    @NotBlank String firstName,
    @NotBlank String lastName,
    @NotBlank @Email String email,
    String description,
    List<@NotBlank String> socialLinks) {

  NewClient toNewClient() {
    return new NewClient(firstName, lastName, email, description, socialLinks);
  }
}
