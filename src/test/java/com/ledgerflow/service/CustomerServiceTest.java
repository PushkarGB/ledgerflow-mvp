package com.ledgerflow.service;

import com.ledgerflow.dto.response.CustomerResponse;
import com.ledgerflow.entity.Customer;
import com.ledgerflow.exception.ResourceNotFoundException;
import com.ledgerflow.repository.CustomerRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CustomerServiceTest {

    @Mock
    private CustomerRepository customerRepository;

    @InjectMocks
    private CustomerService customerService;

    private Customer sampleCustomer;
    private UUID customerId;

    @BeforeEach
    void setUp() {
        customerId = UUID.randomUUID();
        sampleCustomer = new Customer();
        sampleCustomer.setId(customerId);
        sampleCustomer.setFullName("Aarav Sharma");
        sampleCustomer.setEmail("aarav.sharma@example.com");
        sampleCustomer.setPhoneNumber("+91-9876543210");
        sampleCustomer.setCreatedAt(OffsetDateTime.now());
    }

    @Test
    @DisplayName("getAllCustomers returns list of mapped CustomerResponse")
    void getAllCustomers_ReturnsMappedResponses() {
        when(customerRepository.findAll()).thenReturn(List.of(sampleCustomer));

        List<CustomerResponse> responses = customerService.getAllCustomers();

        assertThat(responses).hasSize(1);
        CustomerResponse res = responses.get(0);
        assertThat(res.getId()).isEqualTo(customerId);
        assertThat(res.getFullName()).isEqualTo("Aarav Sharma");
        assertThat(res.getEmail()).isEqualTo("aarav.sharma@example.com");
        assertThat(res.getPhoneNumber()).isEqualTo("+91-9876543210");
        verify(customerRepository).findAll();
    }

    @Test
    @DisplayName("getCustomerById returns CustomerResponse when found")
    void getCustomerById_WhenFound_ReturnsResponse() {
        when(customerRepository.findById(customerId)).thenReturn(Optional.of(sampleCustomer));

        CustomerResponse res = customerService.getCustomerById(customerId);

        assertThat(res).isNotNull();
        assertThat(res.getId()).isEqualTo(customerId);
        assertThat(res.getFullName()).isEqualTo("Aarav Sharma");
        verify(customerRepository).findById(customerId);
    }

    @Test
    @DisplayName("getCustomerById throws ResourceNotFoundException when customer does not exist")
    void getCustomerById_WhenNotFound_ThrowsException() {
        UUID unknownId = UUID.randomUUID();
        when(customerRepository.findById(unknownId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> customerService.getCustomerById(unknownId))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("Customer not found with id: " + unknownId);
        verify(customerRepository).findById(unknownId);
    }
}
