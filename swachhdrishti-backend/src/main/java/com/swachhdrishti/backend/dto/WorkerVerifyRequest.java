package com.swachhdrishti.backend.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

/** What the worker's "Mark as Cleaned" action sends. */
@Getter
@Setter
public class WorkerVerifyRequest {
    @NotNull
    private Long complaintId;

    @NotNull
    @DecimalMin("-90.0")
    @DecimalMax("90.0")
    private Double workerLatitude;

    @NotNull
    @DecimalMin("-180.0")
    @DecimalMax("180.0")
    private Double workerLongitude;

    // --- Telemetry (optional unless app.geofence.require-telemetry=true) ---

    // Horizontal accuracy radius reported by the device, in metres (browser: coords.accuracy).
    @DecimalMin("0.0")
    @DecimalMax("100000.0")
    private Double accuracyMeters;

    // True if the client detected a mock-location provider (native Android: Location.isMock()).
    // A browser cannot know this and leaves it null.
    private Boolean mocked;
}
