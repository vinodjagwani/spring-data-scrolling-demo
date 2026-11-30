package com.example.scrolling.customer.dto;

import java.util.List;

public record SliceResult(List<CustomerView> items, int page, boolean hasNext) {}
