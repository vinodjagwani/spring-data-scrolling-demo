package com.example.scrolling.customer.cursor;

import com.example.scrolling.customer.dto.CustomerFilter;
import com.example.scrolling.customer.exception.InvalidCursorException;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.Base64;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.KeysetScrollPosition;
import org.springframework.data.domain.ScrollPosition;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Turns a keyset position into an opaque client token and back. Base64 is not encryption and the
 * token is not signed: clients can read and edit it, so every value is validated. Checking the
 * filter catches accidental reuse for another query; it does not detect deliberate edits. The
 * cursor grants no access: the query filter comes from the request.
 */
@Component
@RequiredArgsConstructor
public class CursorCodec {

  private static final int MAX_NAME_LENGTH = 100;

  private final JsonMapper jsonMapper;

  public String encode(final KeysetScrollPosition position, final CustomerFilter filter) {
    final var cursor = toCursor(position.getKeys(), filter);
    final var json = jsonMapper.writeValueAsBytes(cursor);
    return Base64.getUrlEncoder().withoutPadding().encodeToString(json);
  }

  public KeysetScrollPosition decode(
      final @Nullable String token, final CustomerFilter filter) {
    if (token == null) {
      return ScrollPosition.keyset();
    }
    final var cursor = readCursor(token);
    requireSameFilter(cursor, filter);
    return toPosition(cursor);
  }

  private Cursor toCursor(final Map<String, Object> keys, final CustomerFilter filter) {
    return new Cursor(
        filter.lastname(),
        filter.firstnamePrefix(),
        (String) keys.get("firstname"),
        (Long) keys.get("id"));
  }

  private Cursor readCursor(final String token) {
    try {
      var json = Base64.getUrlDecoder().decode(token);
      return parseCursor(jsonMapper.readTree(json));
    } catch (IllegalArgumentException | JacksonException exception) {
      throw new InvalidCursorException(exception);
    }
  }

  // Reads the tree instead of binding to the record: binding would convert "12" or 12.5 to a Long.
  private Cursor parseCursor(final JsonNode node) {
    return new Cursor(
        requireName(node.path("lastname")),
        optionalName(node.path("firstnamePrefix")),
        requireName(node.path("firstname")),
        requireId(node.path("id")));
  }

  private String requireName(final JsonNode value) {
    if (!value.isString() || value.stringValue().length() > MAX_NAME_LENGTH) {
      throw new IllegalArgumentException("Cursor name is missing, not text or too long");
    }
    return value.stringValue();
  }

  private @Nullable String optionalName(final JsonNode value) {
    return value.isMissingNode() ? null : requireName(value);
  }

  private long requireId(final JsonNode value) {
    if (!value.isIntegralNumber() || !value.canConvertToLong() || value.longValue() < 1) {
      throw new IllegalArgumentException("Cursor id is missing or not a positive integer");
    }
    return value.longValue();
  }

  private void requireSameFilter(final Cursor cursor, final CustomerFilter filter) {
    if (!new CustomerFilter(cursor.lastname(), cursor.firstnamePrefix()).equals(filter)) {
      throw new InvalidCursorException(
          new IllegalArgumentException("Cursor was issued for another filter"));
    }
  }

  private KeysetScrollPosition toPosition(final Cursor cursor) {
    return ScrollPosition.forward(Map.of("firstname", cursor.firstname(), "id", cursor.id()));
  }

  record Cursor(
      String lastname,
      @JsonInclude(JsonInclude.Include.NON_NULL) @Nullable String firstnamePrefix,
      String firstname,
      long id) {}
}
