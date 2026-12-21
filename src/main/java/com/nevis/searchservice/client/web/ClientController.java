package com.nevis.searchservice.client.web;

import static com.nevis.searchservice.common.ApiDocs.PROBLEM;
import static com.nevis.searchservice.common.ApiDocs.PROBLEM_JSON;

import com.nevis.searchservice.client.Client;
import com.nevis.searchservice.client.service.ClientService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
class ClientController {

  private final ClientService clientService;

  ClientController(ClientService clientService) {
    this.clientService = clientService;
  }

  @PostMapping("/clients")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(
      summary = "Register a client",
      description = "The email must be unique, ignoring letter case.",
      requestBody =
          @io.swagger.v3.oas.annotations.parameters.RequestBody(
              content =
                  @Content(
                      examples =
                          @ExampleObject(
                              name = "John Doe",
                              value =
                                  """
                                  {
                                    "first_name": "John",
                                    "last_name": "Doe",
                                    "email": "john.doe@neviswealth.com",
                                    "description": "Prefers calls in the morning.",
                                    "social_links": ["https://www.linkedin.com/in/john-doe"]
                                  }\
                                  """))))
  @ApiResponse(responseCode = "201", description = "The client, with its id.")
  @ApiResponse(
      responseCode = "400",
      description =
          "Invalid or malformed body; errors names each invalid field when the JSON parsed.",
      content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(ref = PROBLEM)))
  @ApiResponse(
      responseCode = "409",
      description = "A client with this email exists, ignoring letter case.",
      content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(ref = PROBLEM)))
  Client create(@Valid @RequestBody CreateClientRequest request) {
    return clientService.create(request.toNewClient());
  }
}
