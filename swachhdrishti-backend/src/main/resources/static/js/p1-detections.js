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

  /* ---------- header chip: shown only when the real model is running ---------- */
  ext.onConfig.push((cfg) => {
    const bar = document.querySelector('header .bar'), anchor = $('userChip');
    if (!bar || !anchor || cfg.aiMode !== 'live') return;
    const s = document.createElement('span');
    s.className = 'chip'; s.textContent = 'AI: YOLOv11';
    s.title = 'Photos are analysed by the hosted YOLOv11 model.';
    bar.insertBefore(s, anchor);
  });
})();
