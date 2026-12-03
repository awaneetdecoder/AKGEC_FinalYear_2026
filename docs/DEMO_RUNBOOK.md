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
