package com.nevis.searchservice.common;

/** A request the API cannot accept; answered with 400. */
public abstract class BadRequestException extends RuntimeException {

  protected BadRequestException(String message) {
    super(message);
  }
}
