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
