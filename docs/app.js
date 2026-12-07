'use strict';

// Default form: "Ongrid Power Plant Check List & Application Form" (Location = short answer field).
const DEFAULTS = {
  formId: '1FAIpQLSeBAivc92w3GROeE36EfQ_HWClJNjLfBdiaqvxyBQ3re77JAw',
  entry: '1670013042',
  format: 'comma',
  acc: 50,
  view: 'embed',
};
// Former defaults: phones that saved one of these move to the current default form.
const OLD_FORMS = ['1FAIpQLSf1SuQrBaMI6SsSeTmxWNVc8adsWaunbR7MnLCNaCQFIE6I9g'];
const KEY = 'gpsform.cfg';
const WAIT_MS = 20000; // after this, offer the best fix even if not accurate enough

const $ = (id) => document.getElementById(id);
let cfg = loadCfg();
let watchId = null, best = null, waitTimer = null, confirmRefresh = false, formShown = false;

function loadCfg() {
  try {
    const saved = JSON.parse(localStorage.getItem(KEY) || '{}');
    if (OLD_FORMS.includes(saved.formId)) { delete saved.formId; delete saved.entry; }
    return { ...DEFAULTS, ...saved };
  }
  catch { return { ...DEFAULTS }; }
}
function saveCfg(c) { cfg = c; localStorage.setItem(KEY, JSON.stringify(c)); }

// Reads form id + location entry from a Google Forms link.
// The entry is the one whose value is "X" (pre-filled link), or the only entry present.
function parseLink(text) {
  const s = (text || '').trim();
  const m = s.match(/forms\/d\/e\/([\w-]+)/);
  if (!m) return null;
  let entry = '';
  try {
    const entries = [...new URL(s).searchParams].filter(([k]) => /^entry\.\d+$/.test(k));
    const marked = entries.find(([, v]) => v.trim().toLowerCase() === 'x');
    const pick = marked || (entries.length === 1 ? entries[0] : null);
    if (pick) entry = pick[0].slice(6);
  } catch { /* not a full URL; form id is enough */ }
  return { formId: m[1], entry };
}

function formatLoc(p) {
  const lat = p.coords.latitude.toFixed(6), lng = p.coords.longitude.toFixed(6);
  switch (cfg.format) {
    case 'commaspace': return `${lat}, ${lng}`;
    case 'maps': return `https://maps.google.com/?q=${lat},${lng}`;
    case 'full': return `${lat}, ${lng} (±${Math.round(p.coords.accuracy)} m)`;
    default: return `${lat},${lng}`;
  }
}

function formUrl(value, embedded) {
  const u = new URL(`https://docs.google.com/forms/d/e/${cfg.formId}/viewform`);
  if (embedded) u.searchParams.set('embedded', 'true');
  u.searchParams.set('usp', 'pp_url');
  if (value != null) u.searchParams.set(`entry.${cfg.entry}`, value);
  return u.toString();
}

// ---------- location ----------
function setStatus(text, cls = '') { const el = $('locStatus'); el.textContent = text; el.className = 'status ' + cls; }
function showFix(p) {
  const c = p.coords;
  $('locCoords').innerHTML = `${c.latitude.toFixed(6)}, ${c.longitude.toFixed(6)} <small>±${Math.round(c.accuracy)} m</small>`;
}

function stopWatch() {
  if (watchId != null) navigator.geolocation.clearWatch(watchId);
  watchId = null; clearTimeout(waitTimer);
}

function startLocate() {
  if (formShown && !confirmRefresh) {
    confirmRefresh = true;
    setStatus('Answers typed in the form will be cleared. Tap again to get a new location.', 'warn');
    $('btnLocate').textContent = '⚠ Tap again to refresh';
    return;
  }
  confirmRefresh = false;
  if (!cfg.entry) { openSettings('Set the location field first.'); return; }
  if (!('geolocation' in navigator)) { setStatus('This browser has no GPS support.', 'err'); return; }
  if (!window.isSecureContext) { setStatus('Location needs HTTPS. Open the app from its https:// address.', 'err'); return; }

  stopWatch(); best = null;
  $('btnUse').hidden = true;
  $('btnLocate').disabled = true;
  $('btnLocate').textContent = '📍 Locating…';
  $('locCoords').textContent = '';
  setStatus(`Waiting for GPS (need ±${cfg.acc} m)…`);

  watchId = navigator.geolocation.watchPosition(onFix, onErr,
    { enableHighAccuracy: true, maximumAge: 0, timeout: 60000 });
  waitTimer = setTimeout(() => {
    if (best) {
      setStatus(`Accuracy is ±${Math.round(best.coords.accuracy)} m so far. Use it, or keep waiting (moving into the open helps).`, 'warn');
      $('btnUse').hidden = false;
    }
  }, WAIT_MS);
}

function onFix(p) {
  if (!best || p.coords.accuracy <= best.coords.accuracy) best = p;
  showFix(best);
  if (best.coords.accuracy <= cfg.acc) useFix(best);
  else if ($('btnUse').hidden) setStatus(`Improving accuracy… ±${Math.round(best.coords.accuracy)} m (need ±${cfg.acc} m)`);
}

function onErr(e) {
  if (e.code === e.TIMEOUT && best) return; // keep the best we have
  stopWatch();
  $('btnLocate').disabled = false;
  $('btnLocate').textContent = '📍 Try again';
  const msg = {
    1: DENIED_HELP,
    2: 'Phone location seems to be off. Turn it on: swipe down from the top of the screen → tap Location (or Settings → Location → On, with Google Location Accuracy on). Then tap “Try again”.',
    3: 'GPS timed out. Move into the open and try again.',
  }[e.code] || ('Location error: ' + e.message);
  setStatus(msg, 'err');
}

function useFix(p) {
  stopWatch();
  showFix(p);
  const value = formatLoc(p);
  setStatus(`Location added to the form (±${Math.round(p.coords.accuracy)} m).`, 'ok');
  $('btnUse').hidden = true;
  $('btnLocate').disabled = false;
  $('btnLocate').textContent = '🔄 New entry / refresh location';
  $('btnOpen').href = formUrl(value, false);
  if (cfg.view === 'page') { formShown = false; location.href = formUrl(value, false); return; }
  $('btnOpen').hidden = false;
  $('openHint').hidden = false;
  $('form').src = formUrl(value, true);
  $('formWrap').hidden = false;
  $('loc').classList.add('compact');
  formShown = true;
}

// ---------- settings ----------
function openSettings(msg) {
  $('cfgLink').value = '';
  $('cfgEntry').value = cfg.entry;
  $('cfgFormat').value = cfg.format;
  $('cfgAcc').value = cfg.acc;
  $('cfgView').value = cfg.view;
  $('cfgMsg').textContent = msg || `Current form: …${cfg.formId.slice(-10)}`;
  $('cfgMsg').className = 'msg' + (msg ? ' err' : '');
  $('settings').hidden = false;
}

$('cfgLink').addEventListener('input', () => {
  const r = parseLink($('cfgLink').value);
  const m = $('cfgMsg');
  if (!$('cfgLink').value.trim()) { m.textContent = ''; return; }
  if (!r) { m.textContent = 'That is not a Google Forms link (needs …/forms/d/e/…).'; m.className = 'msg err'; return; }
  if (r.entry) { $('cfgEntry').value = r.entry; m.textContent = `Found form and location field entry.${r.entry}.`; m.className = 'msg ok'; }
  else { m.textContent = 'Form found, but no field marked X. Use the pre-filled link, or type the field ID.'; m.className = 'msg err'; }
});

$('btnSave').addEventListener('click', () => {
  const r = $('cfgLink').value.trim() ? parseLink($('cfgLink').value) : { formId: cfg.formId };
  const entry = $('cfgEntry').value.trim().replace(/^entry\./, '');
  if (!r) { $('cfgMsg').textContent = 'Fix the link first.'; $('cfgMsg').className = 'msg err'; return; }
  if (!/^\d+$/.test(entry)) { $('cfgMsg').textContent = 'Location field ID must be a number.'; $('cfgMsg').className = 'msg err'; return; }
  const acc = Math.min(1000, Math.max(5, parseInt($('cfgAcc').value, 10) || DEFAULTS.acc));
  saveCfg({ formId: r.formId, entry, format: $('cfgFormat').value, acc, view: $('cfgView').value });
  $('settings').hidden = true;
});

$('btnShare').addEventListener('click', async () => {
  const link = new URL(location.pathname, location.origin);
  link.searchParams.set('form', formUrl('X', false));
  link.searchParams.set('fmt', cfg.format);
  link.searchParams.set('acc', cfg.acc);
  link.searchParams.set('view', cfg.view);
  try { await navigator.clipboard.writeText(link.toString()); $('cfgMsg').textContent = 'Setup link copied. Opening it on another phone sets up the same form.'; $('cfgMsg').className = 'msg ok'; }
  catch { $('cfgMsg').textContent = link.toString(); $('cfgMsg').className = 'msg'; }
});

$('btnCancel').addEventListener('click', () => { $('settings').hidden = true; });
$('btnSettings').addEventListener('click', () => { $('settings').hidden ? openSettings() : ($('settings').hidden = true); });
$('btnLocate').addEventListener('click', startLocate);
$('btnUse').addEventListener('click', () => best && useFix(best));

// ---------- setup from link (?form=<pre-filled link>&fmt=&acc=) ----------
(function applyUrlConfig() {
  const q = new URLSearchParams(location.search);
  if (!q.has('form')) return;
  const r = parseLink(q.get('form'));
  if (r && r.entry) {
    const fmt = ['comma', 'commaspace', 'maps', 'full'].includes(q.get('fmt')) ? q.get('fmt') : cfg.format;
    const acc = parseInt(q.get('acc'), 10);
    const view = ['embed', 'page'].includes(q.get('view')) ? q.get('view') : cfg.view;
    saveCfg({ formId: r.formId, entry: r.entry, format: fmt, acc: acc >= 5 && acc <= 1000 ? acc : cfg.acc, view });
    setStatus('Form set up from link. Tap “Get location” to start.', 'ok');
  }
  history.replaceState(null, '', location.pathname);
})();

// ---------- permission state: explain before the browser asks; auto-start when already allowed ----------
const DENIED_HELP = 'Location is blocked for this app. To allow it:\n' +
  '• Android Chrome: tap the icon left of the address (or ⋮ → ⓘ App info for the installed app) → Permissions → Location → Allow.\n' +
  '• iPhone: Settings → Privacy & Security → Location Services → on, then Safari Websites → While Using.\n' +
  'Then tap “Try again”.';
(async function checkPermission() {
  if (!navigator.permissions || !window.isSecureContext) return;
  try {
    const st = await navigator.permissions.query({ name: 'geolocation' });
    const show = () => {
      if (formShown || watchId != null) return;
      if (st.state === 'granted') startLocate();
      else if (st.state === 'prompt') setStatus('Tap “Get location”. Your browser will ask to allow location: tap Allow. Also make sure Location/GPS is turned on in the phone.');
      else { setStatus(DENIED_HELP, 'err'); $('btnLocate').textContent = '📍 Try again'; }
    };
    show();
    st.onchange = show; // e.g. user allows it in site settings and comes back
  } catch { /* permissions API not supported: the browser asks on first use */ }
})();

if ('serviceWorker' in navigator) navigator.serviceWorker.register('sw.js').catch(() => {});
