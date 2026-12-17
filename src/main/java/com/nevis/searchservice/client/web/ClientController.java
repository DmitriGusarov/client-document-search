package com.nevis.searchservice.client.web;

import com.nevis.searchservice.client.Client;
import com.nevis.searchservice.client.service.ClientService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
class ClientController {

  private final ClientService clientService;

  ClientController(ClientService clientService) {
    this.clientService = clientService;
  }

  @PostMapping("/clients")
  @ResponseStatus(HttpStatus.CREATED)
  Client create(@Valid @RequestBody CreateClientRequest request) {
    return clientService.create(request.toNewClient());
  }
}
