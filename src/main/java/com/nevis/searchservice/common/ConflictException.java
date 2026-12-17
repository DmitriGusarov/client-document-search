package com.nevis.searchservice.common;

/** A request that conflicts with stored data; answered with 409. */
public abstract class ConflictException extends RuntimeException {

  protected ConflictException(String message) {
    super(message);
  }
}
