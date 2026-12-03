package com.swachhdrishti.backend.service;

import java.util.List;

/**
 * Hold-out validation of the hotspot clusters (paper limitations 5.3 / 5.4-vi:
 * "we have not evaluated whether the clustered areas receive later complaints").
 *
 * Method: cluster only the OLDER complaints (train), then check how many of the NEWER ones (test)
 * fall inside a cluster (cluster radius + a buffer). Compare against the share of the city's
 * bounding box those clusters occupy: if the clusters cover 5 % of the area but capture 60 % of
 * the later complaints, the lift is 12x. Overlap between clusters is ignored when summing area,
 * which can only make the lift look smaller (conservative).
 *
 * Pure logic, no Spring. Meaningful only on REAL complaint history - on seeded sample data the
 * result is true by construction.
 */
public final class HotspotBacktest {

    private static final HaversineService HAVERSINE = new HaversineService();
    private static final double METERS_PER_DEGREE = 111_320.0;

    private HotspotBacktest() {}

    public record Result(int trainCount, int testCount, int clusters, int k,
                         int hits, double hitRate, double coveredAreaFraction, double lift) {}

    /** @param k 0 = choose k automatically with the silhouette score */
    public static Result run(KMeansService kmeans, List<KMeansService.Point> train,
                             List<KMeansService.Point> test, int k, int kMax, double bufferMeters) {
        int useK = k > 0 ? k : kmeans.chooseK(train, 2, kMax);
        List<KMeansService.ClusterResult> clusters = kmeans.cluster(train, useK, 100).stream()
                .filter(c -> c.count() > 0).toList();

        int hits = 0;
        for (KMeansService.Point t : test) {
            for (KMeansService.ClusterResult c : clusters) {
                double d = HAVERSINE.distanceInMeters(t.lat(), t.lng(), c.centerLat(), c.centerLng());
                if (d <= c.radiusMeters() + bufferMeters) {
                    hits++;
                    break;
                }
            }
        }
        double hitRate = test.isEmpty() ? 0 : (double) hits / test.size();

        double covered = 0;
        for (KMeansService.ClusterResult c : clusters) {
            double r = c.radiusMeters() + bufferMeters;
            covered += Math.PI * r * r;
        }
        double area = boundingAreaSquareMeters(train, test);
        double fraction = Math.min(1.0, covered / area);
        double lift = fraction > 0 ? hitRate / fraction : 0;

        return new Result(train.size(), test.size(), clusters.size(), useK, hits,
                round3(hitRate), round3(fraction), round3(lift));
    }

    private static double boundingAreaSquareMeters(List<KMeansService.Point> a, List<KMeansService.Point> b) {
        double minLat = Double.MAX_VALUE, maxLat = -Double.MAX_VALUE, minLng = Double.MAX_VALUE, maxLng = -Double.MAX_VALUE;
        for (List<KMeansService.Point> list : List.of(a, b)) {
            for (KMeansService.Point p : list) {
                minLat = Math.min(minLat, p.lat());
                maxLat = Math.max(maxLat, p.lat());
                minLng = Math.min(minLng, p.lng());
                maxLng = Math.max(maxLng, p.lng());
            }
        }
        double midLat = (minLat + maxLat) / 2;
        double h = (maxLat - minLat) * METERS_PER_DEGREE;
        double w = (maxLng - minLng) * METERS_PER_DEGREE * Math.cos(Math.toRadians(midLat));
        return Math.max(h * w, 1.0);
    }

    private static double round3(double v) {
        return Math.round(v * 1000) / 1000.0;
    }
}
