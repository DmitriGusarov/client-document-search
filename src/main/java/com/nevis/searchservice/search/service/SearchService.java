package com.nevis.searchservice.search.service;

import com.nevis.searchservice.client.service.ClientSearchService;
import com.nevis.searchservice.document.service.DocumentSearchService;
import com.nevis.searchservice.search.ClientHit;
import com.nevis.searchservice.search.DocumentHit;
import com.nevis.searchservice.search.SearchHit;
import com.nevis.searchservice.search.SearchResult;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;

/**
 * Assembles the typed /search list: one page of clients, then documents on the first page only, so
 * a later page makes no OpenAI call (DECISIONS.md, "Client search is ranked and paged").
 */
@Service
public class SearchService {

  private final ClientSearchService clientSearchService;
  private final DocumentSearchService documentSearchService;

  SearchService(
      ClientSearchService clientSearchService, DocumentSearchService documentSearchService) {
    this.clientSearchService = clientSearchService;
    this.documentSearchService = documentSearchService;
  }

  public SearchResult search(String q, int clientOffset) {
    var page = clientSearchService.search(q, clientOffset);
    Stream<SearchHit> clients =
        page.matches().stream().map(match -> new ClientHit(match.client(), match.matchedFields()));
    int next = clientOffset + clientSearchService.pageSize();
    Integer nextClientOffset = next < page.total() ? next : null;
    if (clientOffset > 0) {
      return new SearchResult(clients.toList(), false, page.total(), nextClientOffset);
    }
    var documents = documentSearchService.search(q);
    return new SearchResult(
        Stream.concat(clients, documents.matches().stream().map(DocumentHit::new)).toList(),
        documents.keywordOnly(),
        page.total(),
        nextClientOffset);
  }
}
