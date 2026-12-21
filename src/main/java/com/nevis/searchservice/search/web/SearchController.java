package com.nevis.searchservice.search.web;

import static com.nevis.searchservice.common.ApiDocs.PROBLEM;
import static com.nevis.searchservice.common.ApiDocs.PROBLEM_JSON;

import com.nevis.searchservice.common.NoNulCharacter;
import com.nevis.searchservice.search.SearchHit;
import com.nevis.searchservice.search.service.SearchService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.UriComponentsBuilder;

@RestController
class SearchController {

  static final String SEARCH_MODE = "X-Search-Mode";
  static final String TOTAL_CLIENTS = "X-Total-Clients";

  private final SearchService searchService;

  SearchController(SearchService searchService) {
    this.searchService = searchService;
  }

  /**
   * A missing q fails parameter binding; a blank q, a q over 500 characters or one with U+0000
   * fails method validation: all 400.
   */
  @GetMapping("/search")
  @Operation(
      summary = "Search clients and documents",
      description =
          "Clients whose first name, last name, email or description contain every word of q,"
              + " best matches first, 10 per page (client_offset pages through them); then, on"
              + " the first page only, documents found by meaning and by keyword (at most 20).")
  @ApiResponse(
      responseCode = "200",
      description = "Clients first, then documents in fused order.",
      headers = {
        @Header(
            name = TOTAL_CLIENTS,
            description = "How many clients match q in all, on every page.",
            schema = @Schema(type = "integer")),
        @Header(
            name = HttpHeaders.LINK,
            description =
                "<...&client_offset=N>; rel=\"next\" when more clients match than this page"
                    + " shows. Absent on the last page and when N would pass 1,000.",
            schema = @Schema(type = "string")),
        @Header(
            name = SEARCH_MODE,
            description =
                "keyword-only when the query could not be embedded (OpenAI unavailable or no"
                    + " key): documents were found by keyword alone. Absent otherwise.",
            schema = @Schema(type = "string", allowableValues = "keyword-only"))
      },
      content =
          @Content(
              array = @ArraySchema(schema = @Schema(implementation = SearchHit.class)),
              examples = {
                @ExampleObject(
                    name = "NevisWealth",
                    description = "The brief's client example: the email's domain matches.",
                    value = SearchExamples.NEVIS_WEALTH),
                @ExampleObject(
                    name = "address proof",
                    description =
                        "The brief's document example: the utility bill is found by meaning"
                            + " and by its enrichment tags, the bank statement by meaning.",
                    value = SearchExamples.ADDRESS_PROOF)
              }))
  @ApiResponse(
      responseCode = "400",
      description =
          "q is missing, blank, longer than 500 characters or contains U+0000, or client_offset"
              + " is outside 0 to 1000.",
      content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(ref = PROBLEM)))
  ResponseEntity<List<SearchHit>> search(
      @RequestParam @NotBlank @Size(max = 500) @NoNulCharacter String q,
      @Parameter(description = "Skips this many clients; a multiple of 10 pages through them.")
          @RequestParam(name = "client_offset", defaultValue = "0")
          @Min(0)
          @Max(SearchService.MAX_CLIENT_OFFSET)
          int clientOffset) {
    var result = searchService.search(q, clientOffset);
    var response = ResponseEntity.ok().header(TOTAL_CLIENTS, String.valueOf(result.totalClients()));
    if (result.nextClientOffset() != null) {
      // q as a URI variable: encode() then escapes every reserved character in it, "+" and "&"
      // included; a literal q would keep "+", which the server reads back as a space.
      String next =
          UriComponentsBuilder.fromPath("/search")
              .queryParam("q", "{q}")
              .queryParam("client_offset", result.nextClientOffset())
              .encode()
              .buildAndExpand(q)
              .toUriString();
      response.header(HttpHeaders.LINK, "<" + next + ">; rel=\"next\"");
    }
    if (result.keywordOnly()) {
      response.header(SEARCH_MODE, "keyword-only");
    }
    return response.body(result.hits());
  }
}
