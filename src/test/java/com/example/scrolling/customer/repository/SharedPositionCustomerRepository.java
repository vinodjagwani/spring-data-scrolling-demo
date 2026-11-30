package com.example.scrolling.customer.repository;

import com.example.scrolling.customer.dto.CustomerView;
import com.example.scrolling.customer.repository.entity.Customer;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.ScrollPosition;
import org.springframework.data.domain.Window;
import org.springframework.data.repository.Repository;

/** Test-only. Deliberately declares the method shape that triggers the problem. */
interface SharedPositionCustomerRepository extends Repository<Customer, Long> {

  Window<CustomerView> findByLastnameOrderByFirstname(
      String lastname, ScrollPosition position, Limit limit);
}
