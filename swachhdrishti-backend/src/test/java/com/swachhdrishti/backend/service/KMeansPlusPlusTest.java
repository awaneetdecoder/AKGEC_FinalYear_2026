package com.swachhdrishti.backend.service;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Phase 4: radius, weights, automatic k, and clustering in metres. */
class KMeansPlusPlusTest {

    private final KMeansService service = new KMeansService();

    private static List<KMeansService.Point> blob(double lat, double lng, int n, long seed, double weight) {
        Random r = new Random(seed);
        List<KMeansService.Point> pts = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            pts.add(new KMeansService.Point(lat + (r.nextDouble() - 0.5) * 0.002, lng + (r.nextDouble() - 0.5) * 0.002, weight));
        }
        return pts;
    }

    @Test
    void radiusIsWithinTheBlobAndWeightsAreAveraged() {
        List<KMeansService.Point> pts = new ArrayList<>();
        pts.addAll(blob(28.67, 77.45, 20, 1, 4.0));
        pts.addAll(blob(28.50, 77.20, 10, 2, 2.0));
        var res = service.cluster(pts, 2, 100);

        var big = res.stream().filter(c -> c.count() == 20).findFirst().orElseThrow();
        assertEquals(4.0, big.meanWeight(), 1e-9);
        // the blob is 0.002 deg wide (~220 m): the 90th-percentile radius must be well under its diagonal
        assertTrue(big.radiusMeters() > 20 && big.radiusMeters() < 160, "radius=" + big.radiusMeters());
        var small = res.stream().filter(c -> c.count() == 10).findFirst().orElseThrow();
        assertEquals(2.0, small.meanWeight(), 1e-9);
    }

    @Test
    void centresLandInsideTheirBlobs() {
        var res = service.cluster(blob(28.67, 77.45, 30, 3, 1.0), 1, 100);
        assertEquals(28.67, res.get(0).centerLat(), 0.001);
        assertEquals(77.45, res.get(0).centerLng(), 0.001);
    }

    @Test
    void chooseKFindsTheNumberOfBlobs() {
        List<KMeansService.Point> pts = new ArrayList<>();
        pts.addAll(blob(28.67, 77.45, 15, 11, 1));
        pts.addAll(blob(28.55, 77.30, 15, 12, 1));
        pts.addAll(blob(28.60, 77.60, 15, 13, 1));
        assertEquals(3, service.chooseK(pts, 2, 8));
    }

    @Test
    void chooseKHandlesTinyInputs() {
        assertEquals(1, service.chooseK(List.of(new KMeansService.Point(1, 1)), 2, 8));
        assertEquals(2, service.chooseK(List.of(new KMeansService.Point(1, 1), new KMeansService.Point(2, 2)), 2, 8));
        assertTrue(service.chooseK(blob(28.6, 77.3, 3, 5, 1), 2, 8) <= 3);
    }

    @Test
    void identicalPointsDoNotCrash() {
        List<KMeansService.Point> same = new ArrayList<>();
        for (int i = 0; i < 6; i++) same.add(new KMeansService.Point(28.6, 77.3));
        var res = service.cluster(same, 3, 100);
        assertEquals(6, res.stream().mapToInt(KMeansService.ClusterResult::count).sum());
    }

    @Test
    void emptyInputGivesEmptyOutput() {
        assertTrue(service.cluster(List.of(), 3, 100).isEmpty());
    }
}
