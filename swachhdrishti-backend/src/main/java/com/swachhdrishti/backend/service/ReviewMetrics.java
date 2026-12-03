package com.swachhdrishti.backend.service;

import java.util.List;

/**
 * Agreement between the AI severity and the officer's rating (paper limitation 5.4-ii:
 * "thresholds have not yet been compared with ratings by sanitation officers").
 * Pure maths, no Spring, so it is trivially unit-testable.
 *
 * @param matrix matrix[ai-1][officer-1] = number of complaints with that (AI, officer) pair
 * @param bias   mean(officer - ai): positive means the AI UNDER-estimates severity
 */
public final class ReviewMetrics {

    private ReviewMetrics() {}

    public record Stats(long reviewed, long confirmed, long adjusted,
                        double agreementRate, double withinOneRate,
                        double meanAbsError, double bias, int[][] matrix) {}

    /** @param pairs each element is {aiSeverity, officerSeverity}, both 1..5 */
    public static Stats compute(List<int[]> pairs) {
        int[][] matrix = new int[5][5];
        long n = 0, same = 0, withinOne = 0;
        double absSum = 0, diffSum = 0;

        for (int[] p : pairs) {
            int ai = p[0], off = p[1];
            if (ai < 1 || ai > 5 || off < 1 || off > 5) continue;   // ignore corrupt rows
            matrix[ai - 1][off - 1]++;
            n++;
            if (ai == off) same++;
            if (Math.abs(ai - off) <= 1) withinOne++;
            absSum += Math.abs(ai - off);
            diffSum += off - ai;
        }
        if (n == 0) return new Stats(0, 0, 0, 0, 0, 0, 0, matrix);
        return new Stats(n, same, n - same,
                round3((double) same / n), round3((double) withinOne / n),
                round3(absSum / n), round3(diffSum / n), matrix);
    }

    private static double round3(double v) { return Math.round(v * 1000) / 1000.0; }
}
