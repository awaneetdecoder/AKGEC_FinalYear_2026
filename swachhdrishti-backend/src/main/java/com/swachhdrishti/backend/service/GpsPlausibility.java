package com.swachhdrishti.backend.service;

/**
 * Server-side plausibility rules for a worker's reported position (paper 4.2 / 5.4-v).
 *
 * The paper admits that a browser cannot read Android's mock-location flag, so a spoofed
 * position could pass the Haversine check. These rules do NOT make spoofing impossible - a
 * rooted device can forge any telemetry - but they remove the cheap attacks:
 *  1. an explicit mock-location flag (sent by a native client),
 *  2. a missing accuracy value when the deployment requires telemetry,
 *  3. a GPS fix too coarse to prove "within 50 m",
 *  4. an impossible jump versus the same worker's previous good fix (teleporting).
 *
 * Pure logic, no Spring: unit-tested in GpsPlausibilityTest.
 */
public final class GpsPlausibility {

    private static final HaversineService HAVERSINE = new HaversineService();

    private GpsPlausibility() {}

    /** @param requireTelemetry reject requests that carry no accuracy value */
    public record Policy(boolean requireTelemetry, double maxAccuracyMeters,
                         double maxSpeedKmh, double minIntervalSeconds) {}

    /** The same worker's previous trustworthy fix and how many seconds ago it was recorded (server clock). */
    public record Previous(double lat, double lng, long secondsAgo) {}

    public record Verdict(boolean ok, String reason) {
        static final Verdict OK = new Verdict(true, null);
        static Verdict reject(String reason) { return new Verdict(false, reason); }
    }

    public static Verdict check(Policy policy, Double accuracyMeters, Boolean mocked,
                                Previous previous, double lat, double lng) {
        if (Boolean.TRUE.equals(mocked)) {
            return Verdict.reject("mock/simulated location provider detected");
        }
        if (accuracyMeters == null) {
            if (policy.requireTelemetry()) {
                return Verdict.reject("GPS accuracy was not reported (a telemetry-enabled client is required)");
            }
        } else if (accuracyMeters > policy.maxAccuracyMeters()) {
            return Verdict.reject(String.format("GPS accuracy ±%.0f m is too coarse (maximum %.0f m)",
                    accuracyMeters, policy.maxAccuracyMeters()));
        }

        if (previous != null) {
            double metres = HAVERSINE.distanceInMeters(previous.lat(), previous.lng(), lat, lng);
            // Never divide by ~0: two attempts a few ms apart are treated as policy.minIntervalSeconds apart.
            double seconds = Math.max(previous.secondsAgo(), policy.minIntervalSeconds());
            double kmh = metres / seconds * 3.6;
            if (kmh > policy.maxSpeedKmh()) {
                return Verdict.reject(String.format(
                        "implausible position jump: %.1f km in %.0f s (%.0f km/h, limit %.0f km/h)",
                        metres / 1000.0, seconds, kmh, policy.maxSpeedKmh()));
            }
        }
        return Verdict.OK;
    }
}
