package com.ledgerflow.repository;

import com.ledgerflow.entity.Customer;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

/**
 * Repository for {@link Customer} entity operations.
 */
@Repository
public interface CustomerRepository extends JpaRepository<Customer, UUID> {

    /**
     * Finds a customer by their unique email address.
     *
     * @param email the email address to search for
     * @return an Optional containing the customer if found
     */
    Optional<Customer> findByEmail(String email);

    /**
     * Checks whether a customer with the given email already exists.
     *
     * @param email the email address to check
     * @return true if a customer with the email exists
     */
    boolean existsByEmail(String email);
}
