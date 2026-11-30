package com.example.scrolling.customer.repository;

import com.example.scrolling.customer.dto.CustomerView;
import com.example.scrolling.customer.repository.entity.Customer;
import org.springframework.data.domain.KeysetScrollPosition;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.OffsetScrollPosition;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.domain.Window;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.repository.Repository;

public interface CustomerRepository
    extends Repository<Customer, Long>, JpaSpecificationExecutor<Customer> {

  // Keep one method per position type. Observed with Spring Data JPA 4.2.0: when one derived method
  // takes a plain ScrollPosition, keyset calls made after an offset call get no keyset filter and
  // repeat the first window. Reproducer: SharedScrollPositionReproducerTest.

  /** Keyset scrolling with static limit and sort. Spring adds {@code id} as tie-breaker. */
  Window<Customer> findFirst10ByLastnameOrderByFirstname(
      String lastname, KeysetScrollPosition position);

  /** Keyset scrolling with a per-request limit, returning a DTO projection. */
  Window<CustomerView> findKeysetByLastnameOrderByFirstname(
      String lastname, KeysetScrollPosition position, Limit limit);

  /** Offset scrolling. Spring adds no tie-breaker here, so the method name sorts by id too. */
  Window<CustomerView> findOffsetByLastnameOrderByFirstnameAscIdAsc(
      String lastname, OffsetScrollPosition position, Limit limit);

  /** Classic pagination with a total count. */
  Page<CustomerView> findPageByLastname(String lastname, Pageable pageable);

  /** Classic pagination without a total count. */
  Slice<CustomerView> findSliceByLastname(String lastname, Pageable pageable);
}
