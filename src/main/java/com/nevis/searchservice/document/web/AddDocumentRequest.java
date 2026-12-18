package com.nevis.searchservice.document.web;

import jakarta.validation.constraints.NotBlank;

record AddDocumentRequest(@NotBlank String title, @NotBlank String content) {}
