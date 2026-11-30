package com.example.scrolling.customer.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest
@AutoConfigureMockMvc
class CustomerControllerTest {

  @Autowired private MockMvc mockMvc;
  @Autowired private JsonMapper jsonMapper;
  @Autowired private JdbcClient jdbcClient;

  @AfterEach
  void deleteInsertedCustomers() {
    jdbcClient.sql("DELETE FROM customer WHERE lastname NOT IN ('Doe', 'Smith')").update();
  }

  @Test
  @DisplayName("Following nextCursor returns all 95 customers once and then stops")
  void testFollowingCursorReturnsAllCustomers() throws Exception {
    final var ids = collectIdsByFollowingCursor(40);

    assertThat(ids).hasSize(95).doesNotHaveDuplicates();
  }

  @ParameterizedTest
  @ValueSource(strings = {"not base64!", "bm90LWpzb24", "bnVsbA", "e30"})
  @DisplayName("A cursor that is malformed or incomplete is rejected with 400")
  void testInvalidCursorIsRejected(final String cursor) throws Exception {
    final var call = aKeysetRequest(10).param("cursor", cursor);

    final var result = mockMvc.perform(call);

    result
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.detail").value("Invalid cursor"));
  }

  @Test
  @DisplayName("A cursor with a wrong value type is rejected with 400")
  void testWronglyTypedCursorIsRejected() throws Exception {
    final var cursor = anEncodedCursor("{\"firstname\":\"Bob\",\"id\":\"abc\"}");

    final var result = mockMvc.perform(aKeysetRequest(10).param("cursor", cursor));

    result.andExpect(status().isBadRequest());
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "{\"lastname\":\"Doe\",\"firstname\":\"Bob\",\"id\":\"12\"}",
        "{\"lastname\":\"Doe\",\"firstname\":\"Bob\",\"id\":12.5}",
        "{\"lastname\":\"Doe\",\"firstname\":\"Bob\",\"id\":0}",
        "{\"lastname\":\"Doe\",\"firstname\":\"Bob\",\"id\":99999999999999999999}",
        "{\"lastname\":\"Doe\",\"firstname\":123,\"id\":12}",
        "{\"lastname\":\"Doe\",\"firstname\":true,\"id\":12}",
        "{\"lastname\":\"Doe\",\"firstnamePrefix\":5,\"firstname\":\"Bob\",\"id\":12}",
        "[]"
      })
  @DisplayName("A cursor with a wrong JSON type or an id out of range is rejected with 400")
  void testLooselyTypedCursorIsRejected(final String json) throws Exception {
    final var call = aKeysetRequest(10).param("cursor", anEncodedCursor(json));

    final var result = mockMvc.perform(call);

    result.andExpect(status().isBadRequest());
  }

  @Test
  @DisplayName("A cursor with a firstname longer than the column is rejected with 400")
  void testOverlongFirstnameCursorIsRejected() throws Exception {
    final var cursor = anEncodedCursor(aCursorJson("Doe", "a".repeat(101)));

    final var result = mockMvc.perform(aKeysetRequest(10).param("cursor", cursor));

    result.andExpect(status().isBadRequest());
  }

  @Test
  @DisplayName("A cursor issued for one lastname is rejected for another lastname")
  void testCursorCannotBeReusedForAnotherLastname() throws Exception {
    final var cursor = fetch(aKeysetRequest(10)).path("nextCursor").asString();

    final var result = mockMvc.perform(aKeysetRequestFor("Smith", 10).param("cursor", cursor));

    result
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.detail").value("Invalid cursor"));
  }

  @Test
  @DisplayName("A cursor issued for the longest allowed non-ASCII names is accepted again")
  void testCursorForLongestNamesIsAccepted() throws Exception {
    final var longName = "€".repeat(100);
    insertCustomers(longName, longName, 2);
    final var cursor = fetch(aKeysetRequestFor(longName, 1)).path("nextCursor").asString();

    final var result = mockMvc.perform(aKeysetRequestFor(longName, 1).param("cursor", cursor));

    result.andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(1));
  }

  @ParameterizedTest
  @CsvSource({
    "/api/customers/offset, after, 100001",
    "/api/customers/offset, after, 3000000000",
    "/api/customers/page, page, 1001",
    "/api/customers/page, page, 2147483647",
    "/api/customers/slice, page, 1001"
  })
  @DisplayName("An offset or page number above the limit is rejected with 400")
  void testTooLargeOffsetOrPageIsRejected(
      final String path, final String parameter, final String value) throws Exception {
    final var result = mockMvc.perform(aDoeRequest(path).param(parameter, value));

    result.andExpect(status().isBadRequest());
  }

  @ParameterizedTest
  @ValueSource(strings = {"keyset", "search", "offset", "page", "slice", "export"})
  @DisplayName("A lastname longer than the column is rejected with 400")
  void testOverlongLastnameIsRejected(final String endpoint) throws Exception {
    final var call = get("/api/customers/" + endpoint).param("lastname", "a".repeat(101));

    final var result = mockMvc.perform(call);

    result.andExpect(status().isBadRequest());
  }

  @ParameterizedTest
  @CsvSource({"B, 19", "Bo, 19", "Z, 0", "b, 0", "%, 0", "_, 0", "_ob, 0", "\\, 0"})
  @DisplayName("Search follows its cursor over rows whose firstname starts with the plain prefix")
  void testSearchFiltersByPlainFirstnamePrefix(final String prefix, final int expected)
      throws Exception {
    final var ids = collectIds(() -> aSearchRequest(prefix, 7));

    assertThat(ids).hasSize(expected).doesNotHaveDuplicates();
  }

  @Test
  @DisplayName("Search without a prefix returns every customer with the lastname")
  void testSearchWithoutPrefixReturnsAll() throws Exception {
    final var ids = collectIds(() -> aDoeRequest("/api/customers/search").param("size", "40"));

    assertThat(ids).hasSize(95).doesNotHaveDuplicates();
  }

  @ParameterizedTest
  @ValueSource(strings = {"C", "Bo", ""})
  @DisplayName("A search cursor is rejected when the prefix changes")
  void testSearchCursorCannotBeReusedForAnotherPrefix(final String otherPrefix) throws Exception {
    final var cursor = fetch(aSearchRequest("B", 5)).path("nextCursor").asString();

    final var result = mockMvc.perform(aSearchRequest(otherPrefix, 5).param("cursor", cursor));

    result.andExpect(status().isBadRequest());
  }

  @Test
  @DisplayName("A cursor from an unfiltered query is rejected once a prefix is added")
  void testUnfilteredCursorIsRejectedWithPrefix() throws Exception {
    final var cursor = fetch(aKeysetRequest(5)).path("nextCursor").asString();

    final var result = mockMvc.perform(aSearchRequest("B", 5).param("cursor", cursor));

    result.andExpect(status().isBadRequest());
  }

  @Test
  @DisplayName("A search cursor with the longest non-ASCII filter and sort values is accepted")
  void testSearchCursorForLongestValuesIsAccepted() throws Exception {
    final var longName = "€".repeat(100);
    insertCustomers(longName, longName, 2);
    final var cursor =
        fetch(aSearchRequestFor(longName, longName, 1)).path("nextCursor").asString();

    final var result =
        mockMvc.perform(aSearchRequestFor(longName, longName, 1).param("cursor", cursor));

    result.andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(1));
  }

  @Test
  @DisplayName("A search prefix longer than the column is rejected with 400")
  void testOverlongSearchPrefixIsRejected() throws Exception {
    final var result = mockMvc.perform(aSearchRequest("a".repeat(101), 5));

    result.andExpect(status().isBadRequest());
  }

  @ParameterizedTest
  @ValueSource(ints = {0, 101})
  @DisplayName("A window size outside 1 to 100 is rejected with 400")
  void testSizeOutOfRangeIsRejected(final int size) throws Exception {
    final var result = mockMvc.perform(aKeysetRequest(size));

    result.andExpect(status().isBadRequest());
  }

  @Test
  @DisplayName("Offset endpoint returns the zero-based position of the last row as nextAfter")
  void testOffsetEndpointReturnsNextAfter() throws Exception {
    final var call = aDoeRequest("/api/customers/offset").param("after", "9");

    final var result = mockMvc.perform(call);

    result.andExpect(status().isOk()).andExpect(jsonPath("$.nextAfter").value(19));
  }

  @Test
  @DisplayName("Page endpoint returns totals")
  void testPageEndpointReturnsTotals() throws Exception {
    final var result = mockMvc.perform(aDoeRequest("/api/customers/page"));

    result.andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(95));
  }

  @Test
  @DisplayName("Slice endpoint reports no next slice on the last one")
  void testSliceEndpointReportsEnd() throws Exception {
    final var call = aDoeRequest("/api/customers/slice").param("page", "9");

    final var result = mockMvc.perform(call);

    result.andExpect(status().isOk()).andExpect(jsonPath("$.hasNext").value(false));
  }

  @Test
  @DisplayName("Export streams every customer across several windows as one JSON line each")
  void testExportStreamsEveryCustomer() throws Exception {
    final var started =
        mockMvc
            .perform(aDoeRequest("/api/customers/export"))
            .andExpect(request().asyncStarted())
            .andReturn();

    final var completed = mockMvc.perform(asyncDispatch(started)).andReturn();

    assertThat(completed.getResponse().getContentAsString().lines())
        .hasSize(95)
        .doesNotHaveDuplicates();
  }

  private List<Long> collectIdsByFollowingCursor(final int size) throws Exception {
    return collectIds(() -> aKeysetRequest(size));
  }

  private List<Long> collectIds(final Supplier<MockHttpServletRequestBuilder> request)
      throws Exception {
    final var ids = new ArrayList<Long>();
    var body = fetch(request.get());
    addIds(body, ids);
    while (!body.path("nextCursor").isNull()) {
      body = fetch(request.get().param("cursor", body.path("nextCursor").asString()));
      addIds(body, ids);
    }
    return ids;
  }

  private JsonNode fetch(final MockHttpServletRequestBuilder call) throws Exception {
    final var response =
        mockMvc.perform(call).andExpect(status().isOk()).andReturn().getResponse();
    return jsonMapper.readTree(response.getContentAsString());
  }

  private void addIds(final JsonNode body, final List<Long> ids) {
    body.path("items").forEach(item -> ids.add(item.path("id").asLong()));
  }

  private MockHttpServletRequestBuilder aDoeRequest(final String path) {
    return get(path).param("lastname", "Doe");
  }

  private MockHttpServletRequestBuilder aKeysetRequest(final int size) {
    return aKeysetRequestFor("Doe", size);
  }

  private MockHttpServletRequestBuilder aKeysetRequestFor(final String lastname, final int size) {
    return get("/api/customers/keyset")
        .param("lastname", lastname)
        .param("size", String.valueOf(size));
  }

  private MockHttpServletRequestBuilder aSearchRequest(final String prefix, final int size) {
    return aSearchRequestFor("Doe", prefix, size);
  }

  private MockHttpServletRequestBuilder aSearchRequestFor(
      final String lastname, final String prefix, final int size) {
    return get("/api/customers/search")
        .param("lastname", lastname)
        .param("firstnamePrefix", prefix)
        .param("size", String.valueOf(size));
  }

  private String aCursorJson(final String lastname, final String firstname) {
    return jsonMapper.writeValueAsString(
        Map.of("lastname", lastname, "firstname", firstname, "id", 12));
  }

  private void insertCustomers(final String firstname, final String lastname, final int count) {
    for (int i = 0; i < count; i++) {
      jdbcClient
          .sql("INSERT INTO customer (firstname, lastname) VALUES (?, ?)")
          .params(firstname, lastname)
          .update();
    }
  }

  private String anEncodedCursor(final String json) {
    return Base64.getUrlEncoder()
        .withoutPadding()
        .encodeToString(json.getBytes(StandardCharsets.UTF_8));
  }
}
