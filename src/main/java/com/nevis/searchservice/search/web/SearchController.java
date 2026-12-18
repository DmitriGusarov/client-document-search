package com.nevis.searchservice.search.web;

import com.nevis.searchservice.search.SearchHit;
import com.nevis.searchservice.search.service.SearchService;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.validation.constraints.NotBlank;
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

  /** A missing q fails parameter binding and a blank q fails method validation: both 400. */
  @GetMapping("/search")
  @ApiResponse(
      responseCode = "200",
      description = "Clients first, then documents in fused order.",
      headers =
          @Header(
              name = SEARCH_MODE,
              description =
                  "keyword-only when the query could not be embedded (OpenAI unavailable or no"
                      + " key): documents were found by keyword alone. Absent otherwise.",
              schema = @Schema(type = "string", allowableValues = "keyword-only")))
  ResponseEntity<List<SearchHit>> search(@RequestParam @NotBlank String q) {
    var result = searchService.search(q);
    var response = ResponseEntity.ok();
    if (result.keywordOnly()) {
      response.header(SEARCH_MODE, "keyword-only");
    }
    return response.body(result.hits());
  }
}
