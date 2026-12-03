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
