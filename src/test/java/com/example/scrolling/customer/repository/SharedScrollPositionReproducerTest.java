package com.example.scrolling.customer.repository;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.scrolling.customer.dto.CustomerView;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.ScrollPosition;
import org.springframework.data.domain.Window;

/**
 * Reproducer observed with Spring Data JPA 4.2.0. It asserts the faulty behaviour, so it passes
 * while the problem exists. If it fails after an upgrade, the behaviour changed: check whether
 * separate repository methods are still needed.
 */
@DataJpaTest
class SharedScrollPositionReproducerTest {

  @Autowired private SharedPositionCustomerRepository repository;

  @Test
  @DisplayName("One ScrollPosition method: keyset advances, but not after an offset call")
  void testKeysetStopsAdvancingAfterOffsetCall() {
    final var firstBefore = fetch(ScrollPosition.keyset());
    final var secondBefore = fetch(after(firstBefore));

    fetch(ScrollPosition.offset());
    final var firstAfter = fetch(ScrollPosition.keyset());
    final var secondAfter = fetch(after(firstAfter));

    assertThat(secondBefore.getContent()).doesNotContainAnyElementsOf(firstBefore.getContent());
    assertThat(secondAfter.getContent()).containsExactlyElementsOf(firstAfter.getContent());
  }

  private Window<CustomerView> fetch(final ScrollPosition position) {
    return repository.findByLastnameOrderByFirstname("Doe", position, Limit.of(10));
  }

  private ScrollPosition after(final Window<CustomerView> window) {
    return window.positionAt(window.size() - 1);
  }
}
