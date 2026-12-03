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
