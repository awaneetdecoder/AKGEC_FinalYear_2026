package com.swachhdrishti.backend.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

/** Officer assigns a complaint to a specific sanitation worker. */
@Getter
@Setter
public class OfficerAssignRequest {

    @NotNull
    private Long workerId;
}
