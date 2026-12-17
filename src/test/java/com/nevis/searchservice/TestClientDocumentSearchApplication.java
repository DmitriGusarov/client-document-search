package com.nevis.searchservice;

import org.springframework.boot.SpringApplication;

public class TestClientDocumentSearchApplication {

  public static void main(String[] args) {
    SpringApplication.from(ClientDocumentSearchApplication::main)
        .with(TestcontainersConfiguration.class)
        .run(args);
  }
}
