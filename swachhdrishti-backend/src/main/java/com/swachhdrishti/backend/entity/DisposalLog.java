package com.swachhdrishti.backend.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import lombok.NoArgsConstructor;
import java.time.LocalDateTime;

// Matches "disposal_logs". Records where a worker actually stood when they
// clicked "Cleaned" — this is the proof used by the GPS accountability check.
@Entity
@Table(name = "disposal_logs")
@Getter
@Setter
@NoArgsConstructor
public class DisposalLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long disposalId;

    @ManyToOne
    @JoinColumn(name = "complaint_id", nullable = false)
    private Complaint complaint;

    @ManyToOne
    @JoinColumn(name = "worker_id", nullable = false)
    private User worker;

    private Double workerLatitude;
    private Double workerLongitude;

    private Boolean isAuthorised = false;

    // ---- Evidence added in Phase 3 ----
    private Double accuracyMeters;          // device-reported GPS accuracy (null = not reported)
    private Double distanceMeters;          // Haversine distance to the nearest authorised zone
    private String zoneName;                // that nearest zone

    // True when the position failed a plausibility rule (mock flag, coarse fix, teleport jump).
    private Boolean suspicious = false;

    @jakarta.persistence.Column(length = 300)
    private String rejectReason;

    private LocalDateTime disposedAt = LocalDateTime.now();
}
