package com.nevis.searchservice.search.service;

import com.nevis.searchservice.client.service.ClientSearchService;
import com.nevis.searchservice.search.ClientHit;
import com.nevis.searchservice.search.SearchHit;
import java.util.List;
import org.springframework.stereotype.Service;

/** Assembles the typed /search list: clients first. */
@Service
public class SearchService {

  private final ClientSearchService clientSearchService;

  SearchService(ClientSearchService clientSearchService) {
    this.clientSearchService = clientSearchService;
  }

  public List<SearchHit> search(String q) {
    return clientSearchService.search(q).stream()
        .<SearchHit>map(match -> new ClientHit(match.client(), match.matchedFields()))
        .toList();
  }
}
