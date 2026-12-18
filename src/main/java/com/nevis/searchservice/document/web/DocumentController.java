package com.nevis.searchservice.document.web;

import com.nevis.searchservice.document.Document;
import com.nevis.searchservice.document.service.DocumentService;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
class DocumentController {

  private final DocumentService documentService;

  DocumentController(DocumentService documentService) {
    this.documentService = documentService;
  }

  @PostMapping("/clients/{id}/documents")
  @ResponseStatus(HttpStatus.CREATED)
  Document create(@PathVariable UUID id, @Valid @RequestBody AddDocumentRequest request) {
    return documentService.create(id, request.title(), request.content());
  }
}
