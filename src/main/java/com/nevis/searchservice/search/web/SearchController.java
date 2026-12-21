package com.nevis.searchservice.search.web;

import static com.nevis.searchservice.common.ApiDocs.PROBLEM;
import static com.nevis.searchservice.common.ApiDocs.PROBLEM_JSON;

import com.nevis.searchservice.common.NoNulCharacter;
import com.nevis.searchservice.search.SearchHit;
import com.nevis.searchservice.search.service.SearchService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
class SearchController {

  static final String SEARCH_MODE = "X-Search-Mode";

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
          "Clients whose first name, last name, email or description contain every word of q"
              + " (at most 10), then documents found by meaning and by keyword (at most 20).")
  @ApiResponse(
      responseCode = "200",
      description = "Clients first, then documents in fused order.",
      headers =
          @Header(
              name = SEARCH_MODE,
              description =
                  "keyword-only when the query could not be embedded (OpenAI unavailable or no"
                      + " key): documents were found by keyword alone. Absent otherwise.",
              schema = @Schema(type = "string", allowableValues = "keyword-only")),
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
      description = "q is missing, blank, longer than 500 characters or contains U+0000.",
      content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(ref = PROBLEM)))
  ResponseEntity<List<SearchHit>> search(
      @RequestParam @NotBlank @Size(max = 500) @NoNulCharacter String q) {
    var result = searchService.search(q);
    var response = ResponseEntity.ok();
    if (result.keywordOnly()) {
      response.header(SEARCH_MODE, "keyword-only");
    }
    return response.body(result.hits());
  }
}
