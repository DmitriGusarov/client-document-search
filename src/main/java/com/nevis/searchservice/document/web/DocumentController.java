package com.nevis.searchservice.document.web;

import static com.nevis.searchservice.common.ApiDocs.PROBLEM;
import static com.nevis.searchservice.common.ApiDocs.PROBLEM_JSON;

import com.nevis.searchservice.document.Document;
import com.nevis.searchservice.document.service.DocumentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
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
  @Operation(
      summary = "Add a document to a client",
      description =
          "The document is enriched with a summary, a type and tags, split into chunks and"
              + " embedded, so it can be found by meaning. If enrichment fails it is stored"
              + " without them and stays searchable.",
      requestBody =
          @io.swagger.v3.oas.annotations.parameters.RequestBody(
              content =
                  @Content(
                      examples =
                          @ExampleObject(
                              name = "Utility bill",
                              value =
                                  """
                                  {
                                    "title": "Electricity bill March",
                                    "content": "ewz Elektrizitaetswerk der Stadt Zuerich\\nCustomer: John Doe, Seefeldstrasse 42, 8008 Zuerich\\nBilling period: 1 March to 31 March\\nAmount due: CHF 68.40, payable by 30 April."
                                  }\
                                  """))))
  @ApiResponse(
      responseCode = "201",
      description =
          "The document with its summary, document_type and tags (null and empty when"
              + " enrichment failed).")
  @ApiResponse(
      responseCode = "400",
      description = "Invalid body, content over the length limit, or an id that is not a UUID.",
      content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(ref = PROBLEM)))
  @ApiResponse(
      responseCode = "404",
      description = "No client with this id.",
      content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(ref = PROBLEM)))
  @ApiResponse(
      responseCode = "503",
      description = "The content cannot be embedded: no OpenAI key, or OpenAI failed.",
      content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(ref = PROBLEM)))
  Document create(@PathVariable UUID id, @Valid @RequestBody AddDocumentRequest request) {
    return documentService.create(id, request.title(), request.content());
  }
}
