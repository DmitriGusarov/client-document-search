package com.nevis.searchservice.common;

/** A resource the request names does not exist; answered with 404. */
public abstract class NotFoundException extends RuntimeException {

  protected NotFoundException(String message) {
    super(message);
  }
}
