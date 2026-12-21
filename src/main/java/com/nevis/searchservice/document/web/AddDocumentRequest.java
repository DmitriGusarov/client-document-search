package com.nevis.searchservice.document.web;

import com.nevis.searchservice.common.NoNulCharacter;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * The content limit is configured, so DocumentService checks it; the title is prefixed to every
 * embedded chunk, so it is capped here (DECISIONS.md, "Length limits and NUL in request fields").
 */
record AddDocumentRequest(
    @NotBlank @Size(max = 300) @NoNulCharacter String title,
    @NotBlank @NoNulCharacter String content) {}
