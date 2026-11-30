package com.example.scrolling.customer.repository;

import com.example.scrolling.customer.dto.CustomerFilter;
import com.example.scrolling.customer.repository.entity.Customer;
import org.jspecify.annotations.Nullable;
import org.springframework.data.jpa.domain.Specification;

/** Predicates that are combined at runtime, depending on which filters the caller supplies. */
public final class CustomerSpecifications {

  private static final char LIKE_ESCAPE = '\\';

  private CustomerSpecifications() {}

  public static Specification<Customer> matching(final CustomerFilter filter) {
    return hasLastname(filter.lastname()).and(firstnameStartsWith(filter.firstnamePrefix()));
  }

  private static Specification<Customer> hasLastname(final String lastname) {
    return (root, query, builder) -> builder.equal(root.get("lastname"), lastname);
  }

  private static Specification<Customer> firstnameStartsWith(final @Nullable String prefix) {
    if (prefix == null) {
      return Specification.unrestricted();
    }
    return (root, query, builder) ->
        builder.like(root.get("firstname"), toStartsWithPattern(prefix), LIKE_ESCAPE);
  }

  // The caller's text must stay plain text: "%" and "_" are wildcards in LIKE.
  private static String toStartsWithPattern(final String prefix) {
    return prefix.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
  }
}
