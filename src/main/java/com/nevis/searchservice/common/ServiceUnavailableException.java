package com.nevis.searchservice.common;

/** A dependency the request needs is unavailable; answered with 503. */
public abstract class ServiceUnavailableException extends RuntimeException {

  protected ServiceUnavailableException(String message) {
    super(message);
  }
}
