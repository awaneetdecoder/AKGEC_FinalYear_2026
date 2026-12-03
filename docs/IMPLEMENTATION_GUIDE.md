# SwachhDrishti — Implementation Guide (Phases 0–5)

You are turning the repository into a system that **does what the paper claims and can be demonstrated**.
Every file below is complete. Apply the phases **in order**; each one ends with a test you can run before moving on.

## 0. Read this first

### What I found in the repository
| # | Finding | Impact | Fixed in |
|---|---|---|---|
| 1 | `application.properties` and `application-h2.properties` are git-ignored | A fresh clone cannot start; README "Option A", `mvn verify` and CI all fail | Phase 0 |
| 2 | Portal calls `/api/public/config`, no such endpoint | Silent 401, no demo/AI-mode info | Phase 0 |
| 3 | Real Roboflow mode sends `http://localhost:8080/uploads/...` to Roboflow's cloud | Roboflow cannot fetch localhost, so **every real call silently fell back** to severity 3 | Phase 1 |
| 4 | Detection boxes are discarded after coverage is computed | Nothing to show on screen; severity not explainable | Phase 1 |
| 5 | Paper §4.1 human-in-the-loop (officer confirms/adjusts, then assigns) not implemented | Core paper claim missing | Phase 2 |
| 6 | Paper §4.2 / §5.4(v) spoof defences only "planned" | Browser spoofing trivially bypasses geofence | Phase 3 |
| 7 | No evidence tooling for §5.3, §5.4(i), §5.4(ii), §5.4(vi) | Limitations stay open | Phases 2, 4, 5 |
| 8 | No map, no demo mode, `DEMO_MODE` env var unused | Hard to present | Phases 3, 4, 5 |

### Paper claim → status
| Paper claim | Status after this guide |
|---|---|
| YOLOv11 coverage → 5 severity levels + SLA (Table 2) | Existing, now with boxes stored and drawn |
| Officer may confirm/adjust severity before assigning (§4.1) | **New** (Phase 2) |
| 3 s timeout, fallback Mixed/severity 3, flagged for review (§4.1) | Existing; timeout now configurable; fallback rows excluded from agreement stats |
| Haversine ≤ 50 m, server-side, no override (§4.2) | Existing |
| Spoof handling: mock flag (Flutter) + server plausibility checks (§4.2, §6) | Flutter flag existing; **server checks new** (Phase 3) |
| 72-hour repeat monitor every 6 h, chronic zones (§4.3) | Existing |
| K-Means weekly, risk level from density (§4.4) | Existing, **upgraded** (k-means++, metres, silhouette k, severity-weighted risk) |
| 8-table MySQL schema | Unchanged: only **new columns**, no new tables |
| Hotspot predictive value "not yet evaluated" (§5.3, 5.4-vi) | **Back-test tool** (Phase 4); needs real data to give a real answer |
| Severity thresholds "not compared with officers" (§5.4-ii) | **Agreement matrix** (Phase 2); needs real reviews |
| Metrics on validation set that selected the checkpoint (§5.4-i) | **Evaluation script** (Phase 5); needs a fresh labelled test set |

### ⚠ One paper/code mismatch you must resolve before submitting
The paper (§3, Fig. 1) says photographs are stored in **Firebase Cloud Storage**. The code stores them on **local disk** (`UploadController`, `app.upload-dir`). Either change the paper sentence to "photographs are stored through an upload service (local disk in the current build; Firebase Cloud Storage planned)", or implement Firebase. I did not implement Firebase (it needs your Firebase project and credentials).

### What was and was not verified
I ran these in a sandbox. Be clear about what that does and does not prove:

| Verified by running | Not verified (no Spring Boot/Maven Central/DB/phone available to me) |
|---|---|
| 45 JUnit 5 tests on the logic classes (existing K-Means/Haversine/Severity/BoxGeometry/Roboflow-parsing tests **plus** the new ones) | `mvn verify` of the full project |
| 19 Staff-Portal UI checks in jsdom with a mocked API (tabs, modal, boxes, review POST, simulator payloads) | Spring Boot start-up, JPA mapping of the new columns, `@Valid` binding |
| JS syntax of every portal script | `ApiFlowIntegrationTest` and the new `GeofenceHardeningIntegrationTest` |
| Java syntax of every file | Real Roboflow calls, MySQL, Flutter app |

**So: after each phase run the test command given. If Maven reports a compile error, paste it to me; it will be a small fix.**

### Design decisions you should know about
* **The portal is not rewritten.** Phase 0 adds a tiny extension registry (`ext`) to `index.html` (a handful of find/replace edits). Phases 1–4 are then *new files* in `static/js/`, each loaded with one `<script>` line. This keeps edits small and every phase independently testable.
* **No new database tables.** New nullable columns are added by Hibernate (`ddl-auto=update`), so existing data survives.
* **Demo mode never weakens security.** It only reveals a GPS *simulator* in the UI; the simulator sends coordinates like a spoofing client and the server decides.
* **`app.geofence.require-telemetry` defaults to `false`** so old clients and the original integration test keep working. Set `GEOFENCE_REQUIRE_TELEMETRY=true` for demos/production (Docker compose already does).

---


# Phase 0 — Make the project start, and add portal extension points

**Goal.** A fresh clone must build, test and run. The portal gets a small plug-in registry so later phases are additive.

**Paper link.** Prerequisite for everything (README Option A, CI, tests).

## Files in this phase

| Action | File |
|---|---|
| CHANGE (apply diff) | `.gitignore` |
| NEW | `docs/SETUP_GUIDE.md` |
| NEW | `swachhdrishti-backend/src/main/java/com/swachhdrishti/backend/controller/PublicController.java` |
| CHANGE (replace whole file) | `swachhdrishti-backend/src/main/java/com/swachhdrishti/backend/security/JwtAuthFilter.java` |
| NEW | `swachhdrishti-backend/src/main/resources/application-h2.properties` |
| NEW | `swachhdrishti-backend/src/main/resources/application.properties` |
| EDIT (find/replace, 17 edits) | `swachhdrishti-backend/src/main/resources/static/index.html` |

> `index.html` is edited, not replaced. Apply every edit below (each *find* text appears exactly once in the original file).


## `index.html` edits

Open `swachhdrishti-backend/src/main/resources/static/index.html`. For each edit, find the **FIND** text (it occurs exactly once) and replace it with the **REPLACE** text.

**Edit 1.** Add the `ext` extension-point registry right after the `state` object.

FIND:
```javascript
  complaints: [], zones: [], verifyingId: null,
};
```
REPLACE WITH:
```javascript
  complaints: [], zones: [], verifyingId: null,
};

/* Extension points: later phases register modules here (see /js/*.js).
   Keeps this file stable while features are added as separate, testable scripts. */
const ext = {
  officerTabs: [],   // { id, label, render(bodyEl) }  -> extra tabs in the officer view
  verifyTools: [],   // fn(complaint, panelEl)          -> extra widgets in the "Mark cleaned" panel
  onReported: [],    // fn(complaint)                   -> after a citizen submits a report
  onConfig: [],      // fn(config)                      -> after /api/public/config is loaded
  openDetail: null,  // fn(complaintId)                 -> complaint detail modal
};
```

**Edit 2.** Worker queue: add a Details button to every row.

FIND:
```javascript
      let actions = '';

```
REPLACE WITH:
```javascript
      let actions = `<button class="sm ghost" data-action="detail" data-id="${esc(c.complaintId)}">Details</button> `;

```

**Edit 3.** Worker queue: keep the Details button when a job is taken by someone else.

FIND:
```javascript
      if (takenByOther) actions = 
```
REPLACE WITH:
```javascript
      if (takenByOther) actions += 
```

**Edit 4.** Officer queue: extra header cell for the Review button.

FIND:
```javascript
table(['#', 'Type', 'Sev', 'Coverage', 'SLA', 'Status', 'Worker', 'Location', 'Filed'],
```
REPLACE WITH:
```javascript
table(['#', 'Type', 'Sev', 'Coverage', 'SLA', 'Status', 'Worker', 'Location', 'Filed', ''],
```

**Edit 5.** Officer queue: Review button per row.

FIND:
```javascript
<td>${coords(c.latitude, c.longitude)}</td><td>${fmtTime(c.createdAt)}</td></tr>`), 'No complaints yet.');
```
REPLACE WITH:
```javascript
<td>${coords(c.latitude, c.longitude)}</td><td>${fmtTime(c.createdAt)}</td>
          <td><button class="sm ghost" data-action="detail" data-id="${esc(c.complaintId)}">Review</button></td></tr>`), 'No complaints yet.');
```

**Edit 6.** Citizen 'My reports': Details button.

FIND:
```javascript
  $('myReports').innerHTML = table(['#', 'Type', 'Sev', 'Status', 'Filed'],
    mine.map((c) => `<tr><td>${esc(c.complaintId)}</td><td>${esc(c.garbageType)}</td><td>${sev(c.severity)}</td><td>${badge(c.status)}</td><td>${fmtTime(c.createdAt)}</td></tr>`),
```
REPLACE WITH:
```javascript
  $('myReports').innerHTML = table(['#', 'Type', 'Sev', 'Status', 'Filed', ''],
    mine.map((c) => `<tr><td>${esc(c.complaintId)}</td><td>${esc(c.garbageType)}</td><td>${sev(c.severity)}</td><td>${badge(c.status)}</td><td>${fmtTime(c.createdAt)}</td>
      <td><button class="sm ghost" data-action="detail" data-id="${esc(c.complaintId)}">Details</button></td></tr>`),
```

**Edit 7.** After a successful report, notify plug-ins (Phase 1 draws the annotated photo).

FIND:
```javascript
    $('photoUrl').value = ''; $('photoFile').value = ''; previewPhoto();
    await loadCitizen();
```
REPLACE WITH:
```javascript
    $('photoUrl').value = ''; $('photoFile').value = ''; previewPhoto();
    ext.onReported.forEach((f) => f(c));
    await loadCitizen();
```

**Edit 8.** Verify panel: let plug-ins add widgets (Phase 3 adds the GPS simulator).

FIND:
```javascript
    <div id="verifyResult"></div>`;
}
```
REPLACE WITH:
```javascript
    <div id="verifyResult"></div>`;
  ext.verifyTools.forEach((f) => f(c, p));
}
```

**Edit 9.** sendVerify accepts extra telemetry (accuracy, mocked flag).

FIND:
```javascript
async function sendVerify(lat, lng) {
```
REPLACE WITH:
```javascript
async function sendVerify(lat, lng, extra = {}) {
```

**Edit 10.** Send the extra telemetry to the server.

FIND:
```javascript
workerLatitude: lat, workerLongitude: lng });
```
REPLACE WITH:
```javascript
workerLatitude: lat, workerLongitude: lng, ...extra });
```

**Edit 11.** Real GPS path now also reports the browser's accuracy estimate.

FIND:
```javascript
try { const g = await getGps(); await sendVerify(g.lat, g.lng); }
```
REPLACE WITH:
```javascript
try { const g = await getGps(); await sendVerify(g.lat, g.lng, { accuracyMeters: g.accuracy }); }
```

**Edit 12.** Officer view: create buttons for plug-in tabs.

FIND:
```javascript
  await renderOfficerTab();
}
async function renderOfficerTab() {
```
REPLACE WITH:
```javascript
  renderExtraTabs();
  await renderOfficerTab();
}
function renderExtraTabs() {
  const bar = $('officerTabs');
  ext.officerTabs.forEach((t) => {
    if (bar.querySelector(`[data-t="${t.id}"]`)) return;
    const b = document.createElement('button');
    b.dataset.action = 'oTab'; b.dataset.t = t.id; b.textContent = t.label; bar.appendChild(b);
  });
}
async function renderOfficerTab() {
```

**Edit 13.** Cleanup-log branch becomes explicit so plug-in tabs can use the final else.

FIND:
```javascript
    } else {
      const list = await api('/api/officer/disposal-logs');
```
REPLACE WITH:
```javascript
    } else if (t === 'logs') {
      const list = await api('/api/officer/disposal-logs');
```

**Edit 14.** Render plug-in tabs.

FIND:
```javascript
'No cleanup attempts yet.');
    }
  } catch (e) {
```
REPLACE WITH:
```javascript
'No cleanup attempts yet.');
    } else {
      const x = ext.officerTabs.find((o) => o.id === t);
      if (x) await x.render(body); else body.innerHTML = '<div class="empty">Unknown tab.</div>';
    }
  } catch (e) {
```

**Edit 15.** Click delegation for the Details/Review buttons.

FIND:
```javascript
    case 'runHotspots': runHotspots(); break;
```
REPLACE WITH:
```javascript
    case 'runHotspots': runHotspots(); break;
    case 'detail': if (ext.openDetail) ext.openDetail(Number(d.id)); break;
```

**Edit 16.** Tell plug-ins the runtime config (demo mode, AI mode).

FIND:
```javascript
  try { state.config = await api('/api/public/config'); } catch (_) { /* server may be down; login will say so */ }
```
REPLACE WITH:
```javascript
  try { state.config = await api('/api/public/config'); } catch (_) { /* server may be down; login will say so */ }
  ext.onConfig.forEach((f) => f(state.config || {}));
```

**Edit 17.** Start-up must wait for the `load` event so plug-ins have registered (otherwise a restored session can render before the extra tabs exist).

FIND:
```javascript
(async function init() {
  try { state.config
```
REPLACE WITH:
```javascript
(async function init() {
  // Plug-in scripts (/js/*.js) are loaded after this one; wait until they have registered themselves.
  if (document.readyState !== 'complete') await new Promise((r) => window.addEventListener('load', r, { once: true }));
  try { state.config
```

## Code

### `.gitignore` — CHANGE (apply this diff; `+` added, `-` removed)
```diff
--- before
+++ after
@@ -16,7 +16,5 @@
 .env.*
 !.env.example
-application.properties
 application-local.properties
-application-h2.properties
 *.pem
 *.key
```

### `docs/SETUP_GUIDE.md` — NEW FILE
```markdown
# SwachhDrishti — Setup Guide

## 1. Install once
| Tool | Version | Check |
|---|---|---|
| JDK | 17 or newer | `java -version` |
| Maven | 3.9+ | `mvn -version` |
| (optional) MySQL 8 or Docker | – | only for Option B / C |
| (optional) Flutter | 3.22+ | `flutter doctor` – only for the citizen mobile app |

## 2. Run the backend + Staff Portal (no database needed)

**Windows PowerShell**
```powershell
cd swachhdrishti-backend
$env:DEMO_MODE="true"             # shows the GPS simulator in the portal (optional)
$env:SEED_SAMPLE_DATA="true"      # ~40 placeholder complaints so the map/hotspots have data (optional)
mvn spring-boot:run "-Dspring-boot.run.profiles=h2"
```

**macOS / Linux**
```bash
cd swachhdrishti-backend
DEMO_MODE=true SEED_SAMPLE_DATA=true mvn spring-boot:run -Dspring-boot.run.profiles=h2
```

Open **http://localhost:8080** → *Create account*.
Citizen needs name/e-mail/password. Worker and Officer also need the staff code: `swachh-staff-2026` (h2 profile default).

## 3. Run the tests
```bash
cd swachhdrishti-backend
mvn verify
```

## 4. MySQL instead of H2
```powershell
$env:DB_PASSWORD="your-mysql-password"
$env:JWT_SECRET="at-least-32-random-characters-xxxxxxxxxxxxxxxx"
$env:STAFF_ACCESS_CODE="choose-a-code"
mvn spring-boot:run
```

## 5. Real YOLOv11 (Roboflow)
```powershell
$env:ROBOFLOW_MOCK="false"
$env:ROBOFLOW_API_KEY="..."
$env:ROBOFLOW_MODEL_URL="https://detect.roboflow.com/<project>/<version>"
$env:ROBOFLOW_TIMEOUT_MS="8000"   # Roboflow cold-starts can exceed 3 s; the paper's 3 s is a default
```

## 6. Troubleshooting
| Symptom | Fix |
|---|---|
| `JWT_SECRET` / `jwt.secret` error on start | Use the `h2` profile, or set `JWT_SECRET` (>= 32 chars) |
| Portal says "Cannot reach the server" | Backend not running / wrong port |
| Port 8080 busy | `$env:PORT="8081"` |
| Phone cannot reach backend | Use `http://<PC-LAN-IP>:8080` in the app's server setting; allow port 8080 in the firewall |
| AI shows "demo stand-in" badge | `ROBOFLOW_MOCK` is still `true` (default) |
```

### `swachhdrishti-backend/src/main/java/com/swachhdrishti/backend/controller/PublicController.java` — NEW FILE
```java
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
```

### `swachhdrishti-backend/src/main/java/com/swachhdrishti/backend/security/JwtAuthFilter.java` — CHANGE — replace the whole file with:
```java
package com.swachhdrishti.backend.security;

import io.jsonwebtoken.Claims;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Runs on every /api/** request. Requires "Authorization: Bearer &lt;token&gt;"
 * and, when valid, exposes userId / email / role as request attributes
 * (read via {@link RequestUser}). Role checks live in the controllers.
 *
 * Deliberately NOT filtered:
 *  - anything outside /api/** (the Staff Portal's static files, /actuator/health)
 *  - CORS preflight (OPTIONS) requests, which browsers send WITHOUT a token
 *  - the sign-in and sign-up endpoints
 *  - /api/public/** (non-sensitive runtime config for the portal)
 */
@Component
public class JwtAuthFilter extends OncePerRequestFilter {

    private final JwtService jwtService;

    public JwtAuthFilter(JwtService jwtService) {
        this.jwtService = jwtService;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) return true;
        if (!path.startsWith("/api/")) return true;
        return path.equals("/api/auth/login") || path.equals("/api/auth/register")
                || path.startsWith("/api/public/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {

        String authHeader = request.getHeader("Authorization");

        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            reject(response, "Missing or malformed Authorization header. Expected: Bearer <token>");
            return;
        }

        try {
            Claims claims = jwtService.parseToken(authHeader.substring(7));
            Number userId = (Number) claims.get("userId");
            request.setAttribute("userId", userId.longValue());
            request.setAttribute("email", claims.getSubject());
            request.setAttribute("role", claims.get("role", String.class));
        } catch (Exception e) {
            reject(response, "Invalid or expired token. Please log in again.");
            return;
        }

        filterChain.doFilter(request, response);
    }

    private void reject(HttpServletResponse response, String message) throws IOException {
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType("application/json");
        response.getWriter().write("{\"status\":401,\"message\":\"" + message + "\"}");
    }
}
```

### `swachhdrishti-backend/src/main/resources/application-h2.properties` — NEW FILE
```properties
# Zero-setup profile:  mvn spring-boot:run "-Dspring-boot.run.profiles=h2"
# In-memory database (wiped on every restart) + LOCAL-ONLY secrets. Never deploy with this profile.
spring.datasource.url=jdbc:h2:mem:swachh;MODE=MySQL;DB_CLOSE_DELAY=-1
spring.datasource.username=sa
spring.datasource.password=
spring.datasource.driver-class-name=org.h2.Driver
spring.jpa.hibernate.ddl-auto=create-drop

jwt.secret=${JWT_SECRET:local-dev-only-secret-0123456789-abcdefghijklmnop}
staff.access-code=${STAFF_ACCESS_CODE:swachh-staff-2026}
```

### `swachhdrishti-backend/src/main/resources/application.properties` — NEW FILE
```properties
# SwachhDrishti backend configuration.
# This file is committed on purpose: it contains NO secrets, only ${ENV_VAR:default}
# placeholders. Real secrets (DB password, JWT secret, API keys) come from the environment.
spring.application.name=swachhdrishti-backend
server.port=${PORT:8080}

# ---- Database (MySQL 8) ----
spring.datasource.url=${DB_URL:jdbc:mysql://localhost:3306/swachhdrishti?createDatabaseIfNotExist=true&useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC}
spring.datasource.username=${DB_USERNAME:root}
spring.datasource.password=${DB_PASSWORD:}

# ---- JPA ----
spring.jpa.hibernate.ddl-auto=update
spring.jpa.show-sql=false
spring.jpa.open-in-view=false

# ---- Auth ----
# jwt.secret has NO default: the app refuses to start without JWT_SECRET (>= 32 chars).
jwt.secret=${JWT_SECRET}
jwt.expiry-hours=${JWT_EXPIRY_HOURS:24}
# Registration code for WORKER / OFFICER sign-up. Empty = staff registration closed.
staff.access-code=${STAFF_ACCESS_CODE:}

# ---- Roboflow / YOLOv11 ----
roboflow.mock=${ROBOFLOW_MOCK:true}
roboflow.api.key=${ROBOFLOW_API_KEY:}
roboflow.model.url=${ROBOFLOW_MODEL_URL:}
roboflow.timeout-ms=${ROBOFLOW_TIMEOUT_MS:3000}
roboflow.confidence-threshold=${ROBOFLOW_CONFIDENCE:0.495}

# ---- Accountability jobs ----
app.repeat-monitor.window-hours=72
app.repeat-monitor.radius-meters=50
app.repeat-monitor.interval-ms=21600000
app.repeat-monitor.initial-delay-ms=60000
app.repeat-monitor.grace-hours=6
app.repeat-monitor.chronic-threshold=2

app.hotspot.k=5
app.hotspot.min-complaints=5
app.hotspot.interval-ms=604800000
app.hotspot.initial-delay-ms=120000

# ---- Misc ----
app.cors.allowed-origins=${CORS_ORIGINS:*}
# Demo mode only reveals UI helpers (e.g. the GPS simulator in the portal).
# It never weakens any server-side check.
app.demo-mode=${DEMO_MODE:false}
app.seed-sample-data=${SEED_SAMPLE_DATA:false}

# ---- Photos ----
app.upload-dir=${UPLOAD_DIR:uploads}
spring.servlet.multipart.max-file-size=8MB
spring.servlet.multipart.max-request-size=8MB

# ---- Health ----
management.endpoints.web.exposure.include=health
```

## How to test this phase

**1. Run the existing test-suite (this was impossible before):**
```bash
cd swachhdrishti-backend
mvn verify
```
Expected: `BUILD SUCCESS` (the original 23 unit tests + `ApiFlowIntegrationTest`).

**2. Start with no database:**
```powershell
cd swachhdrishti-backend
$env:DEMO_MODE="true"; $env:SEED_SAMPLE_DATA="true"
mvn spring-boot:run "-Dspring-boot.run.profiles=h2"
```
Expected log line: `Started SwachhDrishtiApplication`. Open http://localhost:8080.

**3. Check the new endpoint** (no token needed):
```bash
curl http://localhost:8080/api/public/config
```
Expected: `{"app":"SwachhDrishti","demoMode":true,"aiMode":"mock",...}`

**4. Portal still works:** create a citizen account, sign in, sign out. Browser console (F12) must show **no red errors and no 401** on page load.

---


# Phase 1 — Real detection pipeline: keep the boxes, make real Roboflow work, show what the AI saw

**Goal.** Store the YOLO boxes per complaint, send photos to Roboflow as bytes (so localhost uploads work), make the offline stand-in produce boxes consistent with its coverage, and draw the boxes on the photo.

**Paper link.** §4.1 steps 2–5: detection → coverage → severity; §5.1 operating threshold 0.495.

## Files in this phase

| Action | File |
|---|---|
| CHANGE (replace whole file) | `swachhdrishti-backend/src/main/java/com/swachhdrishti/backend/dto/ComplaintResponse.java` |
| CHANGE (replace whole file) | `swachhdrishti-backend/src/main/java/com/swachhdrishti/backend/entity/Complaint.java` |
| CHANGE (replace whole file) | `swachhdrishti-backend/src/main/java/com/swachhdrishti/backend/service/ComplaintService.java` |
| NEW | `swachhdrishti-backend/src/main/java/com/swachhdrishti/backend/service/DetectionJson.java` |
| CHANGE (replace whole file) | `swachhdrishti-backend/src/main/java/com/swachhdrishti/backend/service/RoboflowService.java` |
| NEW | `swachhdrishti-backend/src/main/resources/static/js/p1-detections.js` |
| NEW | `swachhdrishti-backend/src/test/java/com/swachhdrishti/backend/service/DetectionPipelineTest.java` |
| EDIT (find/replace, 1 edit) | `swachhdrishti-backend/src/main/resources/static/index.html` |

> Order matters in `p1-detections.js`'s script tag: it must come before the Phase 2–4 tags.


## `index.html` edits

Open `swachhdrishti-backend/src/main/resources/static/index.html`. For each edit, find the **FIND** text (it occurs exactly once) and replace it with the **REPLACE** text.

**Edit 1.** Phase 1: load the detections plug-in.

FIND:
```javascript
</script>
</body>
```
REPLACE WITH:
```javascript
</script>
<script src="/js/p1-detections.js"></script>
</body>
```

## Code

### `swachhdrishti-backend/src/main/java/com/swachhdrishti/backend/dto/ComplaintResponse.java` — CHANGE — replace the whole file with:
```java
package com.swachhdrishti.backend.dto;

import com.swachhdrishti.backend.entity.Complaint;
import com.swachhdrishti.backend.service.DetectionJson;
import com.swachhdrishti.backend.service.RoboflowService;
import com.swachhdrishti.backend.service.SeverityService;

import java.time.LocalDateTime;
import java.util.List;

/** What we send back after a complaint is created or looked up. */
public record ComplaintResponse(
        Long complaintId,
        String status,
        String garbageType,
        Integer severity,
        Integer slaDeadlineHours,
        LocalDateTime slaDueAt,
        boolean slaBreached,
        Double boundingBoxAreaPct,
        boolean needsReview,
        Double latitude,
        Double longitude,
        String photoUrl,
        Long citizenId,
        Long assignedWorkerId,
        String assignedWorkerName,
        LocalDateTime createdAt,
        LocalDateTime cleanedAt,
        List<RoboflowService.Detection> detections,
        Integer imageWidth,
        Integer imageHeight) {

    public static ComplaintResponse from(Complaint c) {
        LocalDateTime due = null;
        if (c.getCreatedAt() != null && c.getSlaDeadlineHours() != null) {
            due = c.getCreatedAt().plusHours(SeverityService.effectiveSlaHours(c.getSlaDeadlineHours()));
        }
        boolean open = c.getStatus() == Complaint.Status.PENDING
                || c.getStatus() == Complaint.Status.ASSIGNED
                || c.getStatus() == Complaint.Status.REOPENED;
        boolean breached = open && due != null && LocalDateTime.now().isAfter(due);

        return new ComplaintResponse(
                c.getComplaintId(),
                c.getStatus().name(),
                c.getGarbageType(),
                c.getSeverity(),
                c.getSlaDeadlineHours(),
                due,
                breached,
                c.getBoundingBoxAreaPct(),
                Boolean.TRUE.equals(c.getNeedsReview()),
                c.getLatitude(),
                c.getLongitude(),
                c.getPhotoUrl(),
                c.getCitizen() == null ? null : c.getCitizen().getUserId(),
                c.getAssignedWorker() == null ? null : c.getAssignedWorker().getUserId(),
                c.getAssignedWorker() == null ? null : c.getAssignedWorker().getName(),
                c.getCreatedAt(),
                c.getCleanedAt(),
                DetectionJson.fromJson(c.getDetectionsJson()),
                c.getImageWidth(),
                c.getImageHeight());
    }
}
```

### `swachhdrishti-backend/src/main/java/com/swachhdrishti/backend/entity/Complaint.java` — CHANGE — replace the whole file with:
```java
package com.swachhdrishti.backend.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import lombok.NoArgsConstructor;
import java.time.LocalDateTime;

// Matches the "complaints" table. This is the core record: one garbage report.
@Entity
@Table(name = "complaints", indexes = {
        @Index(name = "idx_complaints_status", columnList = "status"),
        @Index(name = "idx_complaints_location", columnList = "latitude,longitude")
})
@Getter
@Setter
@NoArgsConstructor
public class Complaint {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long complaintId;

    @ManyToOne
    @JoinColumn(name = "citizen_id", nullable = false)
    private User citizen;

    @Column(length = 500, nullable = false)
    private String photoUrl;

    private Double latitude;
    private Double longitude;

    private String garbageType;

    private Double boundingBoxAreaPct;

    private Integer severity;

    private Integer slaDeadlineHours;

    @Enumerated(EnumType.STRING)
    private Status status = Status.PENDING;

    @ManyToOne
    @JoinColumn(name = "assigned_worker_id")
    private User assignedWorker;

    // True when the AI could not give a confident reading (timeout, error or
    // every detection below the confidence threshold). The complaint was given
    // the documented fallback (Mixed / severity 3) and a human should review it.
    private Boolean needsReview = false;

    // True when the stored severity came from the documented fallback (AI unavailable / unsure)
    // rather than from a real model reading. Never cleared: officer-vs-AI agreement statistics
    // (Phase 2) must exclude these rows.
    private Boolean aiFallback = false;

    // YOLO boxes as JSON ([{label,confidence,x1,y1,x2,y2}]) in the pixel space of imageWidth x imageHeight,
    // so the portal can draw them over the photo. Null for fallback / sample data.
    @Column(length = 8000)
    private String detectionsJson;

    private Integer imageWidth;
    private Integer imageHeight;

    private LocalDateTime createdAt = LocalDateTime.now();

    private LocalDateTime cleanedAt;

    public enum Status {
        PENDING, ASSIGNED, CLEANED, REOPENED, CLOSED
    }
}
```

### `swachhdrishti-backend/src/main/java/com/swachhdrishti/backend/service/ComplaintService.java` — CHANGE — replace the whole file with:
```java
package com.swachhdrishti.backend.service;

import com.swachhdrishti.backend.dto.ComplaintSubmitRequest;
import com.swachhdrishti.backend.entity.Complaint;
import com.swachhdrishti.backend.entity.User;
import com.swachhdrishti.backend.exception.ApiException;
import com.swachhdrishti.backend.repository.ComplaintRepository;
import com.swachhdrishti.backend.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.List;

@Service
public class ComplaintService {

    // Reopened tickets first (suspected fake cleanups), then most severe, then oldest.
    private static final Comparator<Complaint> PRIORITY_ORDER = Comparator
            .comparing((Complaint c) -> c.getStatus() == Complaint.Status.REOPENED ? 0 : 1)
            .thenComparing(Comparator.comparing(
                    (Complaint c) -> c.getSeverity() == null ? 0 : c.getSeverity()).reversed())
            .thenComparing(Complaint::getCreatedAt, Comparator.nullsLast(Comparator.naturalOrder()));

    private final ComplaintRepository complaintRepository;
    private final UserRepository userRepository;
    private final RoboflowService roboflowService;
    private final SeverityService severityService;

    public ComplaintService(ComplaintRepository complaintRepository,
                            UserRepository userRepository,
                            RoboflowService roboflowService,
                            SeverityService severityService) {
        this.complaintRepository = complaintRepository;
        this.userRepository = userRepository;
        this.roboflowService = roboflowService;
        this.severityService = severityService;
    }

    /**
     * The submit pipeline: photo -> AI classification -> severity + SLA ->
     * saved to the database (steps 1-5 of the paper's methodology).
     */
    @Transactional
    public Complaint submit(Long citizenId, ComplaintSubmitRequest request) {
        User citizen = userRepository.findById(citizenId)
                .orElseThrow(() -> new ApiException(404, "Citizen not found"));

        RoboflowService.DetectionResult detection = roboflowService.classify(request.getPhotoUrl());

        // Not confident -> documented fallback: severity 3, flagged for human review.
        int severity = detection.confident()
                ? severityService.calculateSeverity(detection.boundingBoxAreaPct())
                : SeverityService.FALLBACK_SEVERITY;

        Complaint complaint = new Complaint();
        complaint.setCitizen(citizen);
        complaint.setPhotoUrl(request.getPhotoUrl());
        complaint.setLatitude(request.getLatitude());
        complaint.setLongitude(request.getLongitude());
        complaint.setGarbageType(detection.garbageType());
        complaint.setBoundingBoxAreaPct(detection.boundingBoxAreaPct());
        complaint.setSeverity(severity);
        complaint.setSlaDeadlineHours(severityService.calculateSlaHours(severity));
        complaint.setNeedsReview(!detection.confident());
        complaint.setAiFallback(!detection.confident());
        complaint.setDetectionsJson(DetectionJson.toJson(detection.detections()));
        complaint.setImageWidth(detection.imageWidth() > 0 ? detection.imageWidth() : null);
        complaint.setImageHeight(detection.imageHeight() > 0 ? detection.imageHeight() : null);
        complaint.setStatus(Complaint.Status.PENDING);

        Complaint saved = complaintRepository.save(complaint);

        citizen.setTotalReports((citizen.getTotalReports() == null ? 0 : citizen.getTotalReports()) + 1);
        userRepository.save(citizen);

        return saved;
    }

    /** Priority queue for staff: optional status filter, reopened + severe first. */
    @Transactional(readOnly = true)
    public List<Complaint> getQueue(Complaint.Status status) {
        List<Complaint> list = status != null
                ? complaintRepository.findByStatus(status)
                : complaintRepository.findAll();
        return list.stream().sorted(PRIORITY_ORDER).toList();
    }

    @Transactional(readOnly = true)
    public List<Complaint> getMine(Long citizenId) {
        return complaintRepository.findByCitizen_UserIdOrderByCreatedAtDesc(citizenId);
    }

    @Transactional(readOnly = true)
    public Complaint getById(Long complaintId) {
        return complaintRepository.findById(complaintId)
                .orElseThrow(() -> new ApiException(404, "Complaint not found"));
    }
}
```

### `swachhdrishti-backend/src/main/java/com/swachhdrishti/backend/service/DetectionJson.java` — NEW FILE
```java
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
```

### `swachhdrishti-backend/src/main/java/com/swachhdrishti/backend/service/RoboflowService.java` — CHANGE — replace the whole file with:
```java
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
```

### `swachhdrishti-backend/src/main/resources/static/js/p1-detections.js` — NEW FILE
```javascript
/* Phase 1 - Annotated photo + complaint detail modal.
   Plugs into the Staff Portal through the `ext` registry defined in index.html.
   Shows what the YOLOv11 detector actually saw, so severity is explainable on screen. */
(function () {
  'use strict';

  /* ---------- styles (injected so index.html stays untouched) ---------- */
  const style = document.createElement('style');
  style.textContent = `
    .sdph { position: relative; display: inline-block; max-width: 100%; border-radius: 10px; overflow: hidden; background: #0003; line-height: 0; }
    .sdph img { display: block; max-width: 100%; max-height: 380px; width: auto; height: auto; }
    .sdph .nophoto { width: 480px; max-width: 100%; aspect-ratio: 4 / 3; display: flex; align-items: center; justify-content: center; color: var(--muted); font-size: .85rem; line-height: 1.3; }
    .sdbox { position: absolute; border: 2px solid; border-radius: 3px; box-shadow: 0 0 0 1px rgba(0,0,0,.35); }
    .sdbox b { position: absolute; left: -2px; top: -2px; transform: translateY(-100%); font-size: 11px; line-height: 1; padding: 2px 5px; color: #fff; border-radius: 4px 4px 4px 0; background: inherit; white-space: nowrap; }
    .sdmodal { position: fixed; inset: 0; z-index: 60; background: rgba(8,16,12,.62); display: flex; align-items: flex-start; justify-content: center; overflow-y: auto; padding: 4vh 12px; }
    .sdmodal .sdm { background: var(--card); color: var(--ink); border: 1px solid var(--line); border-radius: 16px; width: min(860px, 100%); box-shadow: var(--shadow); padding: 20px; }
    .sdmodal .sdm-head { display: flex; gap: 10px; align-items: center; margin-bottom: 12px; }
    .sdmodal .kv { display: grid; grid-template-columns: repeat(auto-fit, minmax(150px, 1fr)); gap: 10px; margin: 14px 0; }
    .sdmodal .kv div { background: var(--bg); border: 1px solid var(--line); border-radius: 10px; padding: 8px 10px; }
    .sdmodal .kv span { display: block; font-size: .72rem; text-transform: uppercase; letter-spacing: .4px; color: var(--muted); }
    .sdmodal .kv b { font-size: .98rem; }
    .sdsec { border-top: 1px solid var(--line); margin-top: 14px; padding-top: 12px; }
  `;
  document.head.appendChild(style);

  /* ---------- helpers ---------- */
  const confColor = (c) => (c >= 0.8 ? '#1e8449' : c >= 0.65 ? '#b9770e' : '#c0562b');

  /** The photo with one rectangle per detected garbage box (positions are % of the image). */
  function photoWithBoxes(c) {
    const W = c.imageWidth || 0, H = c.imageHeight || 0;
    const dets = Array.isArray(c.detections) ? c.detections : [];
    const hasPhoto = /^https?:\/\//.test(c.photoUrl || '');
    const boxes = (W && H) ? dets.map((d, i) => {
      const l = (d.x1 / W) * 100, t = (d.y1 / H) * 100, w = ((d.x2 - d.x1) / W) * 100, h = ((d.y2 - d.y1) / H) * 100;
      return `<div class="sdbox" style="left:${l}%;top:${t}%;width:${w}%;height:${h}%;border-color:${confColor(d.confidence)};background:${confColor(d.confidence)}22">
                <b style="background:${confColor(d.confidence)}">${i + 1} · ${esc(d.label)} ${Math.round(d.confidence * 100)}%</b></div>`;
    }).join('') : '';
    const img = hasPhoto
      ? `<img src="${esc(c.photoUrl)}" alt="Complaint photo" data-sdph>`
      : '<div class="nophoto">No photo available<br>(sample data)</div>';
    return `<div class="sdph">${img}${boxes}</div>`;
  }

  /** If the photo URL is unreachable (sample data, offline), swap in a neutral placeholder. */
  function wirePhotos(root) {
    root.querySelectorAll('img[data-sdph]').forEach((img) => {
      img.addEventListener('error', () => {
        const ph = document.createElement('div');
        ph.className = 'nophoto'; ph.innerHTML = 'Photo not reachable<br>(boxes still shown)';
        img.replaceWith(ph);
      }, { once: true });
    });
  }

  /* ---------- the detail modal ---------- */
  ext.detailSections = ext.detailSections || [];   // fn(c) -> html | Promise<html>   (Phase 2 adds officer review here)
  ext.detailHooks = ext.detailHooks || [];         // fn(c, rootEl)                    (wire buttons after render)

  function closeModal() { const m = document.getElementById('sdModal'); if (m) m.remove(); }

  async function openDetail(id) {
    let c;
    try { c = await api('/api/complaints/' + id); } catch (e) { toast(e.message, true); return; }
    closeModal();

    const sections = (await Promise.all(ext.detailSections.map(async (f) => { try { return await f(c); } catch (_) { return ''; } }))).join('');
    const dets = Array.isArray(c.detections) ? c.detections : [];
    const W = c.imageWidth || 1, H = c.imageHeight || 1;
    const detTable = dets.length
      ? table(['#', 'Class', 'Confidence', 'Box area'], dets.map((d, i) =>
          `<tr><td>${i + 1}</td><td>${esc(d.label)}</td><td>${Math.round(d.confidence * 100)}%</td><td>${(((d.x2 - d.x1) * (d.y2 - d.y1)) / (W * H) * 100).toFixed(1)}%</td></tr>`), '')
      : `<div class="muted small">${c.needsReview || c.garbageType === 'Mixed' ? 'The AI was unavailable or not confident - default severity 3 was applied and the report is flagged for human review.' : 'No detection boxes stored for this report.'}</div>`;

    const el = document.createElement('div');
    el.id = 'sdModal'; el.className = 'sdmodal';
    el.innerHTML = `
      <div class="sdm" role="dialog" aria-modal="true" aria-label="Complaint ${esc(c.complaintId)}">
        <div class="sdm-head">
          <h2 style="margin:0">Complaint #${esc(c.complaintId)}</h2> ${badge(c.status)} ${sev(c.severity)}
          ${c.needsReview ? badge('needs review', 'review') : ''}
          <div class="grow"></div><button class="ghost sm" data-sd-close>Close ✕</button>
        </div>
        ${photoWithBoxes(c)}
        <div class="kv">
          <div><span>Garbage type</span><b>${esc(c.garbageType)}</b></div>
          <div><span>Coverage of frame</span><b>${esc(Math.round(c.boundingBoxAreaPct))}%</b></div>
          <div><span>SLA</span><b>${sla(c)}</b></div>
          <div><span>Filed</span><b>${fmtTime(c.createdAt)}</b></div>
          <div><span>Location</span><b>${coords(c.latitude, c.longitude)}</b></div>
          <div><span>Assigned worker</span><b>${esc(c.assignedWorkerName || '—')}</b></div>
          <div><span>Cleaned at</span><b>${fmtTime(c.cleanedAt)}</b></div>
        </div>
        <div class="sdsec"><h3>What the detector saw</h3>${detTable}</div>
        ${sections}
      </div>`;
    el.addEventListener('click', (ev) => { if (ev.target === el || ev.target.closest('[data-sd-close]')) closeModal(); });
    document.body.appendChild(el);
    wirePhotos(el);
    ext.detailHooks.forEach((h) => { try { h(c, el); } catch (_) { /* a broken plug-in must not break the modal */ } });
  }

  document.addEventListener('keydown', (ev) => { if (ev.key === 'Escape') closeModal(); });
  ext.openDetail = openDetail;
  ext.closeDetail = closeModal;
  ext.photoWithBoxes = photoWithBoxes;

  /* ---------- citizen: show the annotated photo right after submitting ---------- */
  ext.onReported.push((c) => {
    const box = $('reportResult');
    if (!box) return;
    box.insertAdjacentHTML('beforeend', `<div style="margin-top:12px">${photoWithBoxes(c)}</div>`);
    wirePhotos(box);
  });

  /* ---------- header chips: be honest about which AI is running ---------- */
  ext.onConfig.push((cfg) => {
    const bar = document.querySelector('header .bar'), anchor = $('userChip');
    if (!bar || !anchor || !cfg.aiMode) return;
    const mk = (txt, title) => { const s = document.createElement('span'); s.className = 'chip'; s.textContent = txt; s.title = title; bar.insertBefore(s, anchor); };
    mk(cfg.aiMode === 'live' ? 'AI: YOLOv11 (live)' : 'AI: demo stand-in',
       cfg.aiMode === 'live' ? 'Photos are analysed by the hosted YOLOv11 model.' : 'ROBOFLOW_MOCK=true: synthetic detections, not the trained model.');
    if (cfg.demoMode) mk('DEMO MODE', 'GPS simulator enabled. Server-side checks are unchanged.');
  });
})();
```

### `swachhdrishti-backend/src/test/java/com/swachhdrishti/backend/service/DetectionPipelineTest.java` — NEW FILE
```java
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
```

## How to test this phase

**1. Unit tests**
```bash
cd swachhdrishti-backend
mvn -q test -Dtest=DetectionPipelineTest,RoboflowResponseParsingTest
```
Expected: all green. (`DetectionPipelineTest` proves: boxes converted from Roboflow centre-format to corners, capped at 30 boxes while coverage still uses all of them, JSON round-trip, and that across 400 mock photos every severity 1–5 occurs and coverage equals the union of the drawn boxes.)

**2. UI**
1. Restart the backend (new columns are created automatically).
2. Citizen account → *Report* → upload any photo or paste a URL → *Submit*.
3. **Expected:** a green result line **and the photo with coloured boxes** (label + confidence), header chip **AI: demo stand-in**.
4. Officer account → *Priority queue* → **Review** → modal with the annotated photo and a *What the detector saw* table.

**3. Real YOLOv11 (when you have the Roboflow key)**
```powershell
$env:ROBOFLOW_MOCK="false"; $env:ROBOFLOW_API_KEY="..."; $env:ROBOFLOW_MODEL_URL="https://detect.roboflow.com/<project>/<version>"
$env:ROBOFLOW_TIMEOUT_MS="8000"
```
Upload a real garbage photo from the portal. **Expected:** header chip *AI: YOLOv11 (live)*, class names like `2A`/`garbage`, boxes on the real objects, no `Roboflow call failed` in the server log. If you see that warning, the log line gives the reason (wrong URL, key, or timeout: raise `ROBOFLOW_TIMEOUT_MS`; the paper's 3 s is a default, cold starts can take longer).

> Note: the TACO class codes (`1A`, `2B`…) are shown as returned by your model. If you want readable names, map them in your report; the paper does not define the codes.

---


# Phase 2 — Human-in-the-loop: officer confirms/adjusts severity and dispatches a worker

**Goal.** Implement the paper's §4.1 review step and record every decision next to the AI's value, so the AI-vs-officer agreement (and therefore the Table 2 thresholds) can be measured.

**Paper link.** §4.1 last paragraph; closes the *evidence* gap behind §5.4(ii).

## Files in this phase

| Action | File |
|---|---|
| NEW | `swachhdrishti-backend/src/main/java/com/swachhdrishti/backend/controller/OfficerReviewController.java` |
| CHANGE (replace whole file) | `swachhdrishti-backend/src/main/java/com/swachhdrishti/backend/dto/ComplaintResponse.java` |
| NEW | `swachhdrishti-backend/src/main/java/com/swachhdrishti/backend/dto/OfficerAssignRequest.java` |
| NEW | `swachhdrishti-backend/src/main/java/com/swachhdrishti/backend/dto/ReviewRequest.java` |
| NEW | `swachhdrishti-backend/src/main/java/com/swachhdrishti/backend/dto/WorkerLoadResponse.java` |
| CHANGE (replace whole file) | `swachhdrishti-backend/src/main/java/com/swachhdrishti/backend/entity/Complaint.java` |
| CHANGE (replace whole file) | `swachhdrishti-backend/src/main/java/com/swachhdrishti/backend/repository/ComplaintRepository.java` |
| CHANGE (replace whole file) | `swachhdrishti-backend/src/main/java/com/swachhdrishti/backend/repository/UserRepository.java` |
| CHANGE (replace whole file) | `swachhdrishti-backend/src/main/java/com/swachhdrishti/backend/service/ComplaintService.java` |
| NEW | `swachhdrishti-backend/src/main/java/com/swachhdrishti/backend/service/ReviewMetrics.java` |
| NEW | `swachhdrishti-backend/src/main/java/com/swachhdrishti/backend/service/ReviewService.java` |
| NEW | `swachhdrishti-backend/src/main/resources/static/js/p2-review.js` |
| NEW | `swachhdrishti-backend/src/test/java/com/swachhdrishti/backend/service/ReviewMetricsTest.java` |
| EDIT (find/replace, 1 edit) | `swachhdrishti-backend/src/main/resources/static/index.html` |

> Fallback rows (`aiFallback=true`) are excluded from agreement statistics because they are not model output. Lowering/raising severity recomputes the SLA from the complaint's original creation time.


## `index.html` edits

Open `swachhdrishti-backend/src/main/resources/static/index.html`. For each edit, find the **FIND** text (it occurs exactly once) and replace it with the **REPLACE** text.

**Edit 1.** Phase 2: load the review plug-in (must come after p1).

FIND:
```javascript
<script src="/js/p1-detections.js"></script>

```
REPLACE WITH:
```javascript
<script src="/js/p1-detections.js"></script>
<script src="/js/p2-review.js"></script>

```

## Code

### `swachhdrishti-backend/src/main/java/com/swachhdrishti/backend/controller/OfficerReviewController.java` — NEW FILE
```java
package com.swachhdrishti.backend.controller;

import com.swachhdrishti.backend.dto.ComplaintResponse;
import com.swachhdrishti.backend.dto.OfficerAssignRequest;
import com.swachhdrishti.backend.dto.ReviewRequest;
import com.swachhdrishti.backend.dto.WorkerLoadResponse;
import com.swachhdrishti.backend.security.RequestUser;
import com.swachhdrishti.backend.service.ReviewService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/** Human-in-the-loop endpoints (paper 4.1). OFFICER only. */
@RestController
@RequestMapping("/api/officer")
public class OfficerReviewController {

    private final ReviewService reviewService;

    public OfficerReviewController(ReviewService reviewService) {
        this.reviewService = reviewService;
    }

    // Confirm (omit "severity") or adjust the AI's severity.  Body: {"severity": 4, "note": "..."}
    @PostMapping("/complaints/{id}/review")
    public ComplaintResponse review(@PathVariable Long id,
                                    @Valid @RequestBody(required = false) ReviewRequest body,
                                    HttpServletRequest request) {
        RequestUser officer = RequestUser.from(request).requireRole("OFFICER");
        Integer severity = body == null ? null : body.getSeverity();
        String note = body == null ? null : body.getNote();
        return ComplaintResponse.from(reviewService.review(officer.userId(), id, severity, note));
    }

    // Dispatch a job to a worker.  Body: {"workerId": 7}
    @PostMapping("/complaints/{id}/assign")
    public ComplaintResponse assign(@PathVariable Long id,
                                    @Valid @RequestBody OfficerAssignRequest body,
                                    HttpServletRequest request) {
        RequestUser.from(request).requireRole("OFFICER");
        return ComplaintResponse.from(reviewService.assign(id, body.getWorkerId()));
    }

    @GetMapping("/workers")
    public List<WorkerLoadResponse> workers(HttpServletRequest request) {
        RequestUser.from(request).requireRole("OFFICER");
        return reviewService.workers();
    }

    // AI-vs-officer agreement: evidence for (or against) the severity thresholds in Table 2.
    @GetMapping("/review-stats")
    public Map<String, Object> reviewStats(HttpServletRequest request) {
        RequestUser.from(request).requireRole("OFFICER");
        return reviewService.stats();
    }
}
```

### `swachhdrishti-backend/src/main/java/com/swachhdrishti/backend/dto/ComplaintResponse.java` — CHANGE — replace the whole file with:
```java
package com.swachhdrishti.backend.dto;

import com.swachhdrishti.backend.entity.Complaint;
import com.swachhdrishti.backend.service.DetectionJson;
import com.swachhdrishti.backend.service.RoboflowService;
import com.swachhdrishti.backend.service.SeverityService;

import java.time.LocalDateTime;
import java.util.List;

/** What we send back after a complaint is created or looked up. */
public record ComplaintResponse(
        Long complaintId,
        String status,
        String garbageType,
        Integer severity,
        Integer slaDeadlineHours,
        LocalDateTime slaDueAt,
        boolean slaBreached,
        Double boundingBoxAreaPct,
        boolean needsReview,
        Double latitude,
        Double longitude,
        String photoUrl,
        Long citizenId,
        Long assignedWorkerId,
        String assignedWorkerName,
        LocalDateTime createdAt,
        LocalDateTime cleanedAt,
        List<RoboflowService.Detection> detections,
        Integer imageWidth,
        Integer imageHeight,
        Integer aiSeverity,
        boolean reviewed,
        String reviewedByName,
        LocalDateTime reviewedAt,
        String reviewNote) {

    public static ComplaintResponse from(Complaint c) {
        LocalDateTime due = null;
        if (c.getCreatedAt() != null && c.getSlaDeadlineHours() != null) {
            due = c.getCreatedAt().plusHours(SeverityService.effectiveSlaHours(c.getSlaDeadlineHours()));
        }
        boolean open = c.getStatus() == Complaint.Status.PENDING
                || c.getStatus() == Complaint.Status.ASSIGNED
                || c.getStatus() == Complaint.Status.REOPENED;
        boolean breached = open && due != null && LocalDateTime.now().isAfter(due);

        return new ComplaintResponse(
                c.getComplaintId(),
                c.getStatus().name(),
                c.getGarbageType(),
                c.getSeverity(),
                c.getSlaDeadlineHours(),
                due,
                breached,
                c.getBoundingBoxAreaPct(),
                Boolean.TRUE.equals(c.getNeedsReview()),
                c.getLatitude(),
                c.getLongitude(),
                c.getPhotoUrl(),
                c.getCitizen() == null ? null : c.getCitizen().getUserId(),
                c.getAssignedWorker() == null ? null : c.getAssignedWorker().getUserId(),
                c.getAssignedWorker() == null ? null : c.getAssignedWorker().getName(),
                c.getCreatedAt(),
                c.getCleanedAt(),
                DetectionJson.fromJson(c.getDetectionsJson()),
                c.getImageWidth(),
                c.getImageHeight(),
                c.getAiSeverity(),
                c.getSeverityReviewedAt() != null,
                c.getSeverityReviewedBy() == null ? null : c.getSeverityReviewedBy().getName(),
                c.getSeverityReviewedAt(),
                c.getReviewNote());
    }
}
```

### `swachhdrishti-backend/src/main/java/com/swachhdrishti/backend/dto/OfficerAssignRequest.java` — NEW FILE
```java
package com.swachhdrishti.backend.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

/** Officer assigns a complaint to a specific sanitation worker. */
@Getter
@Setter
public class OfficerAssignRequest {

    @NotNull
    private Long workerId;
}
```

### `swachhdrishti-backend/src/main/java/com/swachhdrishti/backend/dto/ReviewRequest.java` — NEW FILE
```java
package com.swachhdrishti.backend.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

/** Officer's decision on a complaint's severity. {@code severity == null} means "confirm the current value". */
@Getter
@Setter
public class ReviewRequest {

    @Min(1)
    @Max(5)
    private Integer severity;

    @Size(max = 500)
    private String note;
}
```

### `swachhdrishti-backend/src/main/java/com/swachhdrishti/backend/dto/WorkerLoadResponse.java` — NEW FILE
```java
package com.swachhdrishti.backend.dto;

/** A sanitation worker and how many jobs they are currently holding. */
public record WorkerLoadResponse(Long userId, String name, String email, long assignedOpen) {
}
```

### `swachhdrishti-backend/src/main/java/com/swachhdrishti/backend/entity/Complaint.java` — CHANGE — replace the whole file with:
```java
package com.swachhdrishti.backend.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import lombok.NoArgsConstructor;
import java.time.LocalDateTime;

// Matches the "complaints" table. This is the core record: one garbage report.
@Entity
@Table(name = "complaints", indexes = {
        @Index(name = "idx_complaints_status", columnList = "status"),
        @Index(name = "idx_complaints_location", columnList = "latitude,longitude")
})
@Getter
@Setter
@NoArgsConstructor
public class Complaint {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long complaintId;

    @ManyToOne
    @JoinColumn(name = "citizen_id", nullable = false)
    private User citizen;

    @Column(length = 500, nullable = false)
    private String photoUrl;

    private Double latitude;
    private Double longitude;

    private String garbageType;

    private Double boundingBoxAreaPct;

    private Integer severity;

    private Integer slaDeadlineHours;

    @Enumerated(EnumType.STRING)
    private Status status = Status.PENDING;

    @ManyToOne
    @JoinColumn(name = "assigned_worker_id")
    private User assignedWorker;

    // True when the AI could not give a confident reading (timeout, error or
    // every detection below the confidence threshold). The complaint was given
    // the documented fallback (Mixed / severity 3) and a human should review it.
    private Boolean needsReview = false;

    // True when the stored severity came from the documented fallback (AI unavailable / unsure)
    // rather than from a real model reading. Never cleared: officer-vs-AI agreement statistics
    // (Phase 2) must exclude these rows.
    private Boolean aiFallback = false;

    // YOLO boxes as JSON ([{label,confidence,x1,y1,x2,y2}]) in the pixel space of imageWidth x imageHeight,
    // so the portal can draw them over the photo. Null for fallback / sample data.
    @Column(length = 8000)
    private String detectionsJson;

    private Integer imageWidth;
    private Integer imageHeight;

    // ---- Human-in-the-loop review (paper section 4.1) ----
    // What the model/fallback originally said. `severity` is the CURRENT value (officer may change it).
    private Integer aiSeverity;

    @ManyToOne
    @JoinColumn(name = "severity_reviewed_by_id")
    private User severityReviewedBy;

    private LocalDateTime severityReviewedAt;

    @Column(length = 500)
    private String reviewNote;

    private LocalDateTime createdAt = LocalDateTime.now();

    private LocalDateTime cleanedAt;

    public enum Status {
        PENDING, ASSIGNED, CLEANED, REOPENED, CLOSED
    }
}
```

### `swachhdrishti-backend/src/main/java/com/swachhdrishti/backend/repository/ComplaintRepository.java` — CHANGE — replace the whole file with:
```java
package com.swachhdrishti.backend.repository;

import com.swachhdrishti.backend.entity.Complaint;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.List;

public interface ComplaintRepository extends JpaRepository<Complaint, Long> {

    List<Complaint> findByStatus(Complaint.Status status);

    long countByStatus(Complaint.Status status);

    // Officer review (Phase 2)
    List<Complaint> findBySeverityReviewedAtIsNotNull();

    long countByNeedsReviewTrue();

    long countByAssignedWorker_UserIdAndStatus(Long workerId, Complaint.Status status);

    List<Complaint> findByCitizen_UserIdOrderByCreatedAtDesc(Long citizenId);

    // Rough pre-filter using a lat/lng bounding box (fast, uses no trig).
    // The exact distance is then verified precisely in Java using the
    // Haversine formula in HaversineService.
    List<Complaint> findByLatitudeBetweenAndLongitudeBetweenAndCreatedAtAfter(
            Double minLat, Double maxLat, Double minLng, Double maxLng, LocalDateTime after);
}
```

### `swachhdrishti-backend/src/main/java/com/swachhdrishti/backend/repository/UserRepository.java` — CHANGE — replace the whole file with:
```java
package com.swachhdrishti.backend.repository;

import com.swachhdrishti.backend.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {
    Optional<User> findByEmail(String email);

    java.util.List<User> findByRole(User.Role role);
}
```

### `swachhdrishti-backend/src/main/java/com/swachhdrishti/backend/service/ComplaintService.java` — CHANGE — replace the whole file with:
```java
package com.swachhdrishti.backend.service;

import com.swachhdrishti.backend.dto.ComplaintSubmitRequest;
import com.swachhdrishti.backend.entity.Complaint;
import com.swachhdrishti.backend.entity.User;
import com.swachhdrishti.backend.exception.ApiException;
import com.swachhdrishti.backend.repository.ComplaintRepository;
import com.swachhdrishti.backend.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.List;

@Service
public class ComplaintService {

    // Reopened tickets first (suspected fake cleanups), then most severe, then oldest.
    private static final Comparator<Complaint> PRIORITY_ORDER = Comparator
            .comparing((Complaint c) -> c.getStatus() == Complaint.Status.REOPENED ? 0 : 1)
            .thenComparing(Comparator.comparing(
                    (Complaint c) -> c.getSeverity() == null ? 0 : c.getSeverity()).reversed())
            .thenComparing(Complaint::getCreatedAt, Comparator.nullsLast(Comparator.naturalOrder()));

    private final ComplaintRepository complaintRepository;
    private final UserRepository userRepository;
    private final RoboflowService roboflowService;
    private final SeverityService severityService;

    public ComplaintService(ComplaintRepository complaintRepository,
                            UserRepository userRepository,
                            RoboflowService roboflowService,
                            SeverityService severityService) {
        this.complaintRepository = complaintRepository;
        this.userRepository = userRepository;
        this.roboflowService = roboflowService;
        this.severityService = severityService;
    }

    /**
     * The submit pipeline: photo -> AI classification -> severity + SLA ->
     * saved to the database (steps 1-5 of the paper's methodology).
     */
    @Transactional
    public Complaint submit(Long citizenId, ComplaintSubmitRequest request) {
        User citizen = userRepository.findById(citizenId)
                .orElseThrow(() -> new ApiException(404, "Citizen not found"));

        RoboflowService.DetectionResult detection = roboflowService.classify(request.getPhotoUrl());

        // Not confident -> documented fallback: severity 3, flagged for human review.
        int severity = detection.confident()
                ? severityService.calculateSeverity(detection.boundingBoxAreaPct())
                : SeverityService.FALLBACK_SEVERITY;

        Complaint complaint = new Complaint();
        complaint.setCitizen(citizen);
        complaint.setPhotoUrl(request.getPhotoUrl());
        complaint.setLatitude(request.getLatitude());
        complaint.setLongitude(request.getLongitude());
        complaint.setGarbageType(detection.garbageType());
        complaint.setBoundingBoxAreaPct(detection.boundingBoxAreaPct());
        complaint.setSeverity(severity);
        complaint.setAiSeverity(severity);
        complaint.setSlaDeadlineHours(severityService.calculateSlaHours(severity));
        complaint.setNeedsReview(!detection.confident());
        complaint.setAiFallback(!detection.confident());
        complaint.setDetectionsJson(DetectionJson.toJson(detection.detections()));
        complaint.setImageWidth(detection.imageWidth() > 0 ? detection.imageWidth() : null);
        complaint.setImageHeight(detection.imageHeight() > 0 ? detection.imageHeight() : null);
        complaint.setStatus(Complaint.Status.PENDING);

        Complaint saved = complaintRepository.save(complaint);

        citizen.setTotalReports((citizen.getTotalReports() == null ? 0 : citizen.getTotalReports()) + 1);
        userRepository.save(citizen);

        return saved;
    }

    /** Priority queue for staff: optional status filter, reopened + severe first. */
    @Transactional(readOnly = true)
    public List<Complaint> getQueue(Complaint.Status status) {
        List<Complaint> list = status != null
                ? complaintRepository.findByStatus(status)
                : complaintRepository.findAll();
        return list.stream().sorted(PRIORITY_ORDER).toList();
    }

    @Transactional(readOnly = true)
    public List<Complaint> getMine(Long citizenId) {
        return complaintRepository.findByCitizen_UserIdOrderByCreatedAtDesc(citizenId);
    }

    @Transactional(readOnly = true)
    public Complaint getById(Long complaintId) {
        return complaintRepository.findById(complaintId)
                .orElseThrow(() -> new ApiException(404, "Complaint not found"));
    }
}
```

### `swachhdrishti-backend/src/main/java/com/swachhdrishti/backend/service/ReviewMetrics.java` — NEW FILE
```java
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
```

### `swachhdrishti-backend/src/main/java/com/swachhdrishti/backend/service/ReviewService.java` — NEW FILE
```java
package com.swachhdrishti.backend.service;

import com.swachhdrishti.backend.dto.WorkerLoadResponse;
import com.swachhdrishti.backend.entity.Complaint;
import com.swachhdrishti.backend.entity.User;
import com.swachhdrishti.backend.exception.ApiException;
import com.swachhdrishti.backend.repository.ComplaintRepository;
import com.swachhdrishti.backend.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Paper section 4.1: "The municipal officer reviews the detected garbage and its estimated
 * severity, and may confirm or adjust the severity level before assigning the complaint to a
 * sanitation worker."
 *
 * Every decision keeps the original AI value (aiSeverity), who decided and when, so the
 * model-vs-officer agreement can be measured later (see {@link ReviewMetrics}).
 */
@Service
public class ReviewService {

    private final ComplaintRepository complaintRepository;
    private final UserRepository userRepository;
    private final SeverityService severityService;

    public ReviewService(ComplaintRepository complaintRepository,
                         UserRepository userRepository,
                         SeverityService severityService) {
        this.complaintRepository = complaintRepository;
        this.userRepository = userRepository;
        this.severityService = severityService;
    }

    /** Confirm (newSeverity == null) or adjust the severity. SLA is recomputed from the final level. */
    @Transactional
    public Complaint review(Long officerId, Long complaintId, Integer newSeverity, String note) {
        User officer = userRepository.findById(officerId)
                .orElseThrow(() -> new ApiException(404, "Officer not found"));
        Complaint c = complaintRepository.findById(complaintId)
                .orElseThrow(() -> new ApiException(404, "Complaint not found"));

        if (c.getStatus() == Complaint.Status.CLEANED || c.getStatus() == Complaint.Status.CLOSED) {
            throw new ApiException(409, "This complaint is already " + c.getStatus() + " and can no longer be re-rated.");
        }
        if (newSeverity != null && (newSeverity < 1 || newSeverity > 5)) {
            throw new ApiException(400, "Severity must be between 1 and 5.");
        }

        int current = c.getSeverity() == null ? SeverityService.FALLBACK_SEVERITY : c.getSeverity();
        if (c.getAiSeverity() == null) c.setAiSeverity(current);   // legacy rows: freeze the original value

        int finalSeverity = newSeverity == null ? current : newSeverity;
        c.setSeverity(finalSeverity);
        c.setSlaDeadlineHours(severityService.calculateSlaHours(finalSeverity));
        c.setNeedsReview(false);
        c.setSeverityReviewedBy(officer);
        c.setSeverityReviewedAt(LocalDateTime.now());
        c.setReviewNote(note == null || note.isBlank() ? null : note.trim());
        return complaintRepository.save(c);
    }

    /** Officer dispatches a job to a named worker (also allowed to re-assign an already-assigned job). */
    @Transactional
    public Complaint assign(Long complaintId, Long workerId) {
        User worker = userRepository.findById(workerId)
                .orElseThrow(() -> new ApiException(404, "Worker not found"));
        if (worker.getRole() != User.Role.WORKER) {
            throw new ApiException(400, "User #" + workerId + " is not a sanitation worker.");
        }
        Complaint c = complaintRepository.findById(complaintId)
                .orElseThrow(() -> new ApiException(404, "Complaint not found"));

        switch (c.getStatus()) {
            case CLEANED, CLOSED -> throw new ApiException(409, "This complaint is already " + c.getStatus() + ".");
            default -> { /* PENDING, ASSIGNED, REOPENED: can be (re)assigned */ }
        }
        c.setAssignedWorker(worker);
        c.setStatus(Complaint.Status.ASSIGNED);
        return complaintRepository.save(c);
    }

    @Transactional(readOnly = true)
    public List<WorkerLoadResponse> workers() {
        List<WorkerLoadResponse> out = new ArrayList<>();
        for (User u : userRepository.findByRole(User.Role.WORKER)) {
            out.add(new WorkerLoadResponse(u.getUserId(), u.getName(), u.getEmail(),
                    complaintRepository.countByAssignedWorker_UserIdAndStatus(u.getUserId(), Complaint.Status.ASSIGNED)));
        }
        return out;
    }

    /** Agreement statistics. Rows where the AI was only a fallback are excluded: they are not model output. */
    @Transactional(readOnly = true)
    public Map<String, Object> stats() {
        List<int[]> pairs = new ArrayList<>();
        long fallbackReviewed = 0;
        for (Complaint c : complaintRepository.findBySeverityReviewedAtIsNotNull()) {
            if (Boolean.TRUE.equals(c.getAiFallback())) { fallbackReviewed++; continue; }
            if (c.getAiSeverity() == null || c.getSeverity() == null) continue;
            pairs.add(new int[]{c.getAiSeverity(), c.getSeverity()});
        }
        ReviewMetrics.Stats s = ReviewMetrics.compute(pairs);
        return Map.of(
                "reviewed", s.reviewed(),
                "confirmed", s.confirmed(),
                "adjusted", s.adjusted(),
                "agreementRate", s.agreementRate(),
                "withinOneRate", s.withinOneRate(),
                "meanAbsError", s.meanAbsError(),
                "bias", s.bias(),
                "matrix", s.matrix(),
                "fallbackReviewed", fallbackReviewed,
                "awaitingReview", complaintRepository.countByNeedsReviewTrue());
    }
}
```

### `swachhdrishti-backend/src/main/resources/static/js/p2-review.js` — NEW FILE
```javascript
/* Phase 2 - Human-in-the-loop review (paper section 4.1) + AI-vs-officer agreement tab.
   Needs p1-detections.js (uses ext.detailSections / ext.detailHooks). */
(function () {
  'use strict';

  const OPEN = ['PENDING', 'ASSIGNED', 'REOPENED'];

  /* ---------- detail modal: audit line for everyone, controls for officers ---------- */
  ext.detailSections.push(async (c) => {
    const isOfficer = state.user && state.user.role === 'OFFICER';
    const ai = c.aiSeverity;
    const audit = c.reviewed
      ? `<p class="small">Severity ${ai === c.severity
          ? `<b>confirmed</b> at ${sev(c.severity)}`
          : `<b>adjusted</b> by the officer: AI said ${sev(ai)} → now ${sev(c.severity)}`}
         · ${esc(c.reviewedByName || 'officer')} · ${fmtTime(c.reviewedAt)}${c.reviewNote ? `<br><span class="muted">“${esc(c.reviewNote)}”</span>` : ''}</p>`
      : `<p class="muted small">Not yet reviewed by an officer.${ai ? ` AI estimate: severity ${esc(ai)}.` : ''}</p>`;

    if (!isOfficer) return `<div class="sdsec"><h3>Officer review</h3>${audit}</div>`;

    const canAct = OPEN.includes(c.status);
    let workers = [];
    if (canAct) { try { workers = await api('/api/officer/workers'); } catch (_) { /* optional */ } }

    const sevOpts = [1, 2, 3, 4, 5].map((n) => `<option value="${n}" ${n === c.severity ? 'selected' : ''}>Severity ${n}</option>`).join('');
    const wOpts = ['<option value="">— choose worker —</option>']
      .concat(workers.map((w) => `<option value="${esc(w.userId)}" ${w.userId === c.assignedWorkerId ? 'selected' : ''}>${esc(w.name)} (${esc(w.assignedOpen)} open)</option>`)).join('');

    return `<div class="sdsec" id="p2Review">
      <h3>Officer review</h3>${audit}
      ${canAct ? `
      <div class="grid2">
        <div>
          <label for="p2Sev">Severity</label><select id="p2Sev">${sevOpts}</select>
          <label for="p2Note">Note (optional)</label><input id="p2Note" maxlength="500" placeholder="e.g. photo taken from far away; pile is larger">
          <p style="margin:10px 0 0"><button id="p2Save" class="sm">Confirm severity</button></p>
        </div>
        <div>
          <label for="p2Worker">Dispatch to worker</label><select id="p2Worker">${wOpts}</select>
          <p style="margin:10px 0 0"><button id="p2Assign" class="sm ghost">Assign</button></p>
          ${workers.length ? '' : '<p class="muted small">No worker accounts yet.</p>'}
        </div>
      </div>` : '<p class="muted small">Cleaned / closed complaints can no longer be re-rated.</p>'}
    </div>`;
  });

  ext.detailHooks.push((c, root) => {
    const sel = root.querySelector('#p2Sev'), save = root.querySelector('#p2Save'), asg = root.querySelector('#p2Assign');
    if (!sel || !save) return;

    const syncLabel = () => { save.textContent = Number(sel.value) === c.severity ? 'Confirm severity' : 'Apply adjustment'; };
    sel.addEventListener('change', syncLabel); syncLabel();

    save.addEventListener('click', async () => {
      save.disabled = true;
      try {
        const chosen = Number(sel.value);
        await post(`/api/officer/complaints/${c.complaintId}/review`,
          { severity: chosen === c.severity ? null : chosen, note: root.querySelector('#p2Note').value.trim() || null });
        toast(chosen === c.severity ? 'Severity confirmed.' : `Severity set to ${chosen}.`);
        await ext.openDetail(c.complaintId); refresh();
      } catch (e) { toast(e.message, true); save.disabled = false; }
    });

    if (asg) asg.addEventListener('click', async () => {
      const wid = Number(root.querySelector('#p2Worker').value);
      if (!wid) return toast('Choose a worker first.', true);
      asg.disabled = true;
      try {
        await post(`/api/officer/complaints/${c.complaintId}/assign`, { workerId: wid });
        toast('Job assigned.'); await ext.openDetail(c.complaintId); refresh();
      } catch (e) { toast(e.message, true); asg.disabled = false; }
    });
  });

  /* ---------- officer tab: how often does the officer agree with the AI? ---------- */
  ext.officerTabs.push({
    id: 'agreement',
    label: 'Severity validation',
    async render(body) {
      const s = await api('/api/officer/review-stats');
      if (!s.reviewed) {
        body.innerHTML = `<div class="empty">No officer reviews yet.<br>Open a complaint (<b>Review</b> button), then <b>Confirm</b> or <b>Adjust</b> its severity.
          Each decision is compared with the AI's value here.
          ${s.awaitingReview ? `<br><span class="small">${esc(s.awaitingReview)} complaint(s) are flagged “needs review”.</span>` : ''}</div>`;
        return;
      }
      const pct = (v) => (v * 100).toFixed(0) + '%';
      const max = Math.max(1, ...s.matrix.flat());
      const rows = s.matrix.map((row, i) =>
        `<tr><th>AI ${i + 1}</th>${row.map((n, j) =>
          `<td style="text-align:center;${n ? `background:rgba(15,122,74,${(0.12 + 0.78 * n / max).toFixed(2)});color:#fff;font-weight:700` : 'color:var(--muted)'}${i === j ? ';outline:2px solid var(--brand);outline-offset:-2px' : ''}">${n || '·'}</td>`).join('')}</tr>`).join('');
      const bias = s.bias > 0.05 ? 'AI tends to <b>under-estimate</b> severity (officers rate higher).'
        : s.bias < -0.05 ? 'AI tends to <b>over-estimate</b> severity (officers rate lower).' : 'No systematic bias.';

      body.innerHTML = `
        <div class="stats" style="margin-bottom:12px">
          <div class="stat"><b>${esc(s.reviewed)}</b><span>Reviewed (model output)</span></div>
          <div class="stat"><b>${pct(s.agreementRate)}</b><span>Exact agreement</span></div>
          <div class="stat"><b>${pct(s.withinOneRate)}</b><span>Within ±1 level</span></div>
          <div class="stat"><b>${esc(s.meanAbsError)}</b><span>Mean abs. error (levels)</span></div>
          <div class="stat"><b>${s.bias > 0 ? '+' : ''}${esc(s.bias)}</b><span>Bias (officer − AI)</span></div>
        </div>
        <p class="small">${bias} Reviews of fallback/“needs review” reports (${esc(s.fallbackReviewed)}) are excluded because they are not model output.</p>
        <div class="tablewrap"><table><thead><tr><th></th>${[1, 2, 3, 4, 5].map((n) => `<th style="text-align:center">Officer ${n}</th>`).join('')}</tr></thead><tbody>${rows}</tbody></table></div>
        <p class="muted small">Rows = AI severity from the Table-2 thresholds, columns = officer's final rating. A strong diagonal supports the thresholds;
        an off-diagonal band suggests re-tuning them (paper §5.4-ii).</p>`;
    },
  });
})();
```

### `swachhdrishti-backend/src/test/java/com/swachhdrishti/backend/service/ReviewMetricsTest.java` — NEW FILE
```java
package com.swachhdrishti.backend.service;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ReviewMetricsTest {

    @Test
    void emptyInputGivesZeros() {
        var s = ReviewMetrics.compute(List.of());
        assertEquals(0, s.reviewed());
        assertEquals(0.0, s.agreementRate());
    }

    @Test
    void agreementWithinOneMeanErrorAndBias() {
        // AI 2 -> officer 2 (agree); 2 -> 3 (+1); 3 -> 5 (+2); 4 -> 3 (-1)
        var s = ReviewMetrics.compute(List.of(
                new int[]{2, 2}, new int[]{2, 3}, new int[]{3, 5}, new int[]{4, 3}));
        assertEquals(4, s.reviewed());
        assertEquals(1, s.confirmed());
        assertEquals(3, s.adjusted());
        assertEquals(0.25, s.agreementRate(), 1e-9);
        assertEquals(0.75, s.withinOneRate(), 1e-9);          // |diff| <= 1 for 3 of 4
        assertEquals(1.0, s.meanAbsError(), 1e-9);            // (0+1+2+1)/4
        assertEquals(0.5, s.bias(), 1e-9);                    // (0+1+2-1)/4 -> AI under-estimates
        assertEquals(1, s.matrix()[1][1]);                    // ai 2, officer 2
        assertEquals(1, s.matrix()[2][4]);                    // ai 3, officer 5
    }

    @Test
    void corruptRowsAreIgnored() {
        var s = ReviewMetrics.compute(List.of(new int[]{0, 3}, new int[]{3, 9}, new int[]{3, 3}));
        assertEquals(1, s.reviewed());
        assertEquals(1.0, s.agreementRate(), 1e-9);
    }
}
```

## How to test this phase

**1. Unit test**
```bash
cd swachhdrishti-backend
mvn -q test -Dtest=ReviewMetricsTest
```
**2. UI**
1. Restart backend. Create: 1 citizen, 1 worker, 1 officer. Citizen files 3 reports.
2. Officer → **Review** on report #1 → leave severity unchanged → button says *Confirm severity* → click. The modal now says **confirmed**.
3. Report #2 → change severity (e.g. 2 → 4) → button changes to *Apply adjustment* → click. Modal says **adjusted by the officer: AI said 2 → now 4**; SLA changes accordingly.
4. In the same modal choose the worker → **Assign**. Worker window → *Assigned to me* shows the job.
5. Officer → tab **Severity validation**. **Expected:** 2 reviewed, 50 % exact agreement, bias +1.0 (officer higher than AI), confusion matrix with one diagonal and one off-diagonal cell.
6. Try to review a CLEANED complaint → toast error (409).

**3. API** (optional)
```bash
curl -X POST $API/officer/complaints/1/review -H "Authorization: Bearer $OFFICER" -H "Content-Type: application/json" -d '{"severity":4,"note":"larger than photo shows"}'
curl $API/officer/review-stats -H "Authorization: Bearer $OFFICER"
```

---


# Phase 3 — Geofence hardening: accuracy, mock flag, impossible jumps, audit trail, demo simulator

**Goal.** Turn the paper's 'planned' spoof defence into running server-side rules and make them demonstrable.

**Paper link.** §4.2 (spoofed coordinates), §5.4(v), §6 future work.

## Files in this phase

| Action | File |
|---|---|
| CHANGE (replace whole file) | `swachhdrishti-backend/src/main/java/com/swachhdrishti/backend/controller/OfficerController.java` |
| CHANGE (replace whole file) | `swachhdrishti-backend/src/main/java/com/swachhdrishti/backend/dto/DisposalLogResponse.java` |
| CHANGE (replace whole file) | `swachhdrishti-backend/src/main/java/com/swachhdrishti/backend/dto/WorkerVerifyRequest.java` |
| CHANGE (replace whole file) | `swachhdrishti-backend/src/main/java/com/swachhdrishti/backend/entity/DisposalLog.java` |
| CHANGE (replace whole file) | `swachhdrishti-backend/src/main/java/com/swachhdrishti/backend/repository/DisposalLogRepository.java` |
| NEW | `swachhdrishti-backend/src/main/java/com/swachhdrishti/backend/service/GpsPlausibility.java` |
| CHANGE (replace whole file) | `swachhdrishti-backend/src/main/java/com/swachhdrishti/backend/service/WorkerService.java` |
| CHANGE (apply diff) | `swachhdrishti-backend/src/main/resources/application.properties` |
| NEW | `swachhdrishti-backend/src/main/resources/static/js/p3-geofence.js` |
| NEW | `swachhdrishti-backend/src/test/java/com/swachhdrishti/backend/GeofenceHardeningIntegrationTest.java` |
| NEW | `swachhdrishti-backend/src/test/java/com/swachhdrishti/backend/service/GpsPlausibilityTest.java` |
| EDIT (find/replace, 1 edit) | `swachhdrishti-backend/src/main/resources/static/index.html` |

> Honest limit (also stated in the UI and runbook): a rooted device can forge any telemetry. These rules stop casual spoofing and make attempts auditable; full protection needs a native worker app with Play Integrity.


## `index.html` edits

Open `swachhdrishti-backend/src/main/resources/static/index.html`. For each edit, find the **FIND** text (it occurs exactly once) and replace it with the **REPLACE** text.

**Edit 1.** Phase 3: load the geofence plug-in.

FIND:
```javascript
<script src="/js/p2-review.js"></script>

```
REPLACE WITH:
```javascript
<script src="/js/p2-review.js"></script>
<script src="/js/p3-geofence.js"></script>

```

## Code

### `swachhdrishti-backend/src/main/java/com/swachhdrishti/backend/controller/OfficerController.java` — CHANGE — replace the whole file with:
```java
package com.swachhdrishti.backend.controller;

import com.swachhdrishti.backend.dto.ChronicZoneResponse;
import com.swachhdrishti.backend.dto.DisposalLogResponse;
import com.swachhdrishti.backend.dto.HotspotResponse;
import com.swachhdrishti.backend.entity.Complaint;
import com.swachhdrishti.backend.entity.DisposalLog;
import com.swachhdrishti.backend.repository.ChronicZoneRepository;
import com.swachhdrishti.backend.repository.ComplaintRepository;
import com.swachhdrishti.backend.repository.DisposalLogRepository;
import com.swachhdrishti.backend.repository.HotspotClusterRepository;
import com.swachhdrishti.backend.security.RequestUser;
import com.swachhdrishti.backend.service.HotspotSchedulerService;
import com.swachhdrishti.backend.service.RepeatMonitorSchedulerService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Everything here is OFFICER-only. */
@RestController
@RequestMapping("/api/officer")
public class OfficerController {

    private final HotspotClusterRepository hotspotClusterRepository;
    private final ComplaintRepository complaintRepository;
    private final ChronicZoneRepository chronicZoneRepository;
    private final DisposalLogRepository disposalLogRepository;
    private final HotspotSchedulerService hotspotSchedulerService;
    private final RepeatMonitorSchedulerService repeatMonitorSchedulerService;

    public OfficerController(HotspotClusterRepository hotspotClusterRepository,
                             ComplaintRepository complaintRepository,
                             ChronicZoneRepository chronicZoneRepository,
                             DisposalLogRepository disposalLogRepository,
                             HotspotSchedulerService hotspotSchedulerService,
                             RepeatMonitorSchedulerService repeatMonitorSchedulerService) {
        this.hotspotClusterRepository = hotspotClusterRepository;
        this.complaintRepository = complaintRepository;
        this.chronicZoneRepository = chronicZoneRepository;
        this.disposalLogRepository = disposalLogRepository;
        this.hotspotSchedulerService = hotspotSchedulerService;
        this.repeatMonitorSchedulerService = repeatMonitorSchedulerService;
    }

    // K-Means hotspot predictions (cluster centre, size, risk level).
    @GetMapping("/hotspots")
    public List<HotspotResponse> hotspots(HttpServletRequest request) {
        RequestUser.from(request).requireRole("OFFICER");
        return hotspotClusterRepository.findAll().stream().map(HotspotResponse::from).toList();
    }

    // Locations that keep re-offending after cleanup (from the 72-hour trap).
    @GetMapping("/chronic-zones")
    public List<ChronicZoneResponse> chronicZones(HttpServletRequest request) {
        RequestUser.from(request).requireRole("OFFICER");
        return chronicZoneRepository.findAllByOrderByRepeatCountDesc().stream()
                .map(ChronicZoneResponse::from).toList();
    }

    // Worker cleanup attempts incl. rejected ones. ?authorised=false shows only rejected attempts.
    @GetMapping("/disposal-logs")
    public List<DisposalLogResponse> disposalLogs(@RequestParam(required = false) Boolean authorised,
                                                  HttpServletRequest request) {
        RequestUser.from(request).requireRole("OFFICER");
        List<DisposalLog> logs = authorised == null
                ? disposalLogRepository.findTop100ByOrderByDisposedAtDesc()
                : disposalLogRepository.findTop100ByIsAuthorisedOrderByDisposedAtDesc(authorised);
        return logs.stream().map(DisposalLogResponse::from).toList();
    }

    // Dashboard summary counters.
    @GetMapping("/stats")
    public Map<String, Long> stats(HttpServletRequest request) {
        RequestUser.from(request).requireRole("OFFICER");
        Map<String, Long> stats = new LinkedHashMap<>();
        stats.put("pending", complaintRepository.countByStatus(Complaint.Status.PENDING));
        stats.put("assigned", complaintRepository.countByStatus(Complaint.Status.ASSIGNED));
        stats.put("cleaned", complaintRepository.countByStatus(Complaint.Status.CLEANED));
        stats.put("reopened", complaintRepository.countByStatus(Complaint.Status.REOPENED));
        stats.put("closed", complaintRepository.countByStatus(Complaint.Status.CLOSED));
        stats.put("total", complaintRepository.count());
        stats.put("chronicZones", chronicZoneRepository.count());
        stats.put("rejectedCleanupAttempts", disposalLogRepository.countByIsAuthorisedFalse());
        stats.put("suspiciousCleanupAttempts", disposalLogRepository.countBySuspiciousTrue());
        return stats;
    }

    // Run the weekly K-Means job now instead of waiting a week.
    @PostMapping("/hotspots/refresh")
    public Map<String, Integer> refreshHotspots(HttpServletRequest request) {
        RequestUser.from(request).requireRole("OFFICER");
        return Map.of("clustersWritten", hotspotSchedulerService.generateHotspots());
    }

    // Run the 72-hour repeat-complaint check now instead of waiting up to 6 hours.
    @PostMapping("/repeat-monitor/run")
    public Map<String, Integer> runRepeatMonitor(HttpServletRequest request) {
        RequestUser.from(request).requireRole("OFFICER");
        return Map.of("ticketsReopened", repeatMonitorSchedulerService.checkForRepeatComplaints());
    }
}
```

### `swachhdrishti-backend/src/main/java/com/swachhdrishti/backend/dto/DisposalLogResponse.java` — CHANGE — replace the whole file with:
```java
package com.swachhdrishti.backend.dto;

import com.swachhdrishti.backend.entity.DisposalLog;

import java.time.LocalDateTime;

public record DisposalLogResponse(Long disposalId, Long complaintId, Long workerId, String workerName,
                                  Double workerLatitude, Double workerLongitude,
                                  boolean authorised, LocalDateTime disposedAt,
                                  Double accuracyMeters, Double distanceMeters, String zoneName,
                                  boolean suspicious, String rejectReason) {

    public static DisposalLogResponse from(DisposalLog d) {
        return new DisposalLogResponse(d.getDisposalId(),
                d.getComplaint().getComplaintId(),
                d.getWorker().getUserId(), d.getWorker().getName(),
                d.getWorkerLatitude(), d.getWorkerLongitude(),
                Boolean.TRUE.equals(d.getIsAuthorised()), d.getDisposedAt(),
                d.getAccuracyMeters(), d.getDistanceMeters(), d.getZoneName(),
                Boolean.TRUE.equals(d.getSuspicious()), d.getRejectReason());
    }
}
```

### `swachhdrishti-backend/src/main/java/com/swachhdrishti/backend/dto/WorkerVerifyRequest.java` — CHANGE — replace the whole file with:
```java
package com.swachhdrishti.backend.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

/** What the worker's "Mark as Cleaned" action sends. */
@Getter
@Setter
public class WorkerVerifyRequest {
    @NotNull
    private Long complaintId;

    @NotNull
    @DecimalMin("-90.0")
    @DecimalMax("90.0")
    private Double workerLatitude;

    @NotNull
    @DecimalMin("-180.0")
    @DecimalMax("180.0")
    private Double workerLongitude;

    // --- Telemetry (optional unless app.geofence.require-telemetry=true) ---

    // Horizontal accuracy radius reported by the device, in metres (browser: coords.accuracy).
    @DecimalMin("0.0")
    @DecimalMax("100000.0")
    private Double accuracyMeters;

    // True if the client detected a mock-location provider (native Android: Location.isMock()).
    // A browser cannot know this and leaves it null.
    private Boolean mocked;
}
```

### `swachhdrishti-backend/src/main/java/com/swachhdrishti/backend/entity/DisposalLog.java` — CHANGE — replace the whole file with:
```java
package com.swachhdrishti.backend.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import lombok.NoArgsConstructor;
import java.time.LocalDateTime;

// Matches "disposal_logs". Records where a worker actually stood when they
// clicked "Cleaned" — this is the proof used by the GPS accountability check.
@Entity
@Table(name = "disposal_logs")
@Getter
@Setter
@NoArgsConstructor
public class DisposalLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long disposalId;

    @ManyToOne
    @JoinColumn(name = "complaint_id", nullable = false)
    private Complaint complaint;

    @ManyToOne
    @JoinColumn(name = "worker_id", nullable = false)
    private User worker;

    private Double workerLatitude;
    private Double workerLongitude;

    private Boolean isAuthorised = false;

    // ---- Evidence added in Phase 3 ----
    private Double accuracyMeters;          // device-reported GPS accuracy (null = not reported)
    private Double distanceMeters;          // Haversine distance to the nearest authorised zone
    private String zoneName;                // that nearest zone

    // True when the position failed a plausibility rule (mock flag, coarse fix, teleport jump).
    private Boolean suspicious = false;

    @jakarta.persistence.Column(length = 300)
    private String rejectReason;

    private LocalDateTime disposedAt = LocalDateTime.now();
}
```

### `swachhdrishti-backend/src/main/java/com/swachhdrishti/backend/repository/DisposalLogRepository.java` — CHANGE — replace the whole file with:
```java
package com.swachhdrishti.backend.repository;

import com.swachhdrishti.backend.entity.DisposalLog;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface DisposalLogRepository extends JpaRepository<DisposalLog, Long> {

    List<DisposalLog> findTop100ByOrderByDisposedAtDesc();

    List<DisposalLog> findTop100ByIsAuthorisedOrderByDisposedAtDesc(Boolean isAuthorised);

    long countByIsAuthorisedFalse();

    long countBySuspiciousTrue();

    // The same worker's recent, trustworthy fixes (newest first) - the baseline for the jump check.
    @org.springframework.data.jpa.repository.Query(
            "select d from DisposalLog d where d.worker.userId = :workerId and d.suspicious = false "
          + "and d.accuracyMeters is not null and d.accuracyMeters <= :maxAccuracy and d.disposedAt > :since "
          + "order by d.disposedAt desc")
    java.util.List<DisposalLog> findTrustedRecent(
            @org.springframework.data.repository.query.Param("workerId") Long workerId,
            @org.springframework.data.repository.query.Param("maxAccuracy") double maxAccuracy,
            @org.springframework.data.repository.query.Param("since") java.time.LocalDateTime since);
}
```

### `swachhdrishti-backend/src/main/java/com/swachhdrishti/backend/service/GpsPlausibility.java` — NEW FILE
```java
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
```

### `swachhdrishti-backend/src/main/java/com/swachhdrishti/backend/service/WorkerService.java` — CHANGE — replace the whole file with:
```java
package com.swachhdrishti.backend.service;

import com.swachhdrishti.backend.dto.WorkerVerifyRequest;
import com.swachhdrishti.backend.dto.WorkerVerifyResponse;
import com.swachhdrishti.backend.entity.Complaint;
import com.swachhdrishti.backend.entity.DisposalLog;
import com.swachhdrishti.backend.entity.DisposalZone;
import com.swachhdrishti.backend.entity.RepeatMonitor;
import com.swachhdrishti.backend.entity.User;
import com.swachhdrishti.backend.exception.ApiException;
import com.swachhdrishti.backend.repository.ComplaintRepository;
import com.swachhdrishti.backend.repository.DisposalLogRepository;
import com.swachhdrishti.backend.repository.DisposalZoneRepository;
import com.swachhdrishti.backend.repository.RepeatMonitorRepository;
import com.swachhdrishti.backend.repository.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

/** Layer 1 of the accountability system: the GPS geofence on "mark as cleaned". */
@Service
public class WorkerService {

    private final ComplaintRepository complaintRepository;
    private final UserRepository userRepository;
    private final DisposalZoneRepository disposalZoneRepository;
    private final DisposalLogRepository disposalLogRepository;
    private final RepeatMonitorRepository repeatMonitorRepository;
    private final HaversineService haversineService;
    private final RewardService rewardService;

    @Value("${app.repeat-monitor.window-hours:72}")
    private long monitorWindowHours;

    // --- GPS plausibility policy (Phase 3) ---
    @Value("${app.geofence.require-telemetry:false}")
    private boolean requireTelemetry;

    @Value("${app.geofence.max-accuracy-meters:75}")
    private double maxAccuracyMeters;

    @Value("${app.geofence.max-speed-kmh:200}")
    private double maxSpeedKmh;

    @Value("${app.geofence.min-interval-seconds:10}")
    private double minIntervalSeconds;

    @Value("${app.geofence.jump-window-minutes:30}")
    private long jumpWindowMinutes;

    public WorkerService(ComplaintRepository complaintRepository,
                         UserRepository userRepository,
                         DisposalZoneRepository disposalZoneRepository,
                         DisposalLogRepository disposalLogRepository,
                         RepeatMonitorRepository repeatMonitorRepository,
                         HaversineService haversineService,
                         RewardService rewardService) {
        this.complaintRepository = complaintRepository;
        this.userRepository = userRepository;
        this.disposalZoneRepository = disposalZoneRepository;
        this.disposalLogRepository = disposalLogRepository;
        this.repeatMonitorRepository = repeatMonitorRepository;
        this.haversineService = haversineService;
        this.rewardService = rewardService;
    }

    /** A worker claims an open complaint (PENDING / REOPENED -> ASSIGNED). Idempotent for the same worker. */
    @Transactional
    public Complaint assign(Long workerId, Long complaintId) {
        User worker = userRepository.findById(workerId)
                .orElseThrow(() -> new ApiException(404, "Worker not found"));
        Complaint complaint = complaintRepository.findById(complaintId)
                .orElseThrow(() -> new ApiException(404, "Complaint not found"));

        switch (complaint.getStatus()) {
            case CLEANED, CLOSED -> throw new ApiException(409, "This complaint is already " + complaint.getStatus() + ".");
            case ASSIGNED -> {
                if (complaint.getAssignedWorker() != null && !complaint.getAssignedWorker().getUserId().equals(workerId)) {
                    throw new ApiException(409, "This complaint is already assigned to "
                            + complaint.getAssignedWorker().getName() + ".");
                }
            }
            default -> { /* PENDING or REOPENED: free to claim */ }
        }

        complaint.setAssignedWorker(worker);
        complaint.setStatus(Complaint.Status.ASSIGNED);
        return complaintRepository.save(complaint);
    }

    /**
     * Verifies a cleanup. The Haversine distance is computed HERE, on the
     * server, so a client cannot alter the result. The attempt is always
     * logged - authorised or not - which keeps the evidence trail honest.
     */
    @Transactional
    public WorkerVerifyResponse verifyCleanup(Long workerId, WorkerVerifyRequest request) {
        User worker = userRepository.findById(workerId)
                .orElseThrow(() -> new ApiException(404, "Worker not found"));

        Complaint complaint = complaintRepository.findById(request.getComplaintId())
                .orElseThrow(() -> new ApiException(404, "Complaint not found"));

        if (complaint.getStatus() == Complaint.Status.CLEANED || complaint.getStatus() == Complaint.Status.CLOSED) {
            throw new ApiException(409, "This complaint is already " + complaint.getStatus() + ".");
        }
        if (complaint.getStatus() == Complaint.Status.ASSIGNED
                && complaint.getAssignedWorker() != null
                && !complaint.getAssignedWorker().getUserId().equals(workerId)) {
            throw new ApiException(409, "This complaint is assigned to "
                    + complaint.getAssignedWorker().getName() + ".");
        }

        List<DisposalZone> zones = disposalZoneRepository.findByIsActiveTrue();
        if (zones.isEmpty()) {
            throw new ApiException(500, "No authorised disposal zones configured. Ask an admin to seed disposal_zones.");
        }

        // Nearest authorised zone to the worker's current GPS.
        DisposalZone nearest = null;
        double nearestDistance = Double.MAX_VALUE;
        for (DisposalZone zone : zones) {
            double d = haversineService.distanceInMeters(
                    request.getWorkerLatitude(), request.getWorkerLongitude(),
                    zone.getLatitude(), zone.getLongitude());
            if (d < nearestDistance) {
                nearestDistance = d;
                nearest = zone;
            }
        }

        double distance = Math.round(nearestDistance * 10) / 10.0;
        boolean withinZone = nearestDistance <= nearest.getRadiusMeters();

        // Plausibility of the reported position itself (mock flag, coarse fix, teleport jump).
        LocalDateTime now = LocalDateTime.now();
        GpsPlausibility.Verdict plausibility = GpsPlausibility.check(
                new GpsPlausibility.Policy(requireTelemetry, maxAccuracyMeters, maxSpeedKmh, minIntervalSeconds),
                request.getAccuracyMeters(), request.getMocked(),
                previousTrustedFix(workerId, now),
                request.getWorkerLatitude(), request.getWorkerLongitude());

        boolean isAuthorised = withinZone && plausibility.ok();

        DisposalLog log = new DisposalLog();
        log.setComplaint(complaint);
        log.setWorker(worker);
        log.setWorkerLatitude(request.getWorkerLatitude());
        log.setWorkerLongitude(request.getWorkerLongitude());
        log.setIsAuthorised(isAuthorised);
        log.setAccuracyMeters(request.getAccuracyMeters());
        log.setDistanceMeters(distance);
        log.setZoneName(nearest.getZoneName());
        log.setSuspicious(!plausibility.ok());
        log.setRejectReason(!plausibility.ok() ? truncate(plausibility.reason(), 300)
                : (withinZone ? null : "outside the " + nearest.getRadiusMeters() + " m zone radius"));
        disposalLogRepository.save(log);

        if (!plausibility.ok()) {
            return new WorkerVerifyResponse(false, distance, nearest.getZoneName(),
                    "Location rejected: " + plausibility.reason()
                            + ". The attempt was recorded and flagged for officer review.");
        }
        if (!withinZone) {
            return new WorkerVerifyResponse(false, distance, nearest.getZoneName(),
                    "Too far from " + nearest.getZoneName() + " (" + distance + " m). You must be within "
                            + nearest.getRadiusMeters() + " m to confirm this cleanup.");
        }

        // GPS check passed: mark cleaned, record the worker, reward the citizen,
        // and start the 72-hour fraud watch (Layer 2).
        complaint.setStatus(Complaint.Status.CLEANED);
        complaint.setAssignedWorker(worker);
        complaint.setCleanedAt(now);
        complaintRepository.save(complaint);

        rewardService.rewardForVerifiedReport(complaint);

        RepeatMonitor monitor = new RepeatMonitor();
        monitor.setComplaint(complaint);
        monitor.setLatitude(complaint.getLatitude());
        monitor.setLongitude(complaint.getLongitude());
        monitor.setClosedAt(now);
        monitor.setExpiryAt(now.plusHours(monitorWindowHours));
        repeatMonitorRepository.save(monitor);

        return new WorkerVerifyResponse(true, distance, nearest.getZoneName(),
                "Cleanup verified at " + nearest.getZoneName() + ". Complaint marked as cleaned.");
    }

    /** The worker's latest trustworthy fix within the jump window, or null if there is none. */
    private GpsPlausibility.Previous previousTrustedFix(Long workerId, LocalDateTime now) {
        List<DisposalLog> recent = disposalLogRepository.findTrustedRecent(
                workerId, maxAccuracyMeters, now.minusMinutes(jumpWindowMinutes));
        if (recent.isEmpty()) return null;
        DisposalLog last = recent.get(0);
        long seconds = Math.max(0, Duration.between(last.getDisposedAt(), now).getSeconds());
        return new GpsPlausibility.Previous(last.getWorkerLatitude(), last.getWorkerLongitude(), seconds);
    }

    private static String truncate(String s, int max) {
        return s == null || s.length() <= max ? s : s.substring(0, max);
    }
}
```

### `swachhdrishti-backend/src/main/resources/application.properties` — CHANGE (apply this diff; lines starting `+` are added, `-` removed)
```diff
--- before
+++ after
@@ -57 +57,10 @@
 management.endpoints.web.exposure.include=health
+
+# ---- Geofence hardening (Phase 3) ----
+# true = reject "Mark cleaned" requests that carry no GPS accuracy value (recommended for real deployments).
+# false keeps older clients (and curl examples without telemetry) working.
+app.geofence.require-telemetry=${GEOFENCE_REQUIRE_TELEMETRY:false}
+app.geofence.max-accuracy-meters=75
+app.geofence.max-speed-kmh=200
+app.geofence.min-interval-seconds=10
+app.geofence.jump-window-minutes=30
```

### `swachhdrishti-backend/src/main/resources/static/js/p3-geofence.js` — NEW FILE
```javascript
/* Phase 3 - Geofence hardening UI.
   (a) DEMO_MODE only: a GPS *simulator* inside the "Mark cleaned" panel. It sends fake coordinates
       exactly like a spoofing client would, and the SERVER decides - so you can show every rule firing live.
   (b) Officer tab "Geofence audit": distance, accuracy and the reason for every accepted/rejected attempt. */
(function () {
  'use strict';

  const metresToLat = (m) => m / 111320;

  /* ---------- (a) simulator ---------- */
  ext.verifyTools.push((c, panel) => {
    const cfg = state.config || {};
    const rules = `<p class="muted small" style="margin:8px 0 0">Server rules: within the zone radius · GPS accuracy ≤ ${esc(cfg.geofenceMaxAccuracyMeters ?? 75)} m ·
      no jump faster than ${esc(cfg.geofenceMaxSpeedKmh ?? 200)} km/h from your previous fix · no mock-location flag.</p>`;
    if (!cfg.demoMode || !state.zones.length) { panel.insertAdjacentHTML('beforeend', rules); return; }

    const z = state.zones[0];
    const sims = [];
    state.zones.slice(0, 3).forEach((zone) => sims.push({
      label: `✅ Inside ${zone.zoneName} (~20 m)`, lat: zone.latitude + metresToLat(20), lng: zone.longitude, extra: { accuracyMeters: 6 } }));
    sims.push(
      { label: `⛔ 150 m outside ${z.zoneName}`, lat: z.latitude + metresToLat(150), lng: z.longitude, extra: { accuracyMeters: 6 } },
      { label: '📶 Coarse GPS fix (±300 m)', lat: z.latitude + metresToLat(10), lng: z.longitude, extra: { accuracyMeters: 300 } },
      { label: '🛰️ Mock-GPS flag set', lat: z.latitude + metresToLat(10), lng: z.longitude, extra: { accuracyMeters: 5, mocked: true } },
      { label: '🚀 Teleport 26 km (spoof jump)', lat: 28.6139, lng: 77.2090, extra: { accuracyMeters: 5 } });

    const wrap = document.createElement('div');
    wrap.className = 'sdsec';
    wrap.innerHTML = `<h3>🧪 GPS simulator <span class="badge b-review">DEMO MODE</span></h3>
      <p class="muted small" style="margin-top:0">Sends fake coordinates like a spoofing client would. The server runs the same checks as for a real phone.
      Tip: press “150 m outside”, then “Teleport”, then “Inside”.</p>
      <div class="row">${sims.map((s, i) => `<button class="sm ghost" data-p3sim="${i}">${esc(s.label)}</button>`).join('')}</div>${rules}`;
    wrap.addEventListener('click', (ev) => {
      const b = ev.target.closest('[data-p3sim]'); if (!b) return;
      const s = sims[Number(b.dataset.p3sim)];
      sendVerify(s.lat, s.lng, s.extra);
    });
    panel.appendChild(wrap);
  });

  /* ---------- (b) officer audit tab ---------- */
  ext.officerTabs.push({
    id: 'geoaudit',
    label: 'Geofence audit',
    async render(body) {
      const all = await api('/api/officer/disposal-logs');
      const view = (list) => table(['When', 'Complaint', 'Worker', 'Nearest zone', 'Distance', 'GPS ±', 'Verdict', 'Why'],
        list.map((l) => {
          const verdict = l.suspicious ? badge('suspicious', 'bad') : l.authorised ? badge('accepted', 'ok') : badge('outside zone', 'PENDING');
          return `<tr class="${l.suspicious ? 'reopened' : ''}"><td>${fmtTime(l.disposedAt)}</td><td>#${esc(l.complaintId)}</td><td>${esc(l.workerName)}</td>
            <td>${esc(l.zoneName || '—')}</td><td>${l.distanceMeters == null ? '—' : esc(l.distanceMeters) + ' m'}</td>
            <td>${l.accuracyMeters == null ? '<span class="muted">n/a</span>' : '±' + esc(Math.round(l.accuracyMeters)) + ' m'}</td>
            <td>${verdict}</td><td class="small">${esc(l.rejectReason || '')}</td></tr>`;
        }), 'No attempts match.');

      body.innerHTML = `<div class="row" style="margin-bottom:10px">
          <b>Every “Mark cleaned” attempt, accepted or not</b><div class="grow"></div>
          <select id="p3Filter" style="width:auto"><option value="all">All attempts</option><option value="rejected">Rejected only</option><option value="suspicious">Suspicious only</option></select></div>
        <div class="tablewrap" id="p3Table"></div>
        <p class="muted small">“Suspicious” = the position itself was implausible (mock flag, coarse fix, impossible jump).
        A browser cannot read the mock flag; defeating a rooted-device spoof needs the native worker app (paper §6).</p>`;
      const draw = () => {
        const f = $('p3Filter').value;
        $('p3Table').innerHTML = view(all.filter((l) => f === 'all' ? true : f === 'rejected' ? !l.authorised : l.suspicious));
      };
      $('p3Filter').addEventListener('change', draw); draw();
    },
  });
})();
```

### `swachhdrishti-backend/src/test/java/com/swachhdrishti/backend/GeofenceHardeningIntegrationTest.java` — NEW FILE
```java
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
```

### `swachhdrishti-backend/src/test/java/com/swachhdrishti/backend/service/GpsPlausibilityTest.java` — NEW FILE
```java
package com.swachhdrishti.backend.service;

import com.swachhdrishti.backend.service.GpsPlausibility.Policy;
import com.swachhdrishti.backend.service.GpsPlausibility.Previous;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GpsPlausibilityTest {

    private static final Policy LENIENT = new Policy(false, 75, 200, 10);
    private static final Policy STRICT = new Policy(true, 75, 200, 10);
    private static final double LAT = 28.6692, LNG = 77.4538;

    @Test
    void mockFlagIsRejected() {
        assertFalse(GpsPlausibility.check(LENIENT, 5.0, true, null, LAT, LNG).ok());
        assertTrue(GpsPlausibility.check(LENIENT, 5.0, false, null, LAT, LNG).ok());
        assertTrue(GpsPlausibility.check(LENIENT, 5.0, null, null, LAT, LNG).ok());   // browser: unknown
    }

    @Test
    void missingAccuracyOnlyMattersWhenTelemetryIsRequired() {
        assertTrue(GpsPlausibility.check(LENIENT, null, null, null, LAT, LNG).ok());
        var v = GpsPlausibility.check(STRICT, null, null, null, LAT, LNG);
        assertFalse(v.ok());
        assertTrue(v.reason().contains("accuracy"));
    }

    @Test
    void coarseFixIsRejectedButTheLimitItselfIsAllowed() {
        assertFalse(GpsPlausibility.check(STRICT, 76.0, null, null, LAT, LNG).ok());
        assertTrue(GpsPlausibility.check(STRICT, 75.0, null, null, LAT, LNG).ok());
        assertTrue(GpsPlausibility.check(STRICT, 4.0, null, null, LAT, LNG).ok());
    }

    @Test
    void teleportingIsRejected() {
        // ~26 km away, one second later (clamped to the 10 s minimum) -> thousands of km/h
        var v = GpsPlausibility.check(STRICT, 5.0, null, new Previous(28.6139, 77.2090, 1), LAT, LNG);
        assertFalse(v.ok());
        assertTrue(v.reason().contains("jump"));
    }

    @Test
    void ordinaryMovementIsAllowed() {
        // 0.0045 deg latitude ~ 500 m in 10 s = 180 km/h: under the 200 km/h limit
        assertTrue(GpsPlausibility.check(STRICT, 5.0, null, new Previous(LAT - 0.0045, LNG, 10), LAT, LNG).ok());
        // 0.0060 deg ~ 667 m in 10 s = 240 km/h: over the limit
        assertFalse(GpsPlausibility.check(STRICT, 5.0, null, new Previous(LAT - 0.0060, LNG, 10), LAT, LNG).ok());
        // the same 667 m, but 2 minutes later = 20 km/h: fine
        assertTrue(GpsPlausibility.check(STRICT, 5.0, null, new Previous(LAT - 0.0060, LNG, 120), LAT, LNG).ok());
    }

    @Test
    void attemptsMillisecondsApartDoNotDivideByZero() {
        // 130 m apart "0 s ago": clamped to 10 s -> 13 m/s = 47 km/h -> allowed
        assertTrue(GpsPlausibility.check(STRICT, 5.0, null, new Previous(LAT + 0.00117, LNG, 0), LAT, LNG).ok());
    }
}
```

## How to test this phase

**1. Unit + integration tests**
```bash
cd swachhdrishti-backend
mvn -q test -Dtest=GpsPlausibilityTest,GeofenceHardeningIntegrationTest,ApiFlowIntegrationTest
```
`ApiFlowIntegrationTest` must still pass (telemetry is optional by default). `GeofenceHardeningIntegrationTest` runs with telemetry **required** and checks: missing accuracy, mock flag, ±300 m fix → rejected; honest fix near the zone → accepted; teleport → rejected **and** flagged suspicious; the next honest attempt still works.

**2. UI demo** (start with `DEMO_MODE=true`)
1. Citizen files a report. Worker claims it → **Mark cleaned**.
2. The panel shows a **🧪 GPS simulator**. Press in this order:
   1. `⛔ 150 m outside` → *rejected: too far*
   2. `🚀 Teleport 26 km` → *rejected: implausible position jump*
   3. `🛰️ Mock-GPS flag set` → *rejected: mock provider*
   4. `📶 Coarse GPS fix` → *rejected: accuracy ±300 m*
   5. `✅ Inside Sector 12 (~20 m)` → **accepted**, complaint cleaned.
3. Officer → **Geofence audit** tab: five rows, three marked *suspicious*, with distance, accuracy and reason. Dashboard shows *suspiciousCleanupAttempts*.

**3. curl** (needs accuracy when `GEOFENCE_REQUIRE_TELEMETRY=true`)
```bash
curl -X POST $API/worker/verify -H "Authorization: Bearer $WORKER" -H "Content-Type: application/json" \
  -d '{"complaintId":1,"workerLatitude":28.6694,"workerLongitude":77.4538,"accuracyMeters":6}'
```

---


# Phase 4 — Better hotspots, hold-out validation, live map

**Goal.** Upgrade K-Means (k-means++, metres, silhouette-chosen k, radius, severity weights), add the back-test the paper says is missing, and show everything on a map.

**Paper link.** §4.4 (risk from density), §5.3, §5.4(vi).

## Files in this phase

| Action | File |
|---|---|
| NEW | `swachhdrishti-backend/src/main/java/com/swachhdrishti/backend/controller/OfficerHotspotController.java` |
| CHANGE (replace whole file) | `swachhdrishti-backend/src/main/java/com/swachhdrishti/backend/dto/HotspotResponse.java` |
| CHANGE (replace whole file) | `swachhdrishti-backend/src/main/java/com/swachhdrishti/backend/entity/HotspotCluster.java` |
| NEW | `swachhdrishti-backend/src/main/java/com/swachhdrishti/backend/service/HotspotBacktest.java` |
| NEW | `swachhdrishti-backend/src/main/java/com/swachhdrishti/backend/service/HotspotBacktestService.java` |
| CHANGE (replace whole file) | `swachhdrishti-backend/src/main/java/com/swachhdrishti/backend/service/HotspotSchedulerService.java` |
| CHANGE (replace whole file) | `swachhdrishti-backend/src/main/java/com/swachhdrishti/backend/service/KMeansService.java` |
| CHANGE (apply diff) | `swachhdrishti-backend/src/main/resources/application.properties` |
| NEW | `swachhdrishti-backend/src/main/resources/static/js/p4-map.js` |
| NEW | `swachhdrishti-backend/src/test/java/com/swachhdrishti/backend/service/HotspotBacktestTest.java` |
| NEW | `swachhdrishti-backend/src/test/java/com/swachhdrishti/backend/service/KMeansPlusPlusTest.java` |
| EDIT (find/replace, 1 edit) | `swachhdrishti-backend/src/main/resources/static/index.html` |

> Risk level is now severity-weighted: effective size = count × avgSeverity / 3, then the original thresholds (4 / 10 / 20) apply.


## `index.html` edits

Open `swachhdrishti-backend/src/main/resources/static/index.html`. For each edit, find the **FIND** text (it occurs exactly once) and replace it with the **REPLACE** text.

**Edit 1.** Phase 4: load the map + validation plug-in.

FIND:
```javascript
<script src="/js/p3-geofence.js"></script>

```
REPLACE WITH:
```javascript
<script src="/js/p3-geofence.js"></script>
<script src="/js/p4-map.js"></script>

```

## Code

### `swachhdrishti-backend/src/main/java/com/swachhdrishti/backend/controller/OfficerHotspotController.java` — NEW FILE
```java
package com.swachhdrishti.backend.controller;

import com.swachhdrishti.backend.security.RequestUser;
import com.swachhdrishti.backend.service.HotspotBacktestService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/officer")
public class OfficerHotspotController {

    private final HotspotBacktestService backtestService;

    public OfficerHotspotController(HotspotBacktestService backtestService) {
        this.backtestService = backtestService;
    }

    // Do hotspot clusters built from OLD complaints capture NEWER ones? (paper 5.3 / 5.4-vi)
    @GetMapping("/hotspots/backtest")
    public Map<String, Object> backtest(@RequestParam(defaultValue = "7") int days, HttpServletRequest request) {
        RequestUser.from(request).requireRole("OFFICER");
        int d = Math.max(1, Math.min(days, 90));
        return backtestService.run(d);
    }
}
```

### `swachhdrishti-backend/src/main/java/com/swachhdrishti/backend/dto/HotspotResponse.java` — CHANGE — replace the whole file with:
```java
package com.swachhdrishti.backend.dto;

import com.swachhdrishti.backend.entity.HotspotCluster;

import java.time.LocalDateTime;

public record HotspotResponse(Double latitude, Double longitude, Integer complaintCount,
                              String riskLevel, LocalDateTime generatedAt,
                              Double radiusMeters, Double avgSeverity) {

    public static HotspotResponse from(HotspotCluster h) {
        return new HotspotResponse(h.getCenterLatitude(), h.getCenterLongitude(),
                h.getComplaintCount(), h.getRiskLevel().name(), h.getGeneratedAt(),
                h.getRadiusMeters(), h.getAvgSeverity());
    }
}
```

### `swachhdrishti-backend/src/main/java/com/swachhdrishti/backend/entity/HotspotCluster.java` — CHANGE — replace the whole file with:
```java
package com.swachhdrishti.backend.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import lombok.NoArgsConstructor;
import java.time.LocalDateTime;

// Matches "hotspot_clusters". Output of the weekly K-Means job — predicted
// high-risk zones shown as a heatmap on the officer dashboard.
@Entity
@Table(name = "hotspot_clusters")
@Getter
@Setter
@NoArgsConstructor
public class HotspotCluster {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long clusterId;

    private Double centerLatitude;
    private Double centerLongitude;

    private Integer complaintCount;

    // Added in Phase 4
    private Double radiusMeters;   // 90 % of the cluster's complaints lie within this distance of the centre
    private Double avgSeverity;    // mean severity of the member complaints

    @Enumerated(EnumType.STRING)
    private RiskLevel riskLevel;

    private LocalDateTime generatedAt = LocalDateTime.now();

    public enum RiskLevel {
        LOW, MEDIUM, HIGH, CRITICAL
    }
}
```

### `swachhdrishti-backend/src/main/java/com/swachhdrishti/backend/service/HotspotBacktest.java` — NEW FILE
```java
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
```

### `swachhdrishti-backend/src/main/java/com/swachhdrishti/backend/service/HotspotBacktestService.java` — NEW FILE
```java
package com.swachhdrishti.backend.service;

import com.swachhdrishti.backend.entity.Complaint;
import com.swachhdrishti.backend.repository.ComplaintRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Runs {@link HotspotBacktest} on the real complaint table: train on complaints older than
 * `holdoutDays`, test on the newer ones. Answers "do hotspot areas receive later complaints?".
 */
@Service
public class HotspotBacktestService {

    @Value("${app.hotspot.min-complaints:5}")
    private int minComplaints;

    @Value("${app.hotspot.k:0}")
    private int k;

    @Value("${app.hotspot.k-max:8}")
    private int kMax;

    @Value("${app.hotspot.backtest-buffer-meters:100}")
    private double bufferMeters;

    private final ComplaintRepository complaintRepository;
    private final KMeansService kMeansService;

    public HotspotBacktestService(ComplaintRepository complaintRepository, KMeansService kMeansService) {
        this.complaintRepository = complaintRepository;
        this.kMeansService = kMeansService;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> run(int holdoutDays) {
        LocalDateTime cutoff = LocalDateTime.now().minusDays(holdoutDays);
        List<KMeansService.Point> train = new ArrayList<>(), test = new ArrayList<>();
        for (Complaint c : complaintRepository.findAll()) {
            if (c.getLatitude() == null || c.getLongitude() == null || c.getCreatedAt() == null) continue;
            var p = new KMeansService.Point(c.getLatitude(), c.getLongitude(),
                    c.getSeverity() == null ? SeverityService.FALLBACK_SEVERITY : c.getSeverity());
            (c.getCreatedAt().isBefore(cutoff) ? train : test).add(p);
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("holdoutDays", holdoutDays);
        out.put("trainCount", train.size());
        out.put("testCount", test.size());
        out.put("bufferMeters", bufferMeters);

        if (train.size() < minComplaints) {
            out.put("status", "insufficient_data");
            out.put("message", "Need at least " + minComplaints + " complaints older than " + holdoutDays
                    + " days to build clusters; found " + train.size() + ".");
            return out;
        }
        if (test.isEmpty()) {
            out.put("status", "insufficient_data");
            out.put("message", "No complaints in the last " + holdoutDays + " days to test against yet.");
            return out;
        }

        HotspotBacktest.Result r = HotspotBacktest.run(kMeansService, train, test, k, kMax, bufferMeters);
        out.put("status", "ok");
        out.put("clusters", r.clusters());
        out.put("k", r.k());
        out.put("hits", r.hits());
        out.put("hitRate", r.hitRate());
        out.put("coveredAreaFraction", r.coveredAreaFraction());
        out.put("lift", r.lift());
        return out;
    }
}
```

### `swachhdrishti-backend/src/main/java/com/swachhdrishti/backend/service/HotspotSchedulerService.java` — CHANGE — replace the whole file with:
```java
package com.swachhdrishti.backend.service;

import com.swachhdrishti.backend.entity.Complaint;
import com.swachhdrishti.backend.entity.HotspotCluster;
import com.swachhdrishti.backend.repository.ComplaintRepository;
import com.swachhdrishti.backend.repository.HotspotClusterRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Layer 3 of the accountability system: predicts likely dumping hotspots from
 * the GPS history of complaints using K-Means, once a week by default.
 */
@Service
public class HotspotSchedulerService {

    private static final Logger log = LoggerFactory.getLogger(HotspotSchedulerService.class);
    private static final int MAX_ITERATIONS = 100;

    /** 0 = choose k automatically (silhouette score); > 0 = fixed k. */
    @Value("${app.hotspot.k:0}")
    private int k;

    @Value("${app.hotspot.k-max:8}")
    private int kMax;

    @Value("${app.hotspot.min-complaints:5}")
    private int minComplaints;

    private final ComplaintRepository complaintRepository;
    private final HotspotClusterRepository hotspotClusterRepository;
    private final KMeansService kMeansService;

    public HotspotSchedulerService(ComplaintRepository complaintRepository,
                                   HotspotClusterRepository hotspotClusterRepository,
                                   KMeansService kMeansService) {
        this.complaintRepository = complaintRepository;
        this.hotspotClusterRepository = hotspotClusterRepository;
        this.kMeansService = kMeansService;
    }

    /**
     * Weekly batch (also callable on demand by an officer).
     *
     * @return number of hotspot clusters written; 0 if there is not enough data yet
     *         (the existing predictions are then left untouched)
     */
    @Scheduled(fixedRateString = "${app.hotspot.interval-ms:604800000}",
               initialDelayString = "${app.hotspot.initial-delay-ms:120000}")
    @Transactional
    public int generateHotspots() {
        List<KMeansService.Point> points = complaintRepository.findAll().stream()
                .filter(c -> c.getLatitude() != null && c.getLongitude() != null)
                // weight = severity, so a cluster of severe dumps ranks above the same number of small ones
                .map(c -> new KMeansService.Point(c.getLatitude(), c.getLongitude(),
                        c.getSeverity() == null ? SeverityService.FALLBACK_SEVERITY : c.getSeverity()))
                .toList();

        if (points.size() < minComplaints) {
            // The paper's known limitation: K-Means needs enough history to be meaningful.
            log.info("Hotspot job skipped: {} complaint(s) < minimum {}.", points.size(), minComplaints);
            return 0;
        }

        int useK = k > 0 ? k : kMeansService.chooseK(points, 2, kMax);
        log.info("Hotspot job: clustering {} complaint(s) with k={} ({}).", points.size(), useK, k > 0 ? "fixed" : "auto");
        List<KMeansService.ClusterResult> clusters = kMeansService.cluster(points, useK, MAX_ITERATIONS);

        // Replace the old predictions with this fresh batch.
        hotspotClusterRepository.deleteAllInBatch();

        int written = 0;
        for (KMeansService.ClusterResult cluster : clusters) {
            if (cluster.count() == 0) continue;

            HotspotCluster entity = new HotspotCluster();
            entity.setCenterLatitude(cluster.centerLat());
            entity.setCenterLongitude(cluster.centerLng());
            entity.setComplaintCount(cluster.count());
            entity.setRadiusMeters(Math.round(cluster.radiusMeters() * 10) / 10.0);
            entity.setAvgSeverity(Math.round(cluster.meanWeight() * 100) / 100.0);
            entity.setRiskLevel(riskLevelFor(cluster.count(), cluster.meanWeight()));
            hotspotClusterRepository.save(entity);
            written++;
        }
        log.info("Hotspot job: wrote {} cluster(s) from {} complaint(s).", written, points.size());
        return written;
    }

    /**
     * Severity-weighted risk: a cluster of average severity 3 is judged on its raw size; a cluster of
     * severity-5 dumps counts as if it were 5/3 as large, and a cluster of trivial reports as less.
     */
    static HotspotCluster.RiskLevel riskLevelFor(int complaintCount, double avgSeverity) {
        return riskLevelFor((int) Math.round(complaintCount * avgSeverity / SeverityService.FALLBACK_SEVERITY));
    }

    // Simple, explainable thresholds on (effective) cluster size.
    static HotspotCluster.RiskLevel riskLevelFor(int complaintCount) {
        if (complaintCount >= 20) return HotspotCluster.RiskLevel.CRITICAL;
        if (complaintCount >= 10) return HotspotCluster.RiskLevel.HIGH;
        if (complaintCount >= 4) return HotspotCluster.RiskLevel.MEDIUM;
        return HotspotCluster.RiskLevel.LOW;
    }
}
```

### `swachhdrishti-backend/src/main/java/com/swachhdrishti/backend/service/KMeansService.java` — CHANGE — replace the whole file with:
```java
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
```

### `swachhdrishti-backend/src/main/resources/application.properties` — CHANGE (apply this diff; lines starting `+` are added, `-` removed)
```diff
--- before
+++ after
@@ -38,3 +38,6 @@
 
-app.hotspot.k=5
+# 0 = pick k automatically with the silhouette score (up to k-max); >0 = fixed k
+app.hotspot.k=0
+app.hotspot.k-max=8
+app.hotspot.backtest-buffer-meters=100
 app.hotspot.min-complaints=5
```

### `swachhdrishti-backend/src/main/resources/static/js/p4-map.js` — NEW FILE
```javascript
/* Phase 4 - Live map + hotspot validation.
   Leaflet is loaded lazily from a CDN the first time the map tab is opened, so the rest of the
   portal keeps working offline (the tables remain available). */
(function () {
  'use strict';

  const SEV = ['', '#2e9e5b', '#8bbf3a', '#e0b72a', '#e07b2a', '#cf3b3b'];
  const RISK = { LOW: '#2e9e5b', MEDIUM: '#e0b72a', HIGH: '#e07b2a', CRITICAL: '#cf3b3b' };
  let leafletPromise = null, map = null;

  function loadLeaflet() {
    if (window.L) return Promise.resolve();
    if (leafletPromise) return leafletPromise;
    leafletPromise = new Promise((resolve, reject) => {
      const css = document.createElement('link');
      css.rel = 'stylesheet'; css.href = 'https://cdnjs.cloudflare.com/ajax/libs/leaflet/1.9.4/leaflet.min.css';
      document.head.appendChild(css);
      const js = document.createElement('script');
      js.src = 'https://cdnjs.cloudflare.com/ajax/libs/leaflet/1.9.4/leaflet.min.js';
      js.onload = resolve; js.onerror = () => { leafletPromise = null; reject(new Error('Could not load the map library (offline?)')); };
      document.head.appendChild(js);
    });
    return leafletPromise;
  }

  /* ---------- Live map ---------- */
  ext.officerTabs.push({
    id: 'map',
    label: '🗺️ Live map',
    async render(body) {
      body.innerHTML = '<div class="empty">Loading map…</div>';
      let complaints, zones, hotspots, chronic;
      try {
        await loadLeaflet();
        [complaints, zones, hotspots, chronic] = await Promise.all([
          api('/api/complaints'), api('/api/zones').catch(() => []),
          api('/api/officer/hotspots'), api('/api/officer/chronic-zones')]);
      } catch (e) {
        body.innerHTML = `<div class="empty">${esc(e.message)}<br><span class="small">Use the Hotspots and Chronic zones tabs for the same data as tables.</span></div>`;
        return;
      }

      body.innerHTML = `<div id="p4Map" style="height:560px;border-radius:14px;border:1px solid var(--line)"></div>
        <div class="small" style="margin-top:8px;display:flex;gap:14px;flex-wrap:wrap;align-items:center">
          <span>Complaints (dot size/colour = severity):</span>
          ${[1, 2, 3, 4, 5].map((n) => `<span><i style="display:inline-block;width:11px;height:11px;border-radius:50%;background:${SEV[n]}"></i> ${n}</span>`).join('')}
          <span>▭ green ring = authorised landfill zone · ◯ shaded = K-Means hotspot · red dashed = chronic / reopened</span></div>`;
      if (map) { map.remove(); map = null; }
      map = L.map('p4Map');
      L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png', { maxZoom: 19, attribution: '© OpenStreetMap contributors' }).addTo(map);

      const layers = { complaints: L.layerGroup(), zones: L.layerGroup(), hotspots: L.layerGroup(), chronic: L.layerGroup() };
      const bounds = [];

      complaints.filter((c) => c.latitude != null).forEach((c) => {
        const reopened = c.status === 'REOPENED', done = c.status === 'CLEANED' || c.status === 'CLOSED';
        const m = L.circleMarker([c.latitude, c.longitude], {
          radius: 4 + (c.severity || 3), color: reopened ? '#8b0000' : '#222', weight: reopened ? 3 : 1,
          dashArray: reopened ? '3 3' : null, fillColor: SEV[c.severity || 3], fillOpacity: done ? 0.25 : 0.85 });
        m.bindPopup(`<b>#${esc(c.complaintId)}</b> · ${esc(c.garbageType)}<br>Severity ${esc(c.severity)} · ${esc(c.status)}<br>
          <a href="#" data-p4detail="${esc(c.complaintId)}">Open details</a>`);
        m.addTo(layers.complaints); bounds.push([c.latitude, c.longitude]);
      });
      zones.forEach((z) => {
        L.circle([z.latitude, z.longitude], { radius: z.radiusMeters || 50, color: '#14683a', fillColor: '#2e9e5b', fillOpacity: 0.25 })
          .bindPopup(`<b>${esc(z.zoneName)}</b><br>Authorised disposal zone · ${esc(z.radiusMeters)} m geofence`).addTo(layers.zones);
        L.marker([z.latitude, z.longitude], { title: z.zoneName }).addTo(layers.zones);
        bounds.push([z.latitude, z.longitude]);
      });
      hotspots.forEach((h) => {
        L.circle([h.latitude, h.longitude], { radius: Math.max(h.radiusMeters || 0, 80), color: RISK[h.riskLevel] || '#555', weight: 2, fillOpacity: 0.18 })
          .bindPopup(`<b>${esc(h.riskLevel)} hotspot</b><br>${esc(h.complaintCount)} complaints · avg severity ${esc(h.avgSeverity ?? '–')}<br>radius ≈ ${esc(Math.round(h.radiusMeters || 0))} m`)
          .addTo(layers.hotspots);
      });
      chronic.forEach((z) => {
        L.circle([z.latitude, z.longitude], { radius: 50, color: '#8b0000', dashArray: '6 4', fill: false, weight: 3 })
          .bindPopup(`<b>Chronic zone</b><br>re-triggered ${esc(z.repeatCount)}× the 72-hour trap`).addTo(layers.chronic);
        bounds.push([z.latitude, z.longitude]);
      });

      Object.values(layers).forEach((l) => l.addTo(map));
      L.control.layers(null, { 'Complaints': layers.complaints, 'Disposal zones': layers.zones, 'Hotspots (K-Means)': layers.hotspots, 'Chronic zones': layers.chronic }, { collapsed: false }).addTo(map);
      if (bounds.length) map.fitBounds(bounds, { padding: [30, 30], maxZoom: 16 }); else map.setView([28.6692, 77.4538], 12);

      $('p4Map').addEventListener('click', (ev) => {
        const a = ev.target.closest('[data-p4detail]'); if (!a) return;
        ev.preventDefault(); ext.openDetail(Number(a.dataset.p4detail));
      });
    },
  });

  /* ---------- Hotspot validation (back-test) ---------- */
  ext.officerTabs.push({
    id: 'backtest',
    label: 'Hotspot validation',
    async render(body) {
      const draw = async (days) => {
        const r = await api('/api/officer/hotspots/backtest?days=' + days);
        const pct = (v) => (v * 100).toFixed(1) + '%';
        const head = `<div class="row" style="margin-bottom:10px"><b>Do hotspots built from older complaints capture newer ones?</b><div class="grow"></div>
          <label for="p4Days" style="margin:0">Hold out last</label>
          <select id="p4Days" style="width:auto">${[3, 7, 14].map((d) => `<option value="${d}" ${d === days ? 'selected' : ''}>${d} days</option>`).join('')}</select></div>`;
        const note = `<p class="muted small">Method: K-Means is fitted on complaints older than ${days} days only; each newer complaint counts as a <i>hit</i> if it lies within a cluster's radius + ${esc(r.bufferMeters)} m.
          Lift = hit rate ÷ share of the area covered. <b>Only meaningful on real complaint history</b> - on seeded sample data the result is true by construction.</p>`;
        if (r.status !== 'ok') {
          body.innerHTML = head + `<div class="empty">${esc(r.message)}<br><span class="small">train ${esc(r.trainCount)} · test ${esc(r.testCount)}</span></div>` + note;
        } else {
          body.innerHTML = head + `<div class="stats">
            <div class="stat"><b>${pct(r.hitRate)}</b><span>${esc(r.hits)} of ${esc(r.testCount)} new complaints fell in a hotspot</span></div>
            <div class="stat"><b>${pct(r.coveredAreaFraction)}</b><span>of the mapped area is covered by hotspots</span></div>
            <div class="stat"><b>${esc(r.lift)}×</b><span>lift over a random-placement baseline</span></div>
            <div class="stat"><b>${esc(r.k)}</b><span>clusters (k) from ${esc(r.trainCount)} older complaints</span></div></div>` + note;
        }
        $('p4Days').addEventListener('change', (e) => draw(Number(e.target.value)).catch((x) => toast(x.message, true)));
      };
      await draw(7);
    },
  });
})();
```

### `swachhdrishti-backend/src/test/java/com/swachhdrishti/backend/service/HotspotBacktestTest.java` — NEW FILE
```java
package com.swachhdrishti.backend.service;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HotspotBacktestTest {

    private final KMeansService km = new KMeansService();

    private static List<KMeansService.Point> around(double lat, double lng, int n, long seed) {
        Random r = new Random(seed);
        List<KMeansService.Point> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            out.add(new KMeansService.Point(lat + (r.nextDouble() - 0.5) * 0.002, lng + (r.nextDouble() - 0.5) * 0.002));
        }
        return out;
    }

    @Test
    void recurringLocationsGiveHighHitRateAndLift() {
        // Two persistent dump sites ~15 km apart; the "future" complaints appear at the same two sites.
        List<KMeansService.Point> train = new ArrayList<>(around(28.67, 77.45, 20, 1));
        train.addAll(around(28.55, 77.30, 2, 2).subList(0, 2));
        train.addAll(around(28.55, 77.30, 18, 3));
        List<KMeansService.Point> test = new ArrayList<>(around(28.67, 77.45, 8, 4));
        test.addAll(around(28.55, 77.30, 7, 5));

        var r = HotspotBacktest.run(km, train, test, 2, 8, 100);
        assertEquals(15, r.testCount());
        assertEquals(1.0, r.hitRate(), 1e-9);
        assertTrue(r.coveredAreaFraction() < 0.1, "covered=" + r.coveredAreaFraction());
        assertTrue(r.lift() > 10, "lift=" + r.lift());
    }

    @Test
    void newLocationsAreMissed() {
        List<KMeansService.Point> train = new ArrayList<>(around(28.67, 77.45, 20, 1));
        List<KMeansService.Point> test = new ArrayList<>(around(28.50, 77.20, 10, 2));   // ~30 km elsewhere
        var r = HotspotBacktest.run(km, train, test, 1, 8, 100);
        assertEquals(0, r.hits());
        assertEquals(0.0, r.hitRate(), 1e-9);
    }

    @Test
    void autoKWorks() {
        List<KMeansService.Point> train = new ArrayList<>(around(28.67, 77.45, 15, 1));
        train.addAll(around(28.55, 77.30, 15, 2));
        var r = HotspotBacktest.run(km, train, around(28.67, 77.45, 5, 3), 0, 8, 100);
        assertEquals(2, r.k());
    }
}
```

### `swachhdrishti-backend/src/test/java/com/swachhdrishti/backend/service/KMeansPlusPlusTest.java` — NEW FILE
```java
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
```

## How to test this phase

**1. Unit tests** (the original `KMeansServiceTest` must still pass)
```bash
cd swachhdrishti-backend
mvn -q test -Dtest=KMeansServiceTest,KMeansPlusPlusTest,HotspotBacktestTest
```
**2. UI** (start with `SEED_SAMPLE_DATA=true`, ~40 complaints in 5 areas over 20 days)
1. Officer → *Hotspots (K-Means)* → **refresh**. Expected: roughly 5 clusters (k is chosen automatically; check the log line `clustering N complaint(s) with k=… (auto)`).
2. **🗺️ Live map** (needs internet for the Leaflet CDN and tiles): coloured complaint dots, green landfill rings, shaded hotspot circles, chronic zones. Click a dot → *Open details*.
3. **Hotspot validation** → hold out 7 days → shows hit rate, area covered and lift. **On seeded data this is high by construction**; the page says so. Real value appears only with real complaint history.

**3. API**
```bash
curl "$API/officer/hotspots/backtest?days=7" -H "Authorization: Bearer $OFFICER"
```

---


# Phase 5 — Demo kit, evidence tooling, CI

**Goal.** Rehearsable presentation, an automated end-to-end check, a UI regression test, and the script that produces an honest held-out detector score.

**Paper link.** Presentation; §5.4(i); reproducibility.

## Files in this phase

| Action | File |
|---|---|
| CHANGE (apply diff) | `.github/workflows/ci.yml` |
| CHANGE (apply diff) | `README.md` |
| CHANGE (apply diff) | `docker-compose.yml` |
| NEW | `docs/DEMO_RUNBOOK.md` |
| NEW | `ml/evaluate_detector.py` |
| NEW | `scripts/demo_flow.py` |
| NEW | `scripts/portal_smoke/package.json` |
| NEW | `scripts/portal_smoke/smoke.js` |

## Code

### `.github/workflows/ci.yml` — CHANGE (apply this diff; `+` added, `-` removed)
```diff
--- before
+++ after
@@ -17,2 +17,13 @@
         working-directory: swachhdrishti-backend
         run: mvn -B verify
+
+  portal-smoke:
+    runs-on: ubuntu-latest
+    steps:
+      - uses: actions/checkout@v4
+      - uses: actions/setup-node@v4
+        with:
+          node-version: '20'
+      - name: Staff Portal UI test (jsdom, mocked API)
+        working-directory: scripts/portal_smoke
+        run: npm install --no-audit --no-fund && npm test
```

### `README.md` — CHANGE (apply this diff; `+` added, `-` removed)
```diff
--- before
+++ after
@@ -317,5 +317,5 @@
 | `GET` | `/api/zones` | WORKER, OFFICER | Authorised disposal zones |
 | `POST` | `/api/worker/complaints/{id}/assign` | WORKER | Claim a job |
-| `POST` | `/api/worker/verify` | WORKER | `{complaintId, workerLatitude, workerLongitude}` → geofence verdict |
+| `POST` | `/api/worker/verify` | WORKER | `{complaintId, workerLatitude, workerLongitude, accuracyMeters?, mocked?}` → geofence + GPS-plausibility verdict |
 | `GET` | `/api/officer/stats` | OFFICER | Dashboard counters |
 | `GET` | `/api/officer/hotspots` | OFFICER | K-Means clusters + risk level |
@@ -324,4 +324,10 @@
 | `POST` | `/api/officer/repeat-monitor/run` | OFFICER | Run the 72-hour check now |
 | `POST` | `/api/officer/hotspots/refresh` | OFFICER | Recompute hotspots now |
+| `POST` | `/api/officer/complaints/{id}/review` | OFFICER | Confirm (omit `severity`) or adjust the AI severity; original AI value is kept |
+| `POST` | `/api/officer/complaints/{id}/assign` | OFFICER | `{workerId}` dispatch a job to a worker |
+| `GET` | `/api/officer/workers` | OFFICER | Workers and their open load |
+| `GET` | `/api/officer/review-stats` | OFFICER | AI-vs-officer agreement matrix (validates Table 2 thresholds) |
+| `GET` | `/api/officer/hotspots/backtest?days=7` | OFFICER | Hold-out validation of the K-Means hotspots |
+| `GET` | `/api/public/config` | public | Non-sensitive runtime config (demo mode, AI mode, geofence limits) |
 | `GET` | `/actuator/health` | public | Health probe |
 
@@ -422,5 +428,10 @@
 | `SeverityServiceTest` | Severity & SLA tables match the paper exactly |
 | `HaversineServiceTest` | Distances, and the 49 m ✅ / 51 m ❌ geofence boundary |
-| `KMeansServiceTest` | Separation of blobs, every point assigned once, tiny datasets, determinism |
+| `KMeansServiceTest` / `KMeansPlusPlusTest` | Separation of blobs, every point assigned once, tiny datasets, determinism, radius, severity weights, automatic k |
+| `HotspotBacktestTest` | Hold-out hit rate and lift of hotspot clusters |
+| `GpsPlausibilityTest` | Mock flag, coarse fix, missing telemetry, teleport jump, speed limits |
+| `ReviewMetricsTest` | Officer-vs-AI agreement, within-±1, bias, confusion matrix |
+| `DetectionPipelineTest` | Boxes kept in corner format, JSON round-trip, mock consistent with real maths |
+| `GeofenceHardeningIntegrationTest` | Spoofing attempts are rejected **and** logged as suspicious |
 | `BoxGeometryTest` | Overlapping detections are counted once |
 | `RoboflowResponseParsingTest` | Coverage maths, dominant class, confidence filter, fallback |
@@ -437,6 +448,15 @@
 - **Geofence runs on the server**, and rejected attempts are stored as evidence.
 - Auth is self-issued JWT. To move to Firebase Auth later, replace the bodies of `AuthService.register/login`; everything downstream stays unchanged.
-- **Known limitation (from the paper):** a browser can't detect spoofed GPS, so a worker using the web portal could fake coordinates. Planned fix: a native worker app that reads Android's mock-location flag + server-side plausibility checks. Per the paper, the Flutter citizen app reads Android's `isFromMockProvider` flag and rejects simulated coordinates (that app lives outside this repo).
+- **GPS spoofing:** the server rejects mock-flagged, coarse (> 75 m) and physically impossible (> 200 km/h) positions and logs them as *suspicious* (set `GEOFENCE_REQUIRE_TELEMETRY=true` in production). **Known limitation:** a browser cannot read the mock flag and a rooted device can forge any telemetry; closing that fully needs the planned native worker app (Play Integrity). Per the paper, the Flutter citizen app reads Android's `isFromMockProvider` flag and rejects simulated coordinates (that app lives outside this repo).
 - Set `CORS_ORIGINS` to your real front-end URL and keep `SEED_SAMPLE_DATA=false` in production and choose a strong `STAFF_ACCESS_CODE`.
+
+---
+
+## 🎬 Demo & rehearsal
+
+- **Presentation script:** [`docs/DEMO_RUNBOOK.md`](docs/DEMO_RUNBOOK.md) (8-minute flow, one screen per paper gap, viva Q&A).
+- **Scripted end-to-end check against a running server:** `python scripts/demo_flow.py`
+- **Portal UI test (no browser needed):** `cd scripts/portal_smoke && npm install && npm test`
+- **Setup / troubleshooting:** [`docs/SETUP_GUIDE.md`](docs/SETUP_GUIDE.md)
 
 ---
@@ -450,6 +470,10 @@
 | YOLOv11 model (89.54 % mAP@0.5) | ✅ Trained · plug in via Roboflow env vars |
 | Flutter citizen app | ✅ Source complete in `swachhdrishti-app/` (not yet compiled/run on a device – see its README) |
+| Officer review loop (confirm/adjust severity, assign worker) | ✅ Implemented (paper §4.1) |
+| GPS plausibility checks + audit tab | ✅ Implemented (server side) |
+| Annotated detections, live map, hotspot back-test | ✅ Implemented |
+| Held-out detector evaluation | ⏳ Script ready (`ml/evaluate_detector.py`) - needs a new labelled test set |
 | Outdoor geofence field trials | ⏳ Planned |
-| K-Means validation on 30 days of live data | ⏳ Needs live deployment |
+| K-Means validation on 30 days of live data | ⏳ Back-test ready - needs live deployment |
 
 **Roadmap:** hazardous & e-waste classes · native worker app with mock-GPS detection · push notifications (Firebase Cloud Messaging) · multilingual voice complaints · drone imagery for sparse-reporting areas · oversampling for weak classes like 1B · longitudinal field study with a partner municipal body.
```

### `docker-compose.yml` — CHANGE (apply this diff; `+` added, `-` removed)
```diff
--- before
+++ after
@@ -33,5 +33,11 @@
       CORS_ORIGINS: ${CORS_ORIGINS:-*}
       DEMO_MODE: ${DEMO_MODE:-false}
+      SEED_SAMPLE_DATA: ${SEED_SAMPLE_DATA:-false}
+      ROBOFLOW_TIMEOUT_MS: ${ROBOFLOW_TIMEOUT_MS:-3000}
+      GEOFENCE_REQUIRE_TELEMETRY: ${GEOFENCE_REQUIRE_TELEMETRY:-true}
+    volumes:
+      - uploads:/app/uploads      # citizen photos survive container rebuilds
 
 volumes:
   dbdata:
+  uploads:
```

### `docs/DEMO_RUNBOOK.md` — NEW FILE
```markdown
# SwachhDrishti - Presentation Runbook (8 minutes)

## Before you go on stage (5 min)
```powershell
cd swachhdrishti-backend
$env:DEMO_MODE="true"; $env:SEED_SAMPLE_DATA="true"; $env:GEOFENCE_REQUIRE_TELEMETRY="true"
mvn spring-boot:run "-Dspring-boot.run.profiles=h2"
```
1. Open http://localhost:8080 in **two browser windows**: A = Officer, B = Worker (create accounts; staff code `swachh-staff-2026`).
   Create a Citizen account in a private window or on the phone app.
2. Run `python scripts/demo_flow.py` once: every line must say PASS. Then restart the backend for a clean database.
3. Check the header chips: **AI: demo stand-in** (honest label) or **AI: YOLOv11 (live)** if Roboflow is configured.
4. Offline venue? The Live-map tab needs internet for map tiles; everything else works offline. Keep screenshots as a backup.

## The story, mapped to the five gaps in the paper
| # | Minutes | Gap | Do this | Say this |
|---|---|---|---|---|
| 1 | 1.5 | **Severity** | Citizen window: upload a photo (any image) with GPS, submit. Show the annotated photo with boxes, coverage %, severity badge and SLA. | "Not a binary ticket: YOLOv11 measures how much of the frame is garbage; Table 2 turns that into a level and a deadline." |
| 2 | 1 | **Human in the loop** | Officer: Priority queue → **Review** → change severity → *Apply adjustment* → assign worker. Open **Severity validation** tab. | "The model is an initial assessment. Every officer decision is stored next to the AI's value, so we can measure agreement and re-tune the thresholds instead of guessing." |
| 3 | 2 | **Accountability** | Worker: *Assigned to me* → **Mark cleaned**. In the GPS simulator press *150 m outside* (rejected), *Teleport 26 km* (rejected: jump), *Mock-GPS flag* (rejected), then *Inside Sector 12 (~20 m)* (accepted). Officer: **Geofence audit** tab. | "The distance is computed on the server, so the client cannot change it. Accuracy, mock flag and impossible jumps are also checked, and every attempt is audited." |
| 4 | 1 | **Tick-box closure** | Citizen files a new report within 50 m of the cleaned spot. Officer: *Run 72-hour check now*. Show the reopened ticket at the top of the queue and **Chronic zones**. | "If dumping reappears within 72 hours the ticket reopens automatically. It's a signal for an officer to investigate, not proof of fraud." |
| 5 | 1.5 | **Reactive / coverage** | Officer: **Live map** (complaints by severity, green landfill rings, hotspots, chronic zones). Then **Hotspot validation**. | "K-Means finds recurring concentrations. The hold-out test asks whether hotspots built from older complaints capture newer ones. On seeded data that is true by construction; on real data it is the experiment." |

## Be upfront about these (judges respect honesty)
- The offline demo detector is a **stand-in** unless Roboflow is configured; the reported 89.54 % mAP@0.5 comes from the trained model on the 200-image validation set (also used for checkpoint selection, so slightly optimistic). `ml/evaluate_detector.py` produces the held-out number once you have a fresh test set.
- Geofence and repeat-monitor are validated by automated tests and bench scenarios, **not yet by outdoor field trials**.
- A rooted phone can forge any telemetry; the server rules stop the cheap attacks only. Native worker app = future work.
- K-Means predictive value needs ~30 days of real data.

## Likely questions
| Question | Answer |
|---|---|
| Why compute coverage from boxes, not segmentation? | Cost and speed; boxes are what the dataset has. Dense piles can be under-estimated, which is exactly what the officer-agreement matrix measures (bias column). |
| What if the AI is down? | 3 s timeout (configurable), then default type Mixed / severity 3, flagged **needs review**. Submissions are never blocked. Those rows are excluded from agreement statistics. |
| Why must the worker be at the landfill? | Disposal verification: proof that collected waste reached an authorised site, not just that someone visited the pile. |
| How do you stop GPS spoofing? | Server-side distance + accuracy ≤ 75 m + max speed 200 km/h + mock flag; suspicious attempts logged. Remaining gap: rooted devices (needs Play Integrity). |
| Why K-Means? | Simple, explainable, dependency-free; k chosen by silhouette score; clusters measured in metres; risk is severity-weighted. |
| How do you know hotspots are useful? | Back-test: fit on old complaints, count hits among newer ones, compare to area covered (lift). |

## If something breaks live
| Symptom | Fix |
|---|---|
| Simulator not visible | `DEMO_MODE` not set to `true` |
| "Cannot reach the server" | Backend crashed; restart, re-create accounts (H2 is in-memory) |
| Map blank | No internet for tiles; use the Hotspots / Chronic tables |
| Hotspots empty | Need ≥ 5 complaints: start with `SEED_SAMPLE_DATA=true`, then Hotspots tab → refresh |
| Rejected with "accuracy not reported" | Using curl without `accuracyMeters` while `GEOFENCE_REQUIRE_TELEMETRY=true` |
```

### `ml/evaluate_detector.py` — NEW FILE
```python
#!/usr/bin/env python3
"""
Held-out evaluation of the garbage detector - closes paper limitation 5.4-(i): the numbers in
Table 3 were measured on the same 200 images used to pick the best checkpoint.

How to do it properly
  1. Collect 150+ NEW street photos that were never in train/valid (different streets / days / phones).
     Label them in Roboflow with the same 20 classes and export as "YOLOv11" -> you get a `test/` split.
  2. Put best.pt (your epoch-99 weights) and the exported dataset on this machine.
  3. pip install ultralytics
  4. python ml/evaluate_detector.py --weights best.pt --data path/to/data.yaml

Writes ml/eval_report.json and prints a table you can paste into the paper.
"""
import argparse, json
from ultralytics import YOLO

ap = argparse.ArgumentParser()
ap.add_argument("--weights", required=True)
ap.add_argument("--data", required=True, help="data.yaml that has a `test:` entry")
ap.add_argument("--conf", type=float, default=0.495, help="operating threshold used by the backend")
ap.add_argument("--imgsz", type=int, default=640)
args = ap.parse_args()

model = YOLO(args.weights)
# split='test' is the held-out set; the paper's numbers used split='val'.
m = model.val(data=args.data, split="test", imgsz=args.imgsz, conf=args.conf, plots=True)

report = {
    "split": "test",
    "conf_threshold": args.conf,
    "precision": float(m.box.mp),
    "recall": float(m.box.mr),
    "mAP50": float(m.box.map50),
    "mAP50_95": float(m.box.map),
    "per_class_AP50": {model.names[i]: float(v) for i, v in zip(m.box.ap_class_index, m.box.ap50)},
}
json.dump(report, open("ml/eval_report.json", "w"), indent=2)

print(f"\nHELD-OUT TEST  P={report['precision']:.4f}  R={report['recall']:.4f}  mAP@0.5={report['mAP50']:.4f}  mAP@0.5:0.95={report['mAP50_95']:.4f}")
weak = sorted(report["per_class_AP50"].items(), key=lambda kv: kv[1])[:5]
print("Weakest classes (candidates for more data):", ", ".join(f"{k}={v:.2f}" for k, v in weak))
print("Report saved to ml/eval_report.json. Compare with Table 3: a drop of a few points is expected and honest.")
```

### `scripts/demo_flow.py` — NEW FILE
```python
#!/usr/bin/env python3
"""
SwachhDrishti - scripted end-to-end walkthrough of every paper feature against a RUNNING backend.
Standard library only (no pip install).  Use it to rehearse the demo or as a smoke test.

    python scripts/demo_flow.py                       # http://localhost:8080, staff code swachh-staff-2026
    python scripts/demo_flow.py --base http://192.168.1.5:8080 --staff-code mycode

Exit code 0 = every step behaved as the paper claims, 1 = something deviated.
"""
import argparse, json, sys, time, urllib.request, urllib.error

ap = argparse.ArgumentParser()
ap.add_argument("--base", default="http://localhost:8080")
ap.add_argument("--staff-code", default="swachh-staff-2026")
args = ap.parse_args()
BASE = args.base.rstrip("/")
RUN = str(int(time.time()))[-6:]
PASSWORD = "Demo-pass-2026!"
ZONE_LAT, ZONE_LNG = 28.6692, 77.4538          # seeded "Sector 12 Landfill" (radius 50 m)
M = 1 / 111320.0                                # one metre in degrees of latitude
failures = []


def call(method, path, body=None, token=None):
    req = urllib.request.Request(BASE + path, method=method,
                                 data=None if body is None else json.dumps(body).encode(),
                                 headers={"Content-Type": "application/json", **({"Authorization": "Bearer " + token} if token else {})})
    try:
        with urllib.request.urlopen(req, timeout=20) as r:
            raw = r.read().decode()
            return json.loads(raw) if raw else {}
    except urllib.error.HTTPError as e:
        raw = e.read().decode()
        try: data = json.loads(raw)
        except Exception: data = {"message": raw}
        data["_status"] = e.code
        return data


def check(ok, text):
    print(("  PASS  " if ok else "  FAIL  ") + text)
    if not ok: failures.append(text)


def step(n, title): print(f"\n[{n}] {title}")


def signup(role, name):
    email = f"{role.lower()}.{RUN}@demo.example"
    r = call("POST", "/api/auth/register", {"name": name, "email": email, "password": PASSWORD, "role": role,
                                            "accessCode": args.staff_code if role != "CITIZEN" else ""})
    if r.get("_status") and r["_status"] >= 400:
        sys.exit(f"Registration of {role} failed: {r}")
    t = call("POST", "/api/auth/login", {"email": email, "password": PASSWORD})
    return t["token"], {"userId": t["userId"], "name": t.get("name"), "role": t.get("role")}


print(f"SwachhDrishti demo flow against {BASE}")
cfg = call("GET", "/api/public/config")
check(cfg.get("app") == "SwachhDrishti", f"public config reachable (aiMode={cfg.get('aiMode')}, demoMode={cfg.get('demoMode')})")

citizen, _ = signup("CITIZEN", "Demo Citizen")
worker, wu = signup("WORKER", "Demo Worker")
officer, _ = signup("OFFICER", "Demo Officer")

step(1, "Citizen reports garbage -> AI severity (paper 4.1)")
c = call("POST", "/api/complaints", {"photoUrl": f"https://example.com/demo-{RUN}.jpg", "latitude": 28.5000, "longitude": 77.2000}, citizen)
cid = c.get("complaintId")
check(bool(cid), f"complaint #{cid} created: type={c.get('garbageType')} coverage={c.get('boundingBoxAreaPct')}% severity={c.get('severity')} sla={c.get('slaDeadlineHours')}h")
check(c.get("aiSeverity") == c.get("severity"), "original AI severity stored for audit")
check(isinstance(c.get("detections"), list), f"{len(c.get('detections') or [])} detection box(es) returned for the overlay")

step(2, "Officer confirms/adjusts severity and dispatches a worker (paper 4.1)")
new_sev = 5 if c["severity"] < 5 else 4
r = call("POST", f"/api/officer/complaints/{cid}/review", {"severity": new_sev, "note": "demo: pile larger than it looks"}, officer)
check(r.get("severity") == new_sev and r.get("aiSeverity") == c["severity"] and r.get("reviewed"), f"adjusted {c['severity']} -> {new_sev}; AI value preserved")
r = call("POST", f"/api/officer/complaints/{cid}/assign", {"workerId": wu.get("userId")}, officer)
check(r.get("status") == "ASSIGNED", "assigned to the worker")
st = call("GET", "/api/officer/review-stats", None, officer)
check(st.get("reviewed", 0) >= 1, f"agreement stats: reviewed={st.get('reviewed')} agreement={st.get('agreementRate')}")

step(3, "Worker tries to mark cleaned: the geofence and plausibility rules fire (paper 4.2)")
def verify(lat, lng, **extra):
    return call("POST", "/api/worker/verify", {"complaintId": cid, "workerLatitude": lat, "workerLongitude": lng, **extra}, worker)
r = verify(ZONE_LAT + 150 * M, ZONE_LNG, accuracyMeters=5)
check(r.get("verified") is False and "far" in r.get("message", "").lower(), f"150 m outside -> rejected ({r.get('distanceMeters')} m)")
r = verify(28.6139, 77.2090, accuracyMeters=5)
check(r.get("verified") is False and "jump" in r.get("message", "").lower(), "teleport 26 km -> rejected as implausible jump")
r = verify(ZONE_LAT + 10 * M, ZONE_LNG, accuracyMeters=5, mocked=True)
check(r.get("verified") is False and "mock" in r.get("message", "").lower(), "mock-location flag -> rejected")
r = verify(ZONE_LAT + 10 * M, ZONE_LNG, accuracyMeters=300)
check(r.get("verified") is False and "accuracy" in r.get("message", "").lower(), "coarse GPS fix (+-300 m) -> rejected")
r = verify(ZONE_LAT + 20 * M, ZONE_LNG, accuracyMeters=6)
check(r.get("verified") is True, f"20 m inside the landfill zone, good fix -> ACCEPTED ({r.get('zoneName')})")
logs = call("GET", "/api/officer/disposal-logs", None, officer)
mine = [l for l in logs if l.get("complaintId") == cid]
check(len(mine) == 5 and sum(1 for l in mine if l.get("suspicious")) >= 2, f"{len(mine)} attempts audited, {sum(1 for l in mine if l.get('suspicious'))} flagged suspicious")

step(4, "Repeat complaint within 50 m of the closed ticket -> 72-hour trap (paper 4.3)")
call("POST", "/api/complaints", {"photoUrl": f"https://example.com/demo-repeat-{RUN}.jpg", "latitude": 28.5000 + 20 * M, "longitude": 77.2000}, citizen)
r = call("POST", "/api/officer/repeat-monitor/run", None, officer)
check(r.get("ticketsReopened", 0) >= 1, f"monitor run: {r}")
after = call("GET", f"/api/complaints/{cid}", None, officer)
check(after.get("status") == "REOPENED", f"original ticket #{cid} is now {after.get('status')} and flagged for review")

step(5, "K-Means hotspots + hold-out validation (paper 4.4 / 5.3)")
r = call("POST", "/api/officer/hotspots/refresh", None, officer)
print(f"  info  clusters written: {r.get('clustersWritten')} (0 is normal until >= 5 complaints exist; start with SEED_SAMPLE_DATA=true)")
b = call("GET", "/api/officer/hotspots/backtest?days=7", None, officer)
print(f"  info  backtest: {json.dumps({k: b.get(k) for k in ('status', 'trainCount', 'testCount', 'hitRate', 'coveredAreaFraction', 'lift', 'message') if k in b})}")
check(b.get("status") in ("ok", "insufficient_data"), "backtest endpoint answers")

step(6, "Officer dashboard counters")
s = call("GET", "/api/officer/stats", None, officer)
print("  info ", {k: s.get(k) for k in ("total", "pending", "assigned", "cleaned", "reopened", "chronicZones", "rejectedCleanupAttempts", "suspiciousCleanupAttempts")})

print("\n" + ("ALL STEPS BEHAVED AS EXPECTED." if not failures else f"{len(failures)} STEP(S) DEVIATED:\n - " + "\n - ".join(failures)))
sys.exit(1 if failures else 0)
```

### `scripts/portal_smoke/package.json` — NEW FILE
```json
{ "name": "portal-smoke", "private": true, "version": "1.0.0", "scripts": { "test": "node smoke.js" }, "devDependencies": { "jsdom": "^25.0.0" } }
```

### `scripts/portal_smoke/smoke.js` — NEW FILE
```javascript
const { JSDOM, VirtualConsole } = require('jsdom');
const http = require('http'), fs = require('fs'), path = require('path');
const STATIC = path.resolve(__dirname, '../../swachhdrishti-backend/src/main/resources/static');
const server = http.createServer((req, res) => {
  const f = path.join(STATIC, req.url === '/' ? 'index.html' : req.url.split('?')[0]);
  if (!f.startsWith(STATIC) || !fs.existsSync(f)) { res.statusCode = 404; return res.end(); }
  res.setHeader('Content-Type', f.endsWith('.js') ? 'text/javascript' : 'text/html'); res.end(fs.readFileSync(f));
});
const PORT = 8765;
const sleep = (ms) => new Promise(r => setTimeout(r, ms));
const C1 = { complaintId: 1, photoUrl: 'http://127.0.0.1:1/x.jpg', latitude: 28.67, longitude: 77.45, garbageType: 'Plastic', severity: 3, aiSeverity: 2,
  boundingBoxAreaPct: 22, status: 'PENDING', needsReview: false, reviewed: false, slaDeadlineHours: 12, slaDueAt: new Date(Date.now()+3600e3).toISOString(),
  createdAt: new Date().toISOString(), imageWidth: 640, imageHeight: 480,
  detections: [{label:'Plastic',confidence:0.91,x1:100,y1:80,x2:300,y2:240},{label:'Organic',confidence:0.6,x1:10,y1:10,x2:60,y2:50}] };
const calls = [];
function route(url, opts) {
  const m = (opts && opts.method) || 'GET'; const p = url.replace(/^https?:\/\/[^/]+/, '');
  calls.push(m + ' ' + p);
  if (p.startsWith('/api/public/config')) return { demoMode: true, aiMode: 'mock', geofenceMaxAccuracyMeters: 75, geofenceMaxSpeedKmh: 200 };
  if (p === '/api/complaints') return [Object.assign({}, C1, globalThis.WORKER_MODE ? { status: 'ASSIGNED', assignedWorkerId: 2 } : {})];
  if (/^\/api\/complaints\/\d+$/.test(p)) return C1;
  if (p === '/api/officer/stats') return { total: 1, pending: 1 };
  if (p === '/api/officer/hotspots') return [{latitude:28.67,longitude:77.45,complaintCount:12,riskLevel:'HIGH',radiusMeters:120,avgSeverity:3.2,generatedAt:new Date().toISOString()}];
  if (p === '/api/officer/chronic-zones') return [];
  if (p === '/api/officer/disposal-logs') return [{disposalId:1,complaintId:1,workerId:2,workerName:'W',authorised:false,suspicious:true,rejectReason:'implausible position jump: 26.0 km in 10 s',distanceMeters:26000,zoneName:'Sector 12',accuracyMeters:5,disposedAt:new Date().toISOString()}];
  if (p === '/api/officer/workers') return [{userId:2,name:'Ravi',email:'r@x',assignedOpen:1}];
  if (p === '/api/officer/review-stats') return {reviewed:4,confirmed:3,adjusted:1,agreementRate:0.75,withinOneRate:1,meanAbsError:0.25,bias:0.25,matrix:[[0,0,0,0,0],[0,2,1,0,0],[0,0,1,0,0],[0,0,0,0,0],[0,0,0,0,0]],fallbackReviewed:0,awaitingReview:0};
  if (p.startsWith('/api/officer/hotspots/backtest')) return {status:'ok',holdoutDays:7,trainCount:30,testCount:10,bufferMeters:100,clusters:4,k:4,hits:8,hitRate:0.8,coveredAreaFraction:0.1,lift:8};
  if (p === '/api/zones') return [{zoneId:1,zoneName:'Sector 12 Landfill',latitude:28.6692,longitude:77.4538,radiusMeters:50}];
  if (p.includes('/review') || p.includes('/assign')) return C1;
  if (p.startsWith('/api/worker/verify')) return {verified:false,distanceMeters:150,zoneName:'Sector 12 Landfill',message:'Too far'};
  return {};
}
async function boot(role) {
  const vc = new VirtualConsole(); vc.on('jsdomError', e => { if (!/leaflet/i.test(String(e.message))) console.log('JSDOMERR', String(e.message).slice(0,300)); }); const dom = await JSDOM.fromURL('http://127.0.0.1:8765/index.html', { virtualConsole: vc, runScripts: 'dangerously', resources: 'usable', pretendToBeVisual: true,
    beforeParse(w) {
      w.sessionStorage.setItem('sd.session', JSON.stringify({ token: 't', user: { userId: role==='OFFICER'?9:2, name: 'Test', email: 't@x', role } }));
      w.fetch = async (u, o) => ({ ok: true, status: 200, json: async () => route(String(u), o), text: async () => '' });
      w.scrollTo = () => {}; w.HTMLElement.prototype.scrollIntoView = () => {};
      w.addEventListener('error', e => { console.log('PAGE ERROR:', e.message); process.exitCode = 1; });
    } });
  await sleep(1500); return dom;
}
const ok = (c, m) => { console.log((c ? 'PASS ' : 'FAIL ') + m); if (!c) process.exitCode = 1; };
(async () => {
  await new Promise((r) => server.listen(PORT, r));
  let dom = await boot('OFFICER'); let w = dom.window, d = w.document;
  ok(d.querySelector('#officerTabs [data-t="map"]') && d.querySelector('#officerTabs [data-t="agreement"]') && d.querySelector('#officerTabs [data-t="geoaudit"]') && d.querySelector('#officerTabs [data-t="backtest"]'), 'plug-in tabs are added to officer view');
  ok(/demo stand-in/.test(d.body.textContent) && /DEMO MODE/.test(d.body.textContent), 'header chips show AI mode + demo mode');
  const tab = async (t) => { d.querySelector(`#officerTabs [data-t="${t}"]`).click(); await sleep(400); return d.getElementById('officerBody').textContent; };
  let t = await tab('agreement'); ok(/75%/.test(t) && /Within ±1/.test(t), 'Severity validation tab renders stats');
  t = await tab('geoaudit'); ok(/suspicious/.test(t) && /implausible/.test(t), 'Geofence audit tab shows suspicious attempt');
  t = await tab('backtest'); ok(/8(\.0)?×/.test(t) && /80\.0%/.test(t), 'Hotspot validation tab renders lift/hit rate');
  t = await tab('map'); ok(/Loading map|offline|Could not load/.test(t) || d.getElementById('p4Map'), 'Map tab degrades gracefully without Leaflet CDN (sandbox offline)');
  await tab('queue');
  const btn = d.querySelector('button[data-action="detail"]'); ok(!!btn, 'queue has Review/Details buttons');
  btn.click(); await sleep(500);
  const modal = d.getElementById('sdModal');
  ok(!!modal, 'detail modal opens');
  ok(modal.querySelectorAll('.sdbox').length === 2, 'modal draws 2 detection boxes');
  ok(/left:15\.6/.test(modal.querySelector('.sdbox').getAttribute('style')), 'box position is % of image (100/640 = 15.6%)');
  ok(!!modal.querySelector('#p2Save') && !!modal.querySelector('#p2Assign'), 'officer sees review + assign controls');
  modal.querySelector('#p2Sev').value = '4'; modal.querySelector('#p2Sev').dispatchEvent(new w.Event('change'));
  ok(modal.querySelector('#p2Save').textContent === 'Apply adjustment', 'button label switches to Apply adjustment');
  modal.querySelector('#p2Save').click(); await sleep(400);
  ok(calls.some(c => c.startsWith('POST /api/officer/complaints/1/review')), 'review POST sent');
  modal.querySelector('[data-sd-close]') && d.querySelector('[data-sd-close]').click(); await sleep(100);
  ok(!d.getElementById('sdModal'), 'modal closes');
  dom.window.close();

  globalThis.WORKER_MODE = true; dom = await boot('WORKER'); w = dom.window; d = w.document;
  d.querySelector('[data-action="wFilter"][data-f="mine"]').click(); await sleep(100);
  const wb = d.querySelector('button[data-action="openVerify"]'); ok(!!wb, 'worker queue shows a Mark-cleaned button');
  wb.click(); await sleep(300);
  const sims = [...d.querySelectorAll('[data-p3sim]')]; ok(sims.length >= 5, 'GPS simulator shown in demo mode (' + sims.length + ' buttons)');
  ok(/accuracy ≤ 75 m/.test(d.getElementById('verifyPanel').textContent), 'rule summary shown');
  const bodies = []; const orig = w.fetch; w.fetch = async (u, o) => { if (String(u).includes('/api/worker/verify')) bodies.push(JSON.parse(o.body)); return orig(u, o); };
  sims.find(b => /150 m outside/.test(b.textContent)).click(); await sleep(300);
  sims.find(b => /Mock-GPS/.test(b.textContent)).click(); await sleep(300);
  ok(bodies.length === 2 && bodies[0].accuracyMeters === 6 && bodies[1].mocked === true, 'simulator sends accuracy + mocked telemetry: ' + JSON.stringify(bodies.map(b => ({a:b.accuracyMeters,m:b.mocked}))));
  const off = (bodies[0].workerLatitude - 28.6692) * 111320; ok(Math.abs(off - 150) < 1, '150 m button really is 150 m north of the zone (' + off.toFixed(1) + ' m)');
  dom.window.close();
  server.close();
})();
```

## How to test this phase

**1. End-to-end API walkthrough** (backend running with `DEMO_MODE=true SEED_SAMPLE_DATA=true GEOFENCE_REQUIRE_TELEMETRY=true`)
```bash
python scripts/demo_flow.py
```
Expected: every line `PASS`, final line `ALL STEPS BEHAVED AS EXPECTED.` It registers 3 users, files a report, adjusts + assigns it, fires all five GPS cases, triggers the 72-hour trap, then refreshes hotspots and runs the back-test.

**2. Portal UI test** (no browser needed)
```bash
cd scripts/portal_smoke
npm install
npm test
```
Expected: 19 `PASS` lines.

**3. Held-out detector evaluation** (when you have a fresh labelled test set; see the script header)
```bash
pip install ultralytics
python ml/evaluate_detector.py --weights best.pt --data path/to/data.yaml
```
**4. Rehearse** with `docs/DEMO_RUNBOOK.md`.

---


# Appendix A — Flutter app
No change is required: the new JSON fields are additive and the app ignores unknown fields. To run it against your PC, set the server URL to `http://<PC-LAN-IP>:8080` (see `swachhdrishti-app/README.md`) and allow port 8080 in the Windows firewall. The app already reads Android's `isMocked` flag, as the paper states.

# Appendix B — Deliberately not done (and why)
| Item | Why |
|---|---|
| Firebase Cloud Storage for photos | Needs your Firebase project/credentials. Fix the paper wording or implement later (see warning in §0). |
| Push notifications (FCM) | Paper itself lists as planned. |
| Readable names for TACO class codes | The paper does not define the 20 codes; supply a mapping from your dataset. |
| A 9th "audit events" table | Would contradict the paper's 8-table schema; the audit data fits in the existing tables via new columns. |
| Native worker app | Future work in the paper; the only complete answer to rooted-device spoofing. |

# Appendix C — Git hygiene
Commit after each phase: `git add -A && git commit -m "Phase N: ..."`. Never commit `.env`, API keys or `uploads/` (already git-ignored).
