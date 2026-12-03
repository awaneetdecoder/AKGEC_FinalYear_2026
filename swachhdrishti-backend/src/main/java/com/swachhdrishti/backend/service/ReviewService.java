package com.swachhdrishti.backend.service;

import com.swachhdrishti.backend.dto.WorkerLoadResponse;
import com.swachhdrishti.backend.entity.Complaint;
import com.swachhdrishti.backend.entity.User;
import com.swachhdrishti.backend.exception.ApiException;
import com.swachhdrishti.backend.repository.ComplaintRepository;
import com.swachhdrishti.backend.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Paper section 4.1: "The municipal officer reviews the detected garbage and its estimated
 * severity, and may confirm or adjust the severity level before assigning the complaint to a
 * sanitation worker."
 *
 * Every decision keeps the original AI value (aiSeverity), who decided and when, so the
 * model-vs-officer agreement can be measured later (see {@link ReviewMetrics}).
 */
@Service
public class ReviewService {

    private final ComplaintRepository complaintRepository;
    private final UserRepository userRepository;
    private final SeverityService severityService;

    public ReviewService(ComplaintRepository complaintRepository,
                         UserRepository userRepository,
                         SeverityService severityService) {
        this.complaintRepository = complaintRepository;
        this.userRepository = userRepository;
        this.severityService = severityService;
    }

    /** Confirm (newSeverity == null) or adjust the severity. SLA is recomputed from the final level. */
    @Transactional
    public Complaint review(Long officerId, Long complaintId, Integer newSeverity, String note) {
        User officer = userRepository.findById(officerId)
                .orElseThrow(() -> new ApiException(404, "Officer not found"));
        Complaint c = complaintRepository.findById(complaintId)
                .orElseThrow(() -> new ApiException(404, "Complaint not found"));

        if (c.getStatus() == Complaint.Status.CLEANED || c.getStatus() == Complaint.Status.CLOSED) {
            throw new ApiException(409, "This complaint is already " + c.getStatus() + " and can no longer be re-rated.");
        }
        if (newSeverity != null && (newSeverity < 1 || newSeverity > 5)) {
            throw new ApiException(400, "Severity must be between 1 and 5.");
        }

        int current = c.getSeverity() == null ? SeverityService.FALLBACK_SEVERITY : c.getSeverity();
        if (c.getAiSeverity() == null) c.setAiSeverity(current);   // legacy rows: freeze the original value

        int finalSeverity = newSeverity == null ? current : newSeverity;
        c.setSeverity(finalSeverity);
        c.setSlaDeadlineHours(severityService.calculateSlaHours(finalSeverity));
        c.setNeedsReview(false);
        c.setSeverityReviewedBy(officer);
        c.setSeverityReviewedAt(LocalDateTime.now());
        c.setReviewNote(note == null || note.isBlank() ? null : note.trim());
        return complaintRepository.save(c);
    }

    /** Officer dispatches a job to a named worker (also allowed to re-assign an already-assigned job). */
    @Transactional
    public Complaint assign(Long complaintId, Long workerId) {
        User worker = userRepository.findById(workerId)
                .orElseThrow(() -> new ApiException(404, "Worker not found"));
        if (worker.getRole() != User.Role.WORKER) {
            throw new ApiException(400, "User #" + workerId + " is not a sanitation worker.");
        }
        Complaint c = complaintRepository.findById(complaintId)
                .orElseThrow(() -> new ApiException(404, "Complaint not found"));

        switch (c.getStatus()) {
            case CLEANED, CLOSED -> throw new ApiException(409, "This complaint is already " + c.getStatus() + ".");
            default -> { /* PENDING, ASSIGNED, REOPENED: can be (re)assigned */ }
        }
        c.setAssignedWorker(worker);
        c.setStatus(Complaint.Status.ASSIGNED);
        return complaintRepository.save(c);
    }

    @Transactional(readOnly = true)
    public List<WorkerLoadResponse> workers() {
        List<WorkerLoadResponse> out = new ArrayList<>();
        for (User u : userRepository.findByRole(User.Role.WORKER)) {
            out.add(new WorkerLoadResponse(u.getUserId(), u.getName(), u.getEmail(),
                    complaintRepository.countByAssignedWorker_UserIdAndStatus(u.getUserId(), Complaint.Status.ASSIGNED)));
        }
        return out;
    }

    /** Agreement statistics. Rows where the AI was only a fallback are excluded: they are not model output. */
    @Transactional(readOnly = true)
    public Map<String, Object> stats() {
        List<int[]> pairs = new ArrayList<>();
        long fallbackReviewed = 0;
        for (Complaint c : complaintRepository.findBySeverityReviewedAtIsNotNull()) {
            if (Boolean.TRUE.equals(c.getAiFallback())) { fallbackReviewed++; continue; }
            if (c.getAiSeverity() == null || c.getSeverity() == null) continue;
            pairs.add(new int[]{c.getAiSeverity(), c.getSeverity()});
        }
        ReviewMetrics.Stats s = ReviewMetrics.compute(pairs);
        return Map.of(
                "reviewed", s.reviewed(),
                "confirmed", s.confirmed(),
                "adjusted", s.adjusted(),
                "agreementRate", s.agreementRate(),
                "withinOneRate", s.withinOneRate(),
                "meanAbsError", s.meanAbsError(),
                "bias", s.bias(),
                "matrix", s.matrix(),
                "fallbackReviewed", fallbackReviewed,
                "awaitingReview", complaintRepository.countByNeedsReviewTrue());
    }
}
