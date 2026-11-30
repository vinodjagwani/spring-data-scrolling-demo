package com.example.scrolling.customer.repository.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

// No @Data or @EqualsAndHashCode: they are risky on JPA entities.
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Customer {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(nullable = false)
  private String firstname;

  // Keyset sort properties must never be null.
  @Column(nullable = false)
  private String lastname;

  public Customer(final String firstname, final String lastname) {
    this.firstname = firstname;
    this.lastname = lastname;
  }
}
