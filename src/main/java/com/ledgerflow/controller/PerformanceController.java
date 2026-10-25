package com.ledgerflow.controller;

import com.ledgerflow.service.PerformanceDataPopulatorService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class PerformanceController {

    private final PerformanceDataPopulatorService populatorService;

    @GetMapping("/api/v1/performance/populate")
    public ResponseEntity<String> populate(@RequestParam(defaultValue = "50000") int count) {
        populatorService.populatePerformanceData(count);
        return ResponseEntity.ok("Successfully populated " + count + " transactions.");
    }
}
