package com.example.scrolling.customer.dto;

import org.jspecify.annotations.Nullable;

/** Everything that selects rows. A keyset cursor is only valid for the filter that created it. */
public record CustomerFilter(String lastname, @Nullable String firstnamePrefix) {

  public static CustomerFilter byLastname(final String lastname) {
    return new CustomerFilter(lastname, null);
  }
}
