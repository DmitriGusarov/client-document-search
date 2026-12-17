package com.nevis.searchservice.client.service;

import com.nevis.searchservice.common.ConflictException;

class DuplicateEmailException extends ConflictException {

  DuplicateEmailException() {
    super("A client with this email already exists.");
  }
}
