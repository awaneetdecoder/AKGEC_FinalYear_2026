package com.swachhdrishti.backend;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Phase 3: telemetry is REQUIRED here, and spoofing attempts are rejected AND logged as suspicious. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("h2")
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:itest-geo;MODE=MySQL;DB_CLOSE_DELAY=-1",
        "staff.access-code=test-code",
        "app.upload-dir=target/test-uploads-geo",
        "app.hotspot.initial-delay-ms=3600000",
        "app.repeat-monitor.initial-delay-ms=3600000",
        "app.geofence.require-telemetry=true"
})
class GeofenceHardeningIntegrationTest {

    private static final String JSON = MediaType.APPLICATION_JSON_VALUE;
    private static final String PASSWORD = "Str0ng-pass-2026";
    // Seeded zone "Sector 12 Landfill"
    private static final double ZONE_LAT = 28.6692, ZONE_LNG = 77.4538;

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;

    private String signUp(String email, String role, String code) throws Exception {
        mvc.perform(post("/api/auth/register").contentType(JSON).content(mapper.writeValueAsString(Map.of(
                "name", "T " + role, "email", email, "password", PASSWORD, "role", role, "accessCode", code))))
                .andExpect(status().isCreated());
        MvcResult r = mvc.perform(post("/api/auth/login").contentType(JSON)
                .content(mapper.writeValueAsString(Map.of("email", email, "password", PASSWORD))))
                .andExpect(status().isOk()).andReturn();
        return "Bearer " + mapper.readTree(r.getResponse().getContentAsString()).get("token").asText();
    }

    private long newAssignedComplaint(String citizen, String worker) throws Exception {
        MvcResult r = mvc.perform(post("/api/complaints").header("Authorization", citizen).contentType(JSON)
                .content(mapper.writeValueAsString(Map.of("photoUrl", "https://example.com/g-" + System.nanoTime() + ".jpg",
                        "latitude", 28.5, "longitude", 77.2)))).andExpect(status().isCreated()).andReturn();
        long id = mapper.readTree(r.getResponse().getContentAsString()).get("complaintId").asLong();
        mvc.perform(post("/api/worker/complaints/" + id + "/assign").header("Authorization", worker)).andExpect(status().isOk());
        return id;
    }

    private String body(long id, double lat, double lng, Double accuracy, Boolean mocked) throws Exception {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("complaintId", id); m.put("workerLatitude", lat); m.put("workerLongitude", lng);
        if (accuracy != null) m.put("accuracyMeters", accuracy);
        if (mocked != null) m.put("mocked", mocked);
        return mapper.writeValueAsString(m);
    }

    private void verify(String worker, String body, boolean expectVerified) throws Exception {
        mvc.perform(post("/api/worker/verify").header("Authorization", worker).contentType(JSON).content(body))
                .andExpect(status().isOk()).andExpect(jsonPath("$.verified").value(expectVerified));
    }

    @Test
    void missingTelemetryMockFlagAndCoarseFixAreRejected() throws Exception {
        String citizen = signUp("geo-c1@example.com", "CITIZEN", "");
        String worker = signUp("geo-w1@example.com", "WORKER", "test-code");
        long id = newAssignedComplaint(citizen, worker);

        verify(worker, body(id, ZONE_LAT, ZONE_LNG, null, null), false);       // no accuracy
        verify(worker, body(id, ZONE_LAT, ZONE_LNG, 5.0, true), false);        // mock provider
        verify(worker, body(id, ZONE_LAT, ZONE_LNG, 300.0, null), false);      // too coarse
        verify(worker, body(id, ZONE_LAT + 0.0002, ZONE_LNG, 8.0, false), true); // honest, ~22 m, ±8 m
    }

    @Test
    void teleportJumpIsRejectedAndFlaggedSuspicious() throws Exception {
        String citizen = signUp("geo-c2@example.com", "CITIZEN", "");
        String worker = signUp("geo-w2@example.com", "WORKER", "test-code");
        String officer = signUp("geo-o2@example.com", "OFFICER", "test-code");
        long id = newAssignedComplaint(citizen, worker);

        verify(worker, body(id, ZONE_LAT + 0.001347, ZONE_LNG, 5.0, null), false);   // ~150 m outside: plain rejection
        verify(worker, body(id, 28.6139, 77.2090, 5.0, null), false);                 // ~26 km away "instantly": jump
        verify(worker, body(id, ZONE_LAT + 0.0002, ZONE_LNG, 5.0, null), true);       // back inside: plausible vs the 150 m fix

        MvcResult logs = mvc.perform(get("/api/officer/disposal-logs").header("Authorization", officer))
                .andExpect(status().isOk()).andReturn();
        JsonNode arr = mapper.readTree(logs.getResponse().getContentAsString());
        long suspicious = 0, forThisComplaint = 0;
        for (JsonNode n : arr) {
            if (n.path("complaintId").asLong() != id) continue;      // other tests share this database
            forThisComplaint++;
            if (n.path("suspicious").asBoolean()) suspicious++;
        }
        assertEquals(3, forThisComplaint);
        assertEquals(1, suspicious);                                  // only the teleport attempt

        MvcResult stats = mvc.perform(get("/api/officer/stats").header("Authorization", officer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.suspiciousCleanupAttempts").isNumber()).andReturn();
        assertTrue(mapper.readTree(stats.getResponse().getContentAsString()).get("suspiciousCleanupAttempts").asLong() >= 1);
    }
}
