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
