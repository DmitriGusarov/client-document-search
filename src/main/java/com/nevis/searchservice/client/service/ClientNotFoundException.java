package com.nevis.searchservice.client.service;

import com.nevis.searchservice.common.NotFoundException;
import java.util.UUID;

class ClientNotFoundException extends NotFoundException {

  ClientNotFoundException(UUID id) {
    super("No client with id " + id + ".");
  }
}
