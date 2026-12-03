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
