package com.ledgerflow.controller;

import com.ledgerflow.dto.response.CustomerResponse;
import com.ledgerflow.exception.GlobalExceptionHandler;
import com.ledgerflow.exception.ResourceNotFoundException;
import com.ledgerflow.service.CustomerService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class CustomerControllerTest {

    @Mock
    private CustomerService customerService;

    @InjectMocks
    private CustomerController customerController;

    private MockMvc mockMvc;
    private CustomerResponse sampleCustomerResponse;
    private UUID customerId;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(customerController)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        customerId = UUID.randomUUID();
        sampleCustomerResponse = CustomerResponse.builder()
                .id(customerId)
                .fullName("Priya Patel")
                .email("priya.patel@example.com")
                .phoneNumber("+91-9876543211")
                .createdAt(OffsetDateTime.now())
                .build();
    }

    @Test
    @DisplayName("GET /api/v1/customers returns 200 OK with list of customers")
    void getAllCustomers_Returns200Ok() throws Exception {
        when(customerService.getAllCustomers()).thenReturn(List.of(sampleCustomerResponse));

        mockMvc.perform(get("/api/v1/customers")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray())
                .andExpect(jsonPath("$[0].id").value(customerId.toString()))
                .andExpect(jsonPath("$[0].fullName").value("Priya Patel"))
                .andExpect(jsonPath("$[0].email").value("priya.patel@example.com"));
    }

    @Test
    @DisplayName("GET /api/v1/customers/{id} returns 200 OK when customer exists")
    void getCustomerById_WhenFound_Returns200Ok() throws Exception {
        when(customerService.getCustomerById(customerId)).thenReturn(sampleCustomerResponse);

        mockMvc.perform(get("/api/v1/customers/{id}", customerId)
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(customerId.toString()))
                .andExpect(jsonPath("$.fullName").value("Priya Patel"))
                .andExpect(jsonPath("$.email").value("priya.patel@example.com"));
    }

    @Test
    @DisplayName("GET /api/v1/customers/{id} returns 404 Not Found when customer does not exist")
    void getCustomerById_WhenNotFound_Returns404() throws Exception {
        UUID unknownId = UUID.randomUUID();
        when(customerService.getCustomerById(unknownId))
                .thenThrow(new ResourceNotFoundException("Customer not found with id: " + unknownId));

        mockMvc.perform(get("/api/v1/customers/{id}", unknownId)
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.detail").value("Customer not found with id: " + unknownId));
    }
}
