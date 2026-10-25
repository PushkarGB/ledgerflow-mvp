package com.ledgerflow.controller;

import com.ledgerflow.dto.request.StressTestRequest;
import com.ledgerflow.dto.response.StressTestResponse;
import com.ledgerflow.service.SystemAdminService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * REST controller for interactive system administration, demonstration reset,
 * and live concurrency stress testing.
 */
@RestController
@RequestMapping("/api/v1/system")
@RequiredArgsConstructor
@Slf4j
public class SystemAdminController {

    private final SystemAdminService systemAdminService;

    /**
     * Resets all tables to the original clean state (3 customers, 5 accounts)
     * so that demonstrations can be repeated smoothly from scratch.
     */
    @PostMapping("/reset")
    public ResponseEntity<Map<String, String>> resetDatabase() {
        log.info("REST request to reset system to seed state");
        systemAdminService.resetToSeedData();
        return ResponseEntity.ok(Map.of(
                "status", "SUCCESS",
                "message", "Database successfully reset to canonical seed data (3 customers, 5 clean accounts, 0 transactions)."
        ));
    }

    /**
     * Executes an interactive multi-threaded stress and concurrency test.
     */
    @PostMapping("/stress-test")
    public ResponseEntity<StressTestResponse> executeStressTest(@Valid @RequestBody(required = false) StressTestRequest request) {
        if (request == null) {
            request = new StressTestRequest();
        }
        log.info("REST request to execute stress test: transfers={}, threads={}, biDirectional={}",
                request.getTotalTransfers(), request.getConcurrentThreads(), request.isBiDirectional());
        StressTestResponse response = systemAdminService.runStressTest(request);
        return ResponseEntity.ok(response);
    }
}
