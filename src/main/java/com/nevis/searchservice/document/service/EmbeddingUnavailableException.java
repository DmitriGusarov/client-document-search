package com.nevis.searchservice.document.service;

import com.nevis.searchservice.common.ServiceUnavailableException;

class EmbeddingUnavailableException extends ServiceUnavailableException {

  EmbeddingUnavailableException(String message) {
    super(message);
  }
}
