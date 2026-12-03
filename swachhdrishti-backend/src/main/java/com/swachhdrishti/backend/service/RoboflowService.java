package com.swachhdrishti.backend.service;

import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Classifies a garbage photo with the YOLOv11 model hosted on Roboflow.
 *
 * Real mode (roboflow.mock=false):
 *  - photos uploaded to THIS server are read from disk and sent to Roboflow as a base64
 *    body. (Roboflow's cloud cannot fetch http://localhost/... so passing the URL would
 *    always fail and silently fall back.)
 *  - any other public photo URL is passed to Roboflow with the image= parameter.
 *  The response becomes: dominant class, boxes, and coverage = UNION area of confident
 *  boxes / image area.
 *
 * Failure policy from the paper: a hard timeout and, on any error / timeout / no confident
 * box, return the fallback (Mixed, 20 % coverage -> severity 3) flagged as not confident so a
 * human reviews it. Complaint submission is never blocked by the AI.
 *
 * Mock mode (default) produces deterministic synthetic boxes so the whole pipeline - including
 * the annotated-photo view - works with no Roboflow account. The portal labels it "demo stand-in".
 */
@Service
public class RoboflowService {

    private static final Logger log = LoggerFactory.getLogger(RoboflowService.class);

    /** Coverage used by the fallback; falls inside the severity-3 band (15-35 %). */
    static final double FALLBACK_COVERAGE_PCT = 20.0;

    /** Never store/return more boxes than this (keeps the DB column and the JSON small). */
    static final int MAX_BOXES = 30;

    private static final Pattern LOCAL_UPLOAD = Pattern.compile("^/uploads/([A-Za-z0-9-]{36}\\.(jpg|png|webp))$");

    @Value("${roboflow.mock:true}")
    private boolean mockMode;

    @Value("${roboflow.api.key:}")
    private String apiKey;

    @Value("${roboflow.model.url:}")
    private String modelUrl;

    @Value("${roboflow.confidence-threshold:0.495}")
    private double confidenceThreshold;

    @Value("${app.upload-dir:uploads}")
    private String uploadDir;

    private final RestTemplate restTemplate;

    public RoboflowService(RestTemplate restTemplate) {
        this.restTemplate = restTemplate;
    }

    /** One detected garbage box in image pixels (x1,y1 = top-left; x2,y2 = bottom-right). */
    public record Detection(String label, double confidence, double x1, double y1, double x2, double y2) {}

    /**
     * @param garbageType        dominant waste class
     * @param boundingBoxAreaPct garbage coverage of the frame, 0-100
     * @param confident          false when the fallback was used (needs human review)
     * @param detections         the confident boxes (empty for the fallback)
     * @param imageWidth         pixel width the boxes refer to (0 if unknown)
     * @param imageHeight        pixel height the boxes refer to (0 if unknown)
     */
    public record DetectionResult(String garbageType, double boundingBoxAreaPct, boolean confident,
                                  List<Detection> detections, int imageWidth, int imageHeight) {

        /** Compatibility constructor: a result without box details. */
        public DetectionResult(String garbageType, double boundingBoxAreaPct, boolean confident) {
            this(garbageType, boundingBoxAreaPct, confident, List.of(), 0, 0);
        }

        static DetectionResult fallback() {
            return new DetectionResult("Mixed", FALLBACK_COVERAGE_PCT, false);
        }
    }

    public DetectionResult classify(String photoUrl) {
        if (mockMode) {
            return mockDetection(photoUrl);
        }
        if (modelUrl == null || modelUrl.isBlank() || apiKey == null || apiKey.isBlank()) {
            log.warn("roboflow.mock=false but ROBOFLOW_API_KEY / ROBOFLOW_MODEL_URL are not set - using fallback.");
            return DetectionResult.fallback();
        }

        try {
            JsonNode response;
            byte[] local = readLocalUpload(photoUrl);
            if (local != null) {
                URI uri = UriComponentsBuilder.fromUriString(modelUrl)
                        .queryParam("api_key", "{key}")
                        .encode()
                        .buildAndExpand(Map.of("key", apiKey))
                        .toUri();
                HttpHeaders headers = new HttpHeaders();
                headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
                String body = Base64.getEncoder().encodeToString(local);
                response = restTemplate.postForObject(uri, new HttpEntity<>(body, headers), JsonNode.class);
            } else {
                URI uri = UriComponentsBuilder.fromUriString(modelUrl)
                        .queryParam("api_key", "{key}")
                        .queryParam("image", "{image}")
                        .encode()
                        .buildAndExpand(Map.of("key", apiKey, "image", photoUrl))
                        .toUri();
                response = restTemplate.postForObject(uri, null, JsonNode.class);
            }
            return parseResponse(response, confidenceThreshold);

        } catch (Exception e) {
            // Timeout, network error, bad status, bad JSON...
            log.warn("Roboflow call failed ({}), using fallback classification.", e.toString());
            return DetectionResult.fallback();
        }
    }

    /**
     * If the URL points at a photo THIS server stored, return its bytes; otherwise null.
     * Only the exact random file names produced by UploadController are accepted, so this can
     * never be used to read other files.
     */
    byte[] readLocalUpload(String photoUrl) {
        try {
            String path = URI.create(photoUrl).getPath();
            Matcher m = path == null ? null : LOCAL_UPLOAD.matcher(path);
            if (m == null || !m.matches()) return null;
            Path dir = Paths.get(uploadDir).toAbsolutePath().normalize();
            Path file = dir.resolve(m.group(1)).normalize();
            if (!file.startsWith(dir) || !Files.isRegularFile(file)) return null;
            return Files.readAllBytes(file);
        } catch (Exception e) {
            return null;
        }
    }

    /** Package-private + static so it can be unit-tested without HTTP. */
    static DetectionResult parseResponse(JsonNode root, double threshold) {
        if (root == null) return DetectionResult.fallback();

        double imgW = root.path("image").path("width").asDouble(0);
        double imgH = root.path("image").path("height").asDouble(0);
        if (imgW <= 0 || imgH <= 0) return DetectionResult.fallback();

        List<BoxGeometry.Box> boxes = new ArrayList<>();
        List<Detection> detections = new ArrayList<>();
        Map<String, Double> areaByClass = new HashMap<>();

        for (JsonNode p : root.path("predictions")) {
            double conf = p.path("confidence").asDouble(0);
            if (conf < threshold) continue;

            // Roboflow boxes are centre-based: x, y = centre; width, height.
            double cx = p.path("x").asDouble();
            double cy = p.path("y").asDouble();
            double w = p.path("width").asDouble();
            double h = p.path("height").asDouble();

            BoxGeometry.Box box = new BoxGeometry.Box(
                    Math.max(0, cx - w / 2), Math.max(0, cy - h / 2),
                    Math.min(imgW, cx + w / 2), Math.min(imgH, cy + h / 2));
            if (box.area() <= 0) continue;

            String label = p.path("class").asText("Mixed");
            boxes.add(box);
            detections.add(new Detection(label, round3(conf), round1(box.x1()), round1(box.y1()),
                    round1(box.x2()), round1(box.y2())));
            areaByClass.merge(label, box.area(), Double::sum);
        }

        if (boxes.isEmpty()) return DetectionResult.fallback();

        double coveragePct = Math.min(100.0, BoxGeometry.unionArea(boxes) / (imgW * imgH) * 100.0);
        String dominant = areaByClass.entrySet().stream()
                .max(Map.Entry.comparingByValue())
                .map(Map.Entry::getKey)
                .orElse("Mixed");

        // Coverage above used ALL boxes; only the stored/returned list is capped (largest first).
        List<Detection> kept = detections.stream()
                .sorted(Comparator.comparingDouble((Detection d) -> -(d.x2() - d.x1()) * (d.y2() - d.y1())))
                .limit(MAX_BOXES)
                .toList();

        return new DetectionResult(dominant, Math.round(coveragePct * 10) / 10.0, true,
                kept, (int) Math.round(imgW), (int) Math.round(imgH));
    }

    /**
     * Deterministic offline stand-in (ROBOFLOW_MOCK=true). The SAME photo URL always yields the
     * same boxes; coverage is computed from the boxes (union area), exactly like the real path,
     * so what the portal draws is consistent with the severity shown.
     */
    DetectionResult mockDetection(String photoUrl) {
        final int w = 640, h = 480;
        String[] types = {"Plastic", "Organic", "Construction Debris", "Mixed", "E-Waste"};
        int hash = photoUrl == null ? 0 : photoUrl.hashCode();
        Random rnd = new Random(hash);
        String type = types[Math.floorMod(hash, types.length)];

        double targetPct = 1 + Math.floorMod(hash / 7, 70);          // 1..70 % -> spreads over all severities
        double area = w * h * targetPct / 100.0;
        double bh = Math.min(h, Math.sqrt(area * 3.0 / 4.0));         // 4:3 box
        double bw = Math.min(w, area / bh);
        double x1 = rnd.nextDouble() * (w - bw);
        double y1 = rnd.nextDouble() * (h - bh);

        List<Detection> dets = new ArrayList<>();
        List<BoxGeometry.Box> boxes = new ArrayList<>();
        dets.add(new Detection(type, round3(0.55 + rnd.nextDouble() * 0.4),
                round1(x1), round1(y1), round1(x1 + bw), round1(y1 + bh)));
        boxes.add(new BoxGeometry.Box(x1, y1, x1 + bw, y1 + bh));

        int extra = rnd.nextInt(3);                                    // 0-2 small secondary boxes
        for (int i = 0; i < extra; i++) {
            double sw = 30 + rnd.nextDouble() * 50, sh = 25 + rnd.nextDouble() * 40;
            double sx = rnd.nextDouble() * (w - sw), sy = rnd.nextDouble() * (h - sh);
            dets.add(new Detection(types[rnd.nextInt(types.length)], round3(0.5 + rnd.nextDouble() * 0.45),
                    round1(sx), round1(sy), round1(sx + sw), round1(sy + sh)));
            boxes.add(new BoxGeometry.Box(sx, sy, sx + sw, sy + sh));
        }

        double coverage = Math.min(100.0, BoxGeometry.unionArea(boxes) / (w * h) * 100.0);
        return new DetectionResult(type, Math.round(coverage * 10) / 10.0, true, dets, w, h);
    }

    private static double round1(double v) { return Math.round(v * 10) / 10.0; }
    private static double round3(double v) { return Math.round(v * 1000) / 1000.0; }
}
