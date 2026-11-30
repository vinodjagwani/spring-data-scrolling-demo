package com.example.scrolling.customer.controller;

import com.example.scrolling.customer.dto.CustomerFilter;
import com.example.scrolling.customer.dto.KeysetResult;
import com.example.scrolling.customer.dto.OffsetResult;
import com.example.scrolling.customer.dto.PageResult;
import com.example.scrolling.customer.dto.SliceResult;
import com.example.scrolling.customer.service.CustomerExportService;
import com.example.scrolling.customer.service.CustomerQueryService;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

/** Demo API without authentication. A real API must also authorize access to this data. */
@RestController
@RequestMapping("/api/customers")
@RequiredArgsConstructor
class CustomerController {

  private static final int MAX_SIZE = 100;
  private static final int MAX_NAME_LENGTH = 100;
  // Large enough for three names of maximum length after JSON escaping and Base64.
  private static final int MAX_CURSOR_LENGTH = 4096;
  // Deep offsets make the database skip many rows. Use keyset scrolling to go further.
  private static final int MAX_OFFSET = 100_000;
  private static final int MAX_PAGE = 1_000;
  private static final String DEFAULT_SIZE = "10";

  private final CustomerQueryService queryService;
  private final CustomerExportService exportService;

  @GetMapping("/keyset")
  KeysetResult keyset(
      @RequestParam @NotBlank @Size(max = MAX_NAME_LENGTH) final String lastname,
      @RequestParam(required = false) @Size(max = MAX_CURSOR_LENGTH) final @Nullable String cursor,
      @RequestParam(defaultValue = DEFAULT_SIZE) @Min(1) @Max(MAX_SIZE) final int size) {
    return queryService.findByKeyset(lastname, cursor, size);
  }

  @GetMapping("/search")
  KeysetResult search(
      @RequestParam @NotBlank @Size(max = MAX_NAME_LENGTH) final String lastname,
      @RequestParam(required = false) @Size(max = MAX_NAME_LENGTH)
          final @Nullable String firstnamePrefix,
      @RequestParam(required = false) @Size(max = MAX_CURSOR_LENGTH) final @Nullable String cursor,
      @RequestParam(defaultValue = DEFAULT_SIZE) @Min(1) @Max(MAX_SIZE) final int size) {
    return queryService.search(new CustomerFilter(lastname, firstnamePrefix), cursor, size);
  }

  @GetMapping("/offset")
  OffsetResult offset(
      @RequestParam @NotBlank @Size(max = MAX_NAME_LENGTH) final String lastname,
      @RequestParam(required = false) @Min(0) @Max(MAX_OFFSET) final @Nullable Long after,
      @RequestParam(defaultValue = DEFAULT_SIZE) @Min(1) @Max(MAX_SIZE) final int size) {
    return queryService.findByOffset(lastname, after, size);
  }

  @GetMapping("/page")
  PageResult page(
      @RequestParam @NotBlank @Size(max = MAX_NAME_LENGTH) final String lastname,
      @RequestParam(defaultValue = "0") @Min(0) @Max(MAX_PAGE) final int page,
      @RequestParam(defaultValue = DEFAULT_SIZE) @Min(1) @Max(MAX_SIZE) final int size) {
    return queryService.findPage(lastname, page, size);
  }

  @GetMapping("/slice")
  SliceResult slice(
      @RequestParam @NotBlank @Size(max = MAX_NAME_LENGTH) final String lastname,
      @RequestParam(defaultValue = "0") @Min(0) @Max(MAX_PAGE) final int page,
      @RequestParam(defaultValue = DEFAULT_SIZE) @Min(1) @Max(MAX_SIZE) final int size) {
    return queryService.findSlice(lastname, page, size);
  }

  @GetMapping("/export")
  ResponseEntity<StreamingResponseBody> export(
      @RequestParam @NotBlank @Size(max = MAX_NAME_LENGTH) final String lastname) {
    return buildExportResponse(output -> exportService.exportAsJsonLines(lastname, output));
  }

  private ResponseEntity<StreamingResponseBody> buildExportResponse(
      final StreamingResponseBody body) {
    return ResponseEntity.ok().contentType(MediaType.APPLICATION_NDJSON).body(body);
  }
}
