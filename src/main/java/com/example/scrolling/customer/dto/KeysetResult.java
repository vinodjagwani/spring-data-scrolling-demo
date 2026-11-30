package com.example.scrolling.customer.dto;

import java.util.List;
import org.jspecify.annotations.Nullable;

/** A {@code null} cursor means there are no more rows. */
public record KeysetResult(List<CustomerView> items, @Nullable String nextCursor) {}
