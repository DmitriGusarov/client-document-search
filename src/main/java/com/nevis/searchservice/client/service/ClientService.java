package com.nevis.searchservice.client.service;

import com.nevis.searchservice.client.Client;
import com.nevis.searchservice.client.NewClient;
import com.nevis.searchservice.client.repository.ClientRepository;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

@Service
public class ClientService {

  private final ClientRepository clientRepository;

  ClientService(ClientRepository clientRepository) {
    this.clientRepository = clientRepository;
  }

  /**
   * Stores the client with the email as given. Only the unique index on lower(email) can raise
   * DuplicateKeyException here; other integrity errors are not a conflict and propagate.
   */
  public Client create(NewClient client) {
    try {
      return clientRepository.insert(client);
    } catch (DuplicateKeyException e) {
      throw new DuplicateEmailException();
    }
  }

  /** Throws a 404 exception when no client has this id. */
  public void requireExists(UUID id) {
    if (!clientRepository.exists(id)) {
      throw new ClientNotFoundException(id);
    }
  }
}
