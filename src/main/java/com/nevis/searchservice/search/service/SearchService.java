package com.nevis.searchservice.search.service;

import com.nevis.searchservice.client.service.ClientSearchService;
import com.nevis.searchservice.document.service.DocumentSearchService;
import com.nevis.searchservice.search.ClientHit;
import com.nevis.searchservice.search.DocumentHit;
import com.nevis.searchservice.search.SearchHit;
import com.nevis.searchservice.search.SearchResult;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;

/** Assembles the typed /search list: clients first, then documents. */
@Service
public class SearchService {

  private final ClientSearchService clientSearchService;
  private final DocumentSearchService documentSearchService;

  SearchService(
      ClientSearchService clientSearchService, DocumentSearchService documentSearchService) {
    this.clientSearchService = clientSearchService;
    this.documentSearchService = documentSearchService;
  }

  public SearchResult search(String q) {
    Stream<SearchHit> clients =
        clientSearchService.search(q).stream()
            .map(match -> new ClientHit(match.client(), match.matchedFields()));
    var documents = documentSearchService.search(q);
    return new SearchResult(
        Stream.concat(clients, documents.matches().stream().map(DocumentHit::new)).toList(),
        documents.keywordOnly());
  }
}
