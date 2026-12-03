package com.swachhdrishti.backend.controller;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Non-sensitive runtime settings the Staff Portal needs BEFORE anyone signs in
 * (served without a token). Nothing secret may ever be added here.
 */
@RestController
@RequestMapping("/api/public")
public class PublicController {

    @Value("${app.demo-mode:false}")
    private boolean demoMode;

    @Value("${roboflow.mock:true}")
    private boolean roboflowMock;

    @Value("${roboflow.confidence-threshold:0.495}")
    private double confidenceThreshold;

    @Value("${app.repeat-monitor.window-hours:72}")
    private long repeatWindowHours;

    @Value("${app.repeat-monitor.radius-meters:50}")
    private double repeatRadiusMeters;

    // Geofence limits (Phase 3). Defaults let this class compile and run before Phase 3 exists.
    @Value("${app.geofence.max-accuracy-meters:75}")
    private double maxAccuracyMeters;

    @Value("${app.geofence.max-speed-kmh:200}")
    private double maxSpeedKmh;

    @GetMapping("/config")
    public Map<String, Object> config() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("app", "SwachhDrishti");
        m.put("demoMode", demoMode);
        // "mock" = offline stand-in detector, "live" = real YOLOv11 on Roboflow. Be honest in the UI.
        m.put("aiMode", roboflowMock ? "mock" : "live");
        m.put("confidenceThreshold", confidenceThreshold);
        m.put("repeatWindowHours", repeatWindowHours);
        m.put("repeatRadiusMeters", repeatRadiusMeters);
        m.put("geofenceMaxAccuracyMeters", maxAccuracyMeters);
        m.put("geofenceMaxSpeedKmh", maxSpeedKmh);
        return m;
    }
}
