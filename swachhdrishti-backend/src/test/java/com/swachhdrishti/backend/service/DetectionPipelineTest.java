package com.swachhdrishti.backend.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestTemplate;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Phase 1: boxes are kept, round-trip through JSON, and the mock stays consistent with real maths. */
class DetectionPipelineTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static JsonNode json(String s) throws Exception {
        return MAPPER.readTree(s);
    }

    @Test
    void parseKeepsConfidentBoxesInCornerFormat() throws Exception {
        // 200x100 box centred at (300,200) on a 640x480 image -> corners (200,150)-(400,250)
        var r = RoboflowService.parseResponse(json("""
                {"image":{"width":640,"height":480},
                 "predictions":[
                   {"x":300,"y":200,"width":200,"height":100,"confidence":0.9,"class":"2A"},
                   {"x":50,"y":50,"width":20,"height":20,"confidence":0.2,"class":"1B"}]}
                """), 0.495);

        assertTrue(r.confident());
        assertEquals(1, r.detections().size());          // the 0.2 box is below the threshold
        var d = r.detections().get(0);
        assertEquals("2A", d.label());
        assertEquals(200.0, d.x1(), 0.11);
        assertEquals(150.0, d.y1(), 0.11);
        assertEquals(400.0, d.x2(), 0.11);
        assertEquals(250.0, d.y2(), 0.11);
        assertEquals(640, r.imageWidth());
        assertEquals(480, r.imageHeight());
        assertEquals(200.0 * 100.0 / (640.0 * 480.0) * 100.0, r.boundingBoxAreaPct(), 0.1);
    }

    @Test
    void fallbackHasNoBoxes() {
        var r = RoboflowService.parseResponse(null, 0.495);
        assertFalse(r.confident());
        assertTrue(r.detections().isEmpty());
        assertEquals(0, r.imageWidth());
    }

    @Test
    void boxListIsCappedButCoverageUsesEveryBox() throws Exception {
        StringBuilder sb = new StringBuilder("{\"image\":{\"width\":1000,\"height\":1000},\"predictions\":[");
        for (int i = 0; i < 40; i++) {
            if (i > 0) sb.append(',');
            // 40 disjoint 10x10 boxes along a row
            sb.append("{\"x\":").append(10 + i * 20).append(",\"y\":10,\"width\":10,\"height\":10,\"confidence\":0.9,\"class\":\"waste\"}");
        }
        sb.append("]}");
        var r = RoboflowService.parseResponse(json(sb.toString()), 0.495);
        assertEquals(RoboflowService.MAX_BOXES, r.detections().size());
        assertEquals(40 * 100.0 / 1_000_000.0 * 100.0, r.boundingBoxAreaPct(), 0.1);   // all 40 counted
    }

    @Test
    void detectionJsonRoundTrips() {
        var in = List.of(new RoboflowService.Detection("garbage", 0.81, 1.5, 2.5, 100.0, 200.0));
        var out = DetectionJson.fromJson(DetectionJson.toJson(in));
        assertEquals(in, out);
        assertNull(DetectionJson.toJson(List.of()));
        assertTrue(DetectionJson.fromJson("not json").isEmpty());
        assertTrue(DetectionJson.fromJson(null).isEmpty());
    }

    @Test
    void mockIsDeterministicAndInternallyConsistent() {
        RoboflowService svc = new RoboflowService(new RestTemplate());
        var severity = new SeverityService();
        boolean[] seen = new boolean[6];

        for (int i = 0; i < 400; i++) {
            String url = "https://example.com/photo-" + i + ".jpg";
            var a = svc.mockDetection(url);
            var b = svc.mockDetection(url);
            assertEquals(a, b);                                   // deterministic

            assertTrue(a.confident());
            assertFalse(a.detections().isEmpty());
            List<BoxGeometry.Box> boxes = new ArrayList<>();
            for (var d : a.detections()) {
                assertTrue(d.x1() >= 0 && d.y1() >= 0 && d.x2() <= a.imageWidth() + 0.2 && d.y2() <= a.imageHeight() + 0.2);
                boxes.add(new BoxGeometry.Box(d.x1(), d.y1(), d.x2(), d.y2()));
            }
            double recomputed = BoxGeometry.unionArea(boxes) / (a.imageWidth() * a.imageHeight()) * 100.0;
            assertEquals(recomputed, a.boundingBoxAreaPct(), 0.6);   // coverage matches the drawn boxes
            seen[severity.calculateSeverity(a.boundingBoxAreaPct())] = true;
        }
        for (int s = 1; s <= 5; s++) assertTrue(seen[s], "mock never produced severity " + s);
    }
}
