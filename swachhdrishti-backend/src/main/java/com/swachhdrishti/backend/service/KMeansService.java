package com.swachhdrishti.backend.service;

import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

/**
 * From-scratch K-Means for complaint hotspots (no ML library - paper section 4.4).
 *
 * Compared with the first version this adds, without changing the public API used by the tests:
 *  - K-Means++ seeding (spreads the initial centres, far more stable than random picks),
 *  - clustering in METRES (local equirectangular projection) instead of raw degrees, so a
 *    cluster is round on the ground rather than stretched east-west,
 *  - a per-cluster radius (90th percentile member distance) and mean weight (e.g. severity),
 *  - {@link #chooseK} - picks k by the silhouette score, so k need not be guessed.
 *
 * Fixed random seed => identical input gives identical output (reproducible for the viva).
 */
@Service
public class KMeansService {

    /** A complaint location; {@code weight} is typically its severity (default 1). */
    public record Point(double lat, double lng, double weight) {
        public Point(double lat, double lng) {
            this(lat, lng, 1.0);
        }
    }

    /** One cluster: centre, member count, radius containing 90 % of members (m), mean member weight. */
    public record ClusterResult(double centerLat, double centerLng, int count, double radiusMeters, double meanWeight) {
        public ClusterResult(double centerLat, double centerLng, int count) {
            this(centerLat, centerLng, count, 0.0, 1.0);
        }
    }

    private static final double METERS_PER_DEGREE = 111_320.0;
    private static final long SEED = 42L;
    private static final int SILHOUETTE_SAMPLE = 400;

    // ------------------------------------------------------------------ public API

    public List<ClusterResult> cluster(List<Point> points, int k, int maxIterations) {
        if (points.isEmpty()) return List.of();
        // Fewer points than k: the paper's "needs enough history" caveat - cluster what exists.
        int kk = Math.max(1, Math.min(k, points.size()));
        Projected proj = project(points);
        Fit fit = fit(proj, kk, maxIterations);
        return results(points, proj, fit);
    }

    /**
     * Picks the number of clusters in [kMin, kMax] with the best mean silhouette score
     * (1 = tight and well separated, 0 = overlapping, negative = wrongly clustered).
     * Ties go to the smaller k. Returns the point count itself when there are fewer than 3 points.
     */
    public int chooseK(List<Point> points, int kMin, int kMax) {
        int n = points.size();
        if (n < 3) return Math.max(1, n);
        int lo = Math.max(2, kMin);
        int hi = Math.min(Math.max(lo, kMax), n - 1);
        if (lo > hi) return Math.min(lo, n);

        Projected proj = project(points);
        int bestK = lo;
        double bestScore = -2;
        for (int k = lo; k <= hi; k++) {
            double s = silhouette(proj, fit(proj, k, 100), k);
            if (s > bestScore + 1e-9) {
                bestScore = s;
                bestK = k;
            }
        }
        return bestK;
    }

    // ------------------------------------------------------------------ internals

    private record Projected(double[] x, double[] y, double[] w, double lat0, double lng0, double cosLat0) {}

    private record Fit(double[] cx, double[] cy, int[] assign) {}

    private static Projected project(List<Point> points) {
        int n = points.size();
        double lat0 = 0, lng0 = 0;
        for (Point p : points) {
            lat0 += p.lat();
            lng0 += p.lng();
        }
        lat0 /= n;
        lng0 /= n;
        double cos = Math.cos(Math.toRadians(lat0));
        double[] x = new double[n], y = new double[n], w = new double[n];
        for (int i = 0; i < n; i++) {
            Point p = points.get(i);
            x[i] = (p.lng() - lng0) * METERS_PER_DEGREE * cos;
            y[i] = (p.lat() - lat0) * METERS_PER_DEGREE;
            w[i] = p.weight();
        }
        return new Projected(x, y, w, lat0, lng0, cos);
    }

    private static Fit fit(Projected p, int k, int maxIterations) {
        int n = p.x().length;
        Random rnd = new Random(SEED);
        double[] cx = new double[k], cy = new double[k];

        // --- K-Means++ seeding: next centre is picked with probability proportional to D^2 ---
        int first = rnd.nextInt(n);
        cx[0] = p.x()[first];
        cy[0] = p.y()[first];
        double[] d2 = new double[n];
        for (int i = 0; i < n; i++) d2[i] = sq(p.x()[i] - cx[0]) + sq(p.y()[i] - cy[0]);
        for (int c = 1; c < k; c++) {
            double total = 0;
            for (double v : d2) total += v;
            int pick;
            if (total <= 0) {
                pick = rnd.nextInt(n);                      // all points coincide
            } else {
                double r = rnd.nextDouble() * total, acc = 0;
                pick = n - 1;
                for (int i = 0; i < n; i++) {
                    acc += d2[i];
                    if (acc >= r) {
                        pick = i;
                        break;
                    }
                }
            }
            cx[c] = p.x()[pick];
            cy[c] = p.y()[pick];
            for (int i = 0; i < n; i++) {
                d2[i] = Math.min(d2[i], sq(p.x()[i] - cx[c]) + sq(p.y()[i] - cy[c]));
            }
        }

        // --- Lloyd iterations ---
        int[] assign = new int[n];
        Arrays.fill(assign, -1);
        for (int iter = 0; iter < maxIterations; iter++) {
            boolean changed = false;
            for (int i = 0; i < n; i++) {
                int nearest = nearest(p.x()[i], p.y()[i], cx, cy);
                if (assign[i] != nearest) {
                    assign[i] = nearest;
                    changed = true;
                }
            }
            double[] sx = new double[k], sy = new double[k];
            int[] cnt = new int[k];
            for (int i = 0; i < n; i++) {
                sx[assign[i]] += p.x()[i];
                sy[assign[i]] += p.y()[i];
                cnt[assign[i]]++;
            }
            for (int c = 0; c < k; c++) {
                if (cnt[c] > 0) {
                    cx[c] = sx[c] / cnt[c];
                    cy[c] = sy[c] / cnt[c];
                } else {
                    // Empty cluster: re-seed it on the point that is worst served by its current centre.
                    int far = 0;
                    double fd = -1;
                    for (int i = 0; i < n; i++) {
                        double d = sq(p.x()[i] - cx[assign[i]]) + sq(p.y()[i] - cy[assign[i]]);
                        if (d > fd) {
                            fd = d;
                            far = i;
                        }
                    }
                    cx[c] = p.x()[far];
                    cy[c] = p.y()[far];
                    changed = true;
                }
            }
            if (!changed) break;                            // converged
        }
        for (int i = 0; i < n; i++) assign[i] = nearest(p.x()[i], p.y()[i], cx, cy);
        return new Fit(cx, cy, assign);
    }

    private static List<ClusterResult> results(List<Point> points, Projected p, Fit fit) {
        int k = fit.cx().length, n = points.size();
        List<List<Double>> dist = new ArrayList<>();
        double[] wsum = new double[k];
        int[] cnt = new int[k];
        for (int c = 0; c < k; c++) dist.add(new ArrayList<>());
        for (int i = 0; i < n; i++) {
            int c = fit.assign()[i];
            cnt[c]++;
            wsum[c] += p.w()[i];
            dist.get(c).add(Math.sqrt(sq(p.x()[i] - fit.cx()[c]) + sq(p.y()[i] - fit.cy()[c])));
        }
        List<ClusterResult> out = new ArrayList<>();
        for (int c = 0; c < k; c++) {
            double radius = 0;
            if (cnt[c] > 0) {
                List<Double> d = dist.get(c);
                d.sort(Double::compare);
                radius = d.get(Math.max(0, (int) Math.ceil(0.9 * d.size()) - 1));
            }
            out.add(new ClusterResult(
                    p.lat0() + fit.cy()[c] / METERS_PER_DEGREE,
                    p.lng0() + fit.cx()[c] / (METERS_PER_DEGREE * p.cosLat0()),
                    cnt[c], radius, cnt[c] == 0 ? 1.0 : wsum[c] / cnt[c]));
        }
        return out;
    }

    private static double silhouette(Projected p, Fit fit, int k) {
        int n = p.x().length;
        int step = Math.max(1, n / SILHOUETTE_SAMPLE);
        double total = 0;
        int counted = 0;
        for (int i = 0; i < n; i += step) {
            double[] sum = new double[k];
            int[] cnt = new int[k];
            for (int j = 0; j < n; j++) {
                if (j == i) continue;
                int c = fit.assign()[j];
                sum[c] += Math.sqrt(sq(p.x()[i] - p.x()[j]) + sq(p.y()[i] - p.y()[j]));
                cnt[c]++;
            }
            int own = fit.assign()[i];
            counted++;
            if (cnt[own] == 0) continue;                    // singleton cluster: silhouette 0
            double a = sum[own] / cnt[own];
            double b = Double.MAX_VALUE;
            for (int c = 0; c < k; c++) {
                if (c != own && cnt[c] > 0) b = Math.min(b, sum[c] / cnt[c]);
            }
            if (b == Double.MAX_VALUE) continue;
            double m = Math.max(a, b);
            total += m == 0 ? 0 : (b - a) / m;
        }
        return counted == 0 ? -1 : total / counted;
    }

    private static int nearest(double x, double y, double[] cx, double[] cy) {
        int best = 0;
        double bd = Double.MAX_VALUE;
        for (int c = 0; c < cx.length; c++) {
            double d = sq(x - cx[c]) + sq(y - cy[c]);
            if (d < bd) {
                bd = d;
                best = c;
            }
        }
        return best;
    }

    private static double sq(double v) {
        return v * v;
    }
}
