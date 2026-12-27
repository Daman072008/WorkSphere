package com.worksphere.controller;

import com.worksphere.dto.ApiDtos.*;
import com.worksphere.service.PerformanceService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/performance")
public class PerformanceController {

    private final PerformanceService performanceService;

    public PerformanceController(PerformanceService performanceService) {
        this.performanceService = performanceService;
    }

    @GetMapping
    public List<PerformanceReviewDto> listReviews() {
        return performanceService.listAllPermitted();
    }

    @GetMapping("/employee/{id}")
    public List<PerformanceReviewDto> listByEmployee(@PathVariable Long id) {
        return performanceService.listForEmployee(id);
    }

    @PostMapping("/review")
    public ResponseEntity<PerformanceReviewDto> submitManagerReview(
            @Valid @RequestBody PerformanceReviewRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(performanceService.submitManagerReview(request));
    }

    @PostMapping("/self-assessment")
    public ResponseEntity<PerformanceReviewDto> submitSelfAssessment(
            @Valid @RequestBody SelfAssessmentRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(performanceService.submitSelfAssessment(request));
    }
}
