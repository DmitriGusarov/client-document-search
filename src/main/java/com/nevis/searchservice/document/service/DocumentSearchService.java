package com.nevis.searchservice.document.service;

import com.nevis.searchservice.document.DocumentMatch;
import com.nevis.searchservice.document.repository.DocumentRepository;
import java.util.List;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Service;

/** Document search: the keyword leg, full-text search over each document's tsv. */
@Service
@EnableConfigurationProperties(DocumentSearchProperties.class)
public class DocumentSearchService {

  private final DocumentRepository documentRepository;
  private final DocumentSearchProperties properties;

  DocumentSearchService(
      DocumentRepository documentRepository, DocumentSearchProperties properties) {
    this.documentRepository = documentRepository;
    this.properties = properties;
  }

  public List<DocumentMatch> search(String q) {
    return documentRepository.searchByKeyword(q, properties.documentLimit());
  }
}
