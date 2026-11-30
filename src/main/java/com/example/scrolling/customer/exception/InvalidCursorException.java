package com.example.scrolling.customer.exception;

import org.springframework.http.HttpStatus;
import org.springframework.web.ErrorResponseException;

public final class InvalidCursorException extends ErrorResponseException {

  public InvalidCursorException(final Throwable cause) {
    super(HttpStatus.BAD_REQUEST, cause);
    setDetail("Invalid cursor");
  }
}
