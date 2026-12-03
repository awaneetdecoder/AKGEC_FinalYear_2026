package com.swachhdrishti.backend.service;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ReviewMetricsTest {

    @Test
    void emptyInputGivesZeros() {
        var s = ReviewMetrics.compute(List.of());
        assertEquals(0, s.reviewed());
        assertEquals(0.0, s.agreementRate());
    }

    @Test
    void agreementWithinOneMeanErrorAndBias() {
        // AI 2 -> officer 2 (agree); 2 -> 3 (+1); 3 -> 5 (+2); 4 -> 3 (-1)
        var s = ReviewMetrics.compute(List.of(
                new int[]{2, 2}, new int[]{2, 3}, new int[]{3, 5}, new int[]{4, 3}));
        assertEquals(4, s.reviewed());
        assertEquals(1, s.confirmed());
        assertEquals(3, s.adjusted());
        assertEquals(0.25, s.agreementRate(), 1e-9);
        assertEquals(0.75, s.withinOneRate(), 1e-9);          // |diff| <= 1 for 3 of 4
        assertEquals(1.0, s.meanAbsError(), 1e-9);            // (0+1+2+1)/4
        assertEquals(0.5, s.bias(), 1e-9);                    // (0+1+2-1)/4 -> AI under-estimates
        assertEquals(1, s.matrix()[1][1]);                    // ai 2, officer 2
        assertEquals(1, s.matrix()[2][4]);                    // ai 3, officer 5
    }

    @Test
    void corruptRowsAreIgnored() {
        var s = ReviewMetrics.compute(List.of(new int[]{0, 3}, new int[]{3, 9}, new int[]{3, 3}));
        assertEquals(1, s.reviewed());
        assertEquals(1.0, s.agreementRate(), 1e-9);
    }
}
