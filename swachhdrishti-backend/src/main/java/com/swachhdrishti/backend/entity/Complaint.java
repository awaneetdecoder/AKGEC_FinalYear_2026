package com.swachhdrishti.backend.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import lombok.NoArgsConstructor;
import java.time.LocalDateTime;

// Matches the "complaints" table. This is the core record: one garbage report.
@Entity
@Table(name = "complaints", indexes = {
        @Index(name = "idx_complaints_status", columnList = "status"),
        @Index(name = "idx_complaints_location", columnList = "latitude,longitude")
})
@Getter
@Setter
@NoArgsConstructor
public class Complaint {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long complaintId;

    @ManyToOne
    @JoinColumn(name = "citizen_id", nullable = false)
    private User citizen;

    @Column(length = 500, nullable = false)
    private String photoUrl;

    private Double latitude;
    private Double longitude;

    private String garbageType;

    private Double boundingBoxAreaPct;

    private Integer severity;

    private Integer slaDeadlineHours;

    @Enumerated(EnumType.STRING)
    private Status status = Status.PENDING;

    @ManyToOne
    @JoinColumn(name = "assigned_worker_id")
    private User assignedWorker;

    // True when the AI could not give a confident reading (timeout, error or
    // every detection below the confidence threshold). The complaint was given
    // the documented fallback (Mixed / severity 3) and a human should review it.
    private Boolean needsReview = false;

    // True when the stored severity came from the documented fallback (AI unavailable / unsure)
    // rather than from a real model reading. Never cleared: officer-vs-AI agreement statistics
    // (Phase 2) must exclude these rows.
    private Boolean aiFallback = false;

    // YOLO boxes as JSON ([{label,confidence,x1,y1,x2,y2}]) in the pixel space of imageWidth x imageHeight,
    // so the portal can draw them over the photo. Null for fallback / sample data.
    @Column(length = 8000)
    private String detectionsJson;

    private Integer imageWidth;
    private Integer imageHeight;

    // ---- Human-in-the-loop review (paper section 4.1) ----
    // What the model/fallback originally said. `severity` is the CURRENT value (officer may change it).
    private Integer aiSeverity;

    @ManyToOne
    @JoinColumn(name = "severity_reviewed_by_id")
    private User severityReviewedBy;

    private LocalDateTime severityReviewedAt;

    @Column(length = 500)
    private String reviewNote;

    private LocalDateTime createdAt = LocalDateTime.now();

    private LocalDateTime cleanedAt;

    public enum Status {
        PENDING, ASSIGNED, CLEANED, REOPENED, CLOSED
    }
}
