package com.example.scrolling.customer.dto;

import java.util.List;
import org.jspecify.annotations.Nullable;

/** A {@code null} value means there are no more rows. */
public record OffsetResult(List<CustomerView> items, @Nullable Long nextAfter) {}
