package com.example.scrolling.customer.dto;

import java.util.List;

public record PageResult(
    List<CustomerView> items, int page, long totalElements, int totalPages, boolean hasNext) {}
