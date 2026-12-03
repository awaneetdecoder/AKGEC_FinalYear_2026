package com.swachhdrishti.backend.service;

import com.swachhdrishti.backend.service.GpsPlausibility.Policy;
import com.swachhdrishti.backend.service.GpsPlausibility.Previous;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GpsPlausibilityTest {

    private static final Policy LENIENT = new Policy(false, 75, 200, 10);
    private static final Policy STRICT = new Policy(true, 75, 200, 10);
    private static final double LAT = 28.6692, LNG = 77.4538;

    @Test
    void mockFlagIsRejected() {
        assertFalse(GpsPlausibility.check(LENIENT, 5.0, true, null, LAT, LNG).ok());
        assertTrue(GpsPlausibility.check(LENIENT, 5.0, false, null, LAT, LNG).ok());
        assertTrue(GpsPlausibility.check(LENIENT, 5.0, null, null, LAT, LNG).ok());   // browser: unknown
    }

    @Test
    void missingAccuracyOnlyMattersWhenTelemetryIsRequired() {
        assertTrue(GpsPlausibility.check(LENIENT, null, null, null, LAT, LNG).ok());
        var v = GpsPlausibility.check(STRICT, null, null, null, LAT, LNG);
        assertFalse(v.ok());
        assertTrue(v.reason().contains("accuracy"));
    }

    @Test
    void coarseFixIsRejectedButTheLimitItselfIsAllowed() {
        assertFalse(GpsPlausibility.check(STRICT, 76.0, null, null, LAT, LNG).ok());
        assertTrue(GpsPlausibility.check(STRICT, 75.0, null, null, LAT, LNG).ok());
        assertTrue(GpsPlausibility.check(STRICT, 4.0, null, null, LAT, LNG).ok());
    }

    @Test
    void teleportingIsRejected() {
        // ~26 km away, one second later (clamped to the 10 s minimum) -> thousands of km/h
        var v = GpsPlausibility.check(STRICT, 5.0, null, new Previous(28.6139, 77.2090, 1), LAT, LNG);
        assertFalse(v.ok());
        assertTrue(v.reason().contains("jump"));
    }

    @Test
    void ordinaryMovementIsAllowed() {
        // 0.0045 deg latitude ~ 500 m in 10 s = 180 km/h: under the 200 km/h limit
        assertTrue(GpsPlausibility.check(STRICT, 5.0, null, new Previous(LAT - 0.0045, LNG, 10), LAT, LNG).ok());
        // 0.0060 deg ~ 667 m in 10 s = 240 km/h: over the limit
        assertFalse(GpsPlausibility.check(STRICT, 5.0, null, new Previous(LAT - 0.0060, LNG, 10), LAT, LNG).ok());
        // the same 667 m, but 2 minutes later = 20 km/h: fine
        assertTrue(GpsPlausibility.check(STRICT, 5.0, null, new Previous(LAT - 0.0060, LNG, 120), LAT, LNG).ok());
    }

    @Test
    void attemptsMillisecondsApartDoNotDivideByZero() {
        // 130 m apart "0 s ago": clamped to 10 s -> 13 m/s = 47 km/h -> allowed
        assertTrue(GpsPlausibility.check(STRICT, 5.0, null, new Previous(LAT + 0.00117, LNG, 0), LAT, LNG).ok());
    }
}
