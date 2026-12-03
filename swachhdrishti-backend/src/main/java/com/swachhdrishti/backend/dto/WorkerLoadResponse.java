package com.swachhdrishti.backend.dto;

/** A sanitation worker and how many jobs they are currently holding. */
public record WorkerLoadResponse(Long userId, String name, String email, long assignedOpen) {
}
