package com.nevis.searchservice.search.web;

import com.nevis.searchservice.search.SearchHit;
import com.nevis.searchservice.search.service.SearchService;
import jakarta.validation.constraints.NotBlank;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
class SearchController {

  private final SearchService searchService;

  SearchController(SearchService searchService) {
    this.searchService = searchService;
  }

  /** A missing q fails parameter binding and a blank q fails method validation: both 400. */
  @GetMapping("/search")
  List<SearchHit> search(@RequestParam @NotBlank String q) {
    return searchService.search(q);
  }
}
