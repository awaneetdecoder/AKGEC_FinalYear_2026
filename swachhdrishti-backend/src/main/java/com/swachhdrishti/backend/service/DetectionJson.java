package com.swachhdrishti.backend.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.Collections;
import java.util.List;

/**
 * (De)serialises the list of YOLO boxes stored on a complaint, so the portal can
 * draw the detections on top of the citizen's photo.
 * Failure here must never break a request: bad or missing JSON simply means "no boxes".
 */
public final class DetectionJson {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final TypeReference<List<RoboflowService.Detection>> TYPE = new TypeReference<>() {};

    private DetectionJson() {}

    public static String toJson(List<RoboflowService.Detection> detections) {
        if (detections == null || detections.isEmpty()) return null;
        try {
            return MAPPER.writeValueAsString(detections);
        } catch (Exception e) {
            return null;
        }
    }

    public static List<RoboflowService.Detection> fromJson(String json) {
        if (json == null || json.isBlank()) return Collections.emptyList();
        try {
            return MAPPER.readValue(json, TYPE);
        } catch (Exception e) {
            return Collections.emptyList();
        }
    }
}
