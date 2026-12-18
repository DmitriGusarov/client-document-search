package com.nevis.searchservice.document.service;

import com.nevis.searchservice.common.BadRequestException;

class ContentTooLongException extends BadRequestException {

  ContentTooLongException(int length, int limit) {
    super("Content is " + length + " characters long; the limit is " + limit + ".");
  }
}
