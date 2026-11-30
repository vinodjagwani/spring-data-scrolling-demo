package com.example.scrolling.customer.repository;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.scrolling.customer.dto.CustomerFilter;
import com.example.scrolling.customer.dto.CustomerView;
import com.example.scrolling.customer.repository.entity.Customer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.data.domain.KeysetScrollPosition;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.OffsetScrollPosition;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.ScrollPosition;
import org.springframework.data.domain.Sort;
import org.springframework.data.domain.Window;
import org.springframework.data.support.WindowIterator;

@DataJpaTest
class CustomerRepositoryScrollingTest {

  private static final String LASTNAME = "Doe";
  private static final int SEEDED_DOES = 95;

  @Autowired private CustomerRepository repository;
  @Autowired private TestEntityManager entityManager;

  @Test
  @DisplayName("WindowIterator with keyset visits every row once, in firstname then id order")
  void testKeysetVisitsEveryRowOnce() {
    final var iterator =
        WindowIterator.of(
                position ->
                    repository.findFirst10ByLastnameOrderByFirstname(
                        LASTNAME, (KeysetScrollPosition) position))
            .startingAt(ScrollPosition.keyset());

    final var visited = drain(iterator);

    assertThat(visited)
        .hasSize(SEEDED_DOES)
        .extracting(Customer::getId)
        .doesNotHaveDuplicates();
    assertThat(visited).isSortedAccordingTo(byFirstnameThenId());
  }

  @Test
  @DisplayName("Keyset position holds the sort property and the id that Spring adds by itself")
  void testKeysetPositionContainsSortKeyAndId() {
    final var window = keysetWindow(ScrollPosition.keyset());

    final var position = (KeysetScrollPosition) window.positionAt(window.size() - 1);

    assertThat(position.getKeys()).containsOnlyKeys("firstname", "id");
  }

  @Test
  @DisplayName("offset() includes the first row but offset(0) starts after it")
  void testInitialOffsetDiffersFromOffsetZero() {
    final var fromStart = offsetWindow(ScrollPosition.offset());

    final var afterFirstRow = offsetWindow(ScrollPosition.offset(0));

    assertThat(afterFirstRow.getContent().getFirst().id())
        .isEqualTo(fromStart.getContent().get(1).id());
  }

  @Test
  @DisplayName("Keyset still advances after offset scrolling ran, thanks to separate methods")
  void testKeysetAdvancesAfterOffsetQuery() {
    offsetWindow(ScrollPosition.offset());
    final var first = keysetWindow(ScrollPosition.keyset());

    final var second = keysetWindow(keysetAfter(first));

    assertThat(idsOf(second)).doesNotContainAnyElementsOf(idsOf(first));
  }

  @Test
  @DisplayName("Keyset does not repeat rows when a row is inserted before the cursor")
  void testKeysetDoesNotRepeatRowsAfterInsert() {
    final var first = keysetWindow(ScrollPosition.keyset());
    insertCustomerSortingFirst();

    final var second = keysetWindow(keysetAfter(first));

    assertThat(idsOf(second)).doesNotContainAnyElementsOf(idsOf(first));
  }

  @Test
  @DisplayName("Keyset never visits a row inserted before the cursor")
  void testKeysetSkipsRowInsertedBeforeCursor() {
    final var first = keysetWindow(ScrollPosition.keyset());
    final var inserted = insertCustomerSortingFirst();

    final var remaining = idsAfter(first);

    assertThat(remaining).doesNotContain(inserted.getId());
  }

  @Test
  @DisplayName("Keyset visits a row twice when its sort value moves behind the cursor")
  void testKeysetRepeatsRowWhenSortValueChanges() {
    final var first = keysetWindow(ScrollPosition.keyset());
    final var renamedId = first.getContent().getFirst().id();
    renameCustomer(renamedId, "Zed");

    final var remaining = idsAfter(first);

    assertThat(remaining).contains(renamedId);
  }

  @Test
  @DisplayName("Offset repeats a row when a row is inserted before the offset")
  void testOffsetRepeatsRowAfterInsert() {
    final var first = offsetWindow(ScrollPosition.offset());
    insertCustomerSortingFirst();

    final var second = offsetWindow((OffsetScrollPosition) first.positionAt(first.size() - 1));

    assertThat(second.getContent().getFirst().id()).isEqualTo(first.getContent().getLast().id());
  }

  @Test
  @DisplayName("Backward keyset from the second window returns the first window in normal order")
  void testBackwardKeysetReturnsPreviousWindow() {
    final var first = keysetWindow(ScrollPosition.keyset());
    final var second = keysetWindow(keysetAfter(first));
    final var backward = ((KeysetScrollPosition) second.positionAt(0)).backward();

    final var previous = keysetWindow(backward);

    assertThat(previous.getContent()).containsExactlyElementsOf(first.getContent());
  }

  @Test
  @DisplayName("Typed property references build the same Sort as property name strings")
  void testTypedSortEqualsStringSort() {
    final var typed = Sort.by(Customer::getFirstname, Customer::getId);

    assertThat(typed).isEqualTo(Sort.by("firstname", "id"));
  }

  @Test
  @DisplayName("Fluent keyset scrolling with a typed sort adds the id tie-breaker")
  void testFluentKeysetAddsId() {
    final var window = fluentWindow(ScrollPosition.keyset());

    final var position = (KeysetScrollPosition) window.positionAt(window.size() - 1);

    assertThat(position.getKeys()).containsOnlyKeys("firstname", "id");
  }

  @Test
  @DisplayName("Fluent keyset still advances after a fluent offset call")
  void testFluentKeysetAdvancesAfterOffsetCall() {
    fluentWindow(ScrollPosition.offset());
    final var first = fluentWindow(ScrollPosition.keyset());

    final var second = fluentWindow(first.positionAt(first.size() - 1));

    assertThat(idsOf(second)).hasSize(10).doesNotContainAnyElementsOf(idsOf(first));
  }

  @Test
  @DisplayName("The last window reports that no more rows exist")
  void testLastWindowHasNoNext() {
    final var window =
        repository.findKeysetByLastnameOrderByFirstname(
            LASTNAME, ScrollPosition.keyset(), Limit.of(SEEDED_DOES));

    assertThat(window.isLast()).isTrue();
  }

  @Test
  @DisplayName("Page reports the total count that Window and Slice do not provide")
  void testPageReportsTotals() {
    final var page = repository.findPageByLastname(LASTNAME, aPageRequest(0, 10));

    assertThat(page.getTotalElements()).isEqualTo(SEEDED_DOES);
    assertThat(page.getTotalPages()).isEqualTo(10);
  }

  private <T> List<T> drain(final WindowIterator<T> iterator) {
    final var items = new ArrayList<T>();
    iterator.forEachRemaining(items::add);
    return items;
  }

  private Comparator<Customer> byFirstnameThenId() {
    return Comparator.comparing(Customer::getFirstname).thenComparing(Customer::getId);
  }

  private Window<CustomerView> keysetWindow(final KeysetScrollPosition position) {
    return repository.findKeysetByLastnameOrderByFirstname(LASTNAME, position, Limit.of(10));
  }

  private Window<CustomerView> offsetWindow(final OffsetScrollPosition position) {
    return repository.findOffsetByLastnameOrderByFirstnameAscIdAsc(
        LASTNAME, position, Limit.of(10));
  }

  private Window<CustomerView> fluentWindow(final ScrollPosition position) {
    return repository.findBy(
        CustomerSpecifications.matching(CustomerFilter.byLastname(LASTNAME)),
        query ->
            query
                .sortBy(Sort.by(Customer::getFirstname))
                .limit(10)
                .as(CustomerView.class)
                .scroll(position));
  }

  private KeysetScrollPosition keysetAfter(final Window<CustomerView> window) {
    return (KeysetScrollPosition) window.positionAt(window.size() - 1);
  }

  private List<Long> idsOf(final Window<CustomerView> window) {
    return window.stream().map(CustomerView::id).toList();
  }

  private Customer insertCustomerSortingFirst() {
    return entityManager.persistAndFlush(new Customer("Aaron", LASTNAME));
  }

  private void renameCustomer(final Long id, final String firstname) {
    entityManager
        .getEntityManager()
        .createQuery("update Customer c set c.firstname = :firstname where c.id = :id")
        .setParameter("firstname", firstname)
        .setParameter("id", id)
        .executeUpdate();
  }

  private List<Long> idsAfter(final Window<CustomerView> window) {
    final var remaining =
        WindowIterator.<CustomerView>of(position -> keysetWindow((KeysetScrollPosition) position))
            .startingAt(keysetAfter(window));
    return drain(remaining).stream().map(CustomerView::id).toList();
  }

  private PageRequest aPageRequest(final int page, final int size) {
    return PageRequest.of(page, size, Sort.by("firstname", "id"));
  }
}
