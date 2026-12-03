package com.swachhdrishti.backend.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

/** Officer's decision on a complaint's severity. {@code severity == null} means "confirm the current value". */
@Getter
@Setter
public class ReviewRequest {

    @Min(1)
    @Max(5)
    private Integer severity;

    @Size(max = 500)
    private String note;
}
