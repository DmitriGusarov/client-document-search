package com.nevis.searchservice.common;

import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.apache.tomcat.util.http.InvalidParameterException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Maps the base exceptions to ProblemDetail responses. Extending ResponseEntityExceptionHandler
 * makes Spring MVC's own 400s ProblemDetail too.
 */
@RestControllerAdvice
class ApiExceptionHandler extends ResponseEntityExceptionHandler {

  private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

  @ExceptionHandler(BadRequestException.class)
  ProblemDetail handleBadRequest(BadRequestException exception) {
    return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, exception.getMessage());
  }

  @ExceptionHandler(NotFoundException.class)
  ProblemDetail handleNotFound(NotFoundException exception) {
    return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, exception.getMessage());
  }

  @ExceptionHandler(ConflictException.class)
  ProblemDetail handleConflict(ConflictException exception) {
    return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, exception.getMessage());
  }

  @ExceptionHandler(ServiceUnavailableException.class)
  ProblemDetail handleServiceUnavailable(ServiceUnavailableException exception) {
    return ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, exception.getMessage());
  }

  /** Thrown by Tomcat, not Spring, when it cannot read the parameters, for example q=%zz. */
  @ExceptionHandler(InvalidParameterException.class)
  ProblemDetail handleUnreadableParameters() {
    return ProblemDetail.forStatusAndDetail(
        HttpStatus.BAD_REQUEST, "The request parameters cannot be read.");
  }

  /**
   * Anything no other handler maps, such as a database error. The body says nothing about the
   * cause; the log has the stack trace.
   */
  @ExceptionHandler(Exception.class)
  ProblemDetail handleUnexpected(Exception exception, HttpServletRequest request) {
    log.error("Unexpected error on {} {}", request.getMethod(), request.getRequestURI(), exception);
    return ProblemDetail.forStatusAndDetail(
        HttpStatus.INTERNAL_SERVER_ERROR, "The request failed on the server.");
  }

  /** Names each invalid field as it appears in the JSON body, for example social_links[0]. */
  @Override
  protected ResponseEntity<Object> handleMethodArgumentNotValid(
      MethodArgumentNotValidException exception,
      HttpHeaders headers,
      HttpStatusCode status,
      WebRequest request) {
    List<Map<String, String>> errors =
        exception.getBindingResult().getFieldErrors().stream()
            .map(error ->
                Map.of(
                    "field", toJsonName(error.getField()),
                    "message", String.valueOf(error.getDefaultMessage())))
            .toList();
    exception.getBody().setProperty("errors", errors);
    return super.handleMethodArgumentNotValid(exception, headers, status, request);
  }

  /** socialLinks[0] becomes social_links[0], matching the snake_case JSON body. */
  private static String toJsonName(String field) {
    return field.replaceAll("([A-Z])", "_$1").toLowerCase(Locale.ROOT);
  }
}
