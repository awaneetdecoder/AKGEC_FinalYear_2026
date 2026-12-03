package com.swachhdrishti.backend.controller;

import com.swachhdrishti.backend.dto.ComplaintResponse;
import com.swachhdrishti.backend.dto.OfficerAssignRequest;
import com.swachhdrishti.backend.dto.ReviewRequest;
import com.swachhdrishti.backend.dto.WorkerLoadResponse;
import com.swachhdrishti.backend.security.RequestUser;
import com.swachhdrishti.backend.service.ReviewService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/** Human-in-the-loop endpoints (paper 4.1). OFFICER only. */
@RestController
@RequestMapping("/api/officer")
public class OfficerReviewController {

    private final ReviewService reviewService;

    public OfficerReviewController(ReviewService reviewService) {
        this.reviewService = reviewService;
    }

    // Confirm (omit "severity") or adjust the AI's severity.  Body: {"severity": 4, "note": "..."}
    @PostMapping("/complaints/{id}/review")
    public ComplaintResponse review(@PathVariable Long id,
                                    @Valid @RequestBody(required = false) ReviewRequest body,
                                    HttpServletRequest request) {
        RequestUser officer = RequestUser.from(request).requireRole("OFFICER");
        Integer severity = body == null ? null : body.getSeverity();
        String note = body == null ? null : body.getNote();
        return ComplaintResponse.from(reviewService.review(officer.userId(), id, severity, note));
    }

    // Dispatch a job to a worker.  Body: {"workerId": 7}
    @PostMapping("/complaints/{id}/assign")
    public ComplaintResponse assign(@PathVariable Long id,
                                    @Valid @RequestBody OfficerAssignRequest body,
                                    HttpServletRequest request) {
        RequestUser.from(request).requireRole("OFFICER");
        return ComplaintResponse.from(reviewService.assign(id, body.getWorkerId()));
    }

    @GetMapping("/workers")
    public List<WorkerLoadResponse> workers(HttpServletRequest request) {
        RequestUser.from(request).requireRole("OFFICER");
        return reviewService.workers();
    }

    // AI-vs-officer agreement: evidence for (or against) the severity thresholds in Table 2.
    @GetMapping("/review-stats")
    public Map<String, Object> reviewStats(HttpServletRequest request) {
        RequestUser.from(request).requireRole("OFFICER");
        return reviewService.stats();
    }
}
