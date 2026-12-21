package com.nevis.searchservice.client.web;

import com.nevis.searchservice.client.NewClient;
import com.nevis.searchservice.common.NoNulCharacter;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;

/** Limits: DECISIONS.md, "Length limits and NUL in request fields". */
record CreateClientRequest(
    @NotBlank @Size(max = 100) @NoNulCharacter String firstName,
    @NotBlank @Size(max = 100) @NoNulCharacter String lastName,
    @NotBlank @Size(max = 254) @Email @NoNulCharacter String email,
    @Size(max = 2000) @NoNulCharacter String description,
    @Size(max = 20) List<@NotBlank @Size(max = 500) @NoNulCharacter String> socialLinks) {

  NewClient toNewClient() {
    return new NewClient(firstName, lastName, email, description, socialLinks);
  }
}
