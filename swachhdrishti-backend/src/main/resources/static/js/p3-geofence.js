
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
      wrap.innerHTML = `<h3>🧪 Location test panel</h3>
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
