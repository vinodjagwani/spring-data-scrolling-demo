package com.example.scrolling.customer.dto;

/** DTO projection. It must contain every keyset property: here {@code firstname} and {@code id}. */
public record CustomerView(Long id, String firstname, String lastname) {}
