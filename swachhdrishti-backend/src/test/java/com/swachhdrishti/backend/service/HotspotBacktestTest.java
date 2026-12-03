package com.swachhdrishti.backend.service;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HotspotBacktestTest {

    private final KMeansService km = new KMeansService();

    private static List<KMeansService.Point> around(double lat, double lng, int n, long seed) {
        Random r = new Random(seed);
        List<KMeansService.Point> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            out.add(new KMeansService.Point(lat + (r.nextDouble() - 0.5) * 0.002, lng + (r.nextDouble() - 0.5) * 0.002));
        }
        return out;
    }

    @Test
    void recurringLocationsGiveHighHitRateAndLift() {
        // Two persistent dump sites ~15 km apart; the "future" complaints appear at the same two sites.
        List<KMeansService.Point> train = new ArrayList<>(around(28.67, 77.45, 20, 1));
        train.addAll(around(28.55, 77.30, 2, 2).subList(0, 2));
        train.addAll(around(28.55, 77.30, 18, 3));
        List<KMeansService.Point> test = new ArrayList<>(around(28.67, 77.45, 8, 4));
        test.addAll(around(28.55, 77.30, 7, 5));

        var r = HotspotBacktest.run(km, train, test, 2, 8, 100);
        assertEquals(15, r.testCount());
        assertEquals(1.0, r.hitRate(), 1e-9);
        assertTrue(r.coveredAreaFraction() < 0.1, "covered=" + r.coveredAreaFraction());
        assertTrue(r.lift() > 10, "lift=" + r.lift());
    }

    @Test
    void newLocationsAreMissed() {
        List<KMeansService.Point> train = new ArrayList<>(around(28.67, 77.45, 20, 1));
        List<KMeansService.Point> test = new ArrayList<>(around(28.50, 77.20, 10, 2));   // ~30 km elsewhere
        var r = HotspotBacktest.run(km, train, test, 1, 8, 100);
        assertEquals(0, r.hits());
        assertEquals(0.0, r.hitRate(), 1e-9);
    }

    @Test
    void autoKWorks() {
        List<KMeansService.Point> train = new ArrayList<>(around(28.67, 77.45, 15, 1));
        train.addAll(around(28.55, 77.30, 15, 2));
        var r = HotspotBacktest.run(km, train, around(28.67, 77.45, 5, 3), 0, 8, 100);
        assertEquals(2, r.k());
    }
}
