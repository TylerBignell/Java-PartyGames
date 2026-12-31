// Copyright (c) 2026 Tyler Bignell
// Licensed under the MIT License - see LICENSE file for details

// MAP QUIZ: the game's screens on the phone, and the big map screen for the TV.
// The shared page (platform/web/index.html) loads this file. It handles joining, the top
// bar, instructions, loading screens and the timer, and gives us helpers like post, action,
// card, esc, ranked, who and icon, plus the building blocks (countdownBar,
// wheelTransition...). The map is updated in place (GAME.patch), so typing and zooming
// aren't interrupted every time someone finds a country.

GAME = {
  view: mapQuizView,
  patch: mapQuizPatch,
  screen: mapQuizScreen,
  patchScreen: screenPatch,
  tvPlayers: mapQuizTvPlayers,
  subtitle: mapLine,
  // the game's timer: starts by itself when the map appears, and can't be stopped
  timer: s => s.state === 'PLAY' && !s.startsIn
    ? { seconds: s.minutes * 60, left: s.timeLeft, zero: false, fixed: true } : null,
  transition: mapQuizTransition,
  help: mapQuizHelp,
  onUpdate(o, s) {
    if (o.state !== s.state) closeAsk('end-game');
    if (s.endsIn !== undefined && o.endsIn === undefined) {
      setTimeout(() => window.scrollTo({ top: 0, behavior: 'smooth' }), 50);
    }
  }
};

const MAP_KEYS = ['world', 'americas', 'europe', 'asia', 'africa', 'us'];
const MAP_NAMES = { world: 'Whole world', americas: 'The Americas', europe: 'Europe', asia: 'Asia & Oceania',
                    africa: 'Africa', us: 'United States', random: 'Random' };
const UNCLAIMED = '#2a2f3a';  // a place nobody has found yet
const BACKGROUND = '#1b1e25'; // land that isn't part of this map's game
const MISSED = '#000000';     // the final map: nobody found it
const NOT_ASKED = '#59606e';  // the final map, Clue Game: it never came up

/// THE LOBBY'S SETTINGS ==============================================================
// Kept on this phone while the lobby redraws; sent with Play.
let setMinutes = '';         // blank = 5
let setTeams = 0;            // 0 = solo
let setMap = 'world';
let setArea = false;
let minutesNote = '';
let minutesRounded = null;   // like Headbands: digits typed after a rounded-off decimal are ignored

// The Timer box: 1-15 whole minutes. Too big is lowered as you type, decimals are rounded
// down as you type, and too small is fixed when you leave the box. A note says what changed.
function fixMinutes(done) {
  const box = document.getElementById('minutes');
  if (!box) return setMinutes === '' ? 5 : Number(setMinutes);
  if (minutesRounded !== null) {
    const v = box.value.trim();
    if (!done && v.length > minutesRounded.length && v.startsWith(minutesRounded) && /^\d+$/.test(v)) {
      box.value = minutesRounded;
    } else if (done || v !== minutesRounded) {
      minutesRounded = null;
    }
  }
  let note = '';
  let typed = box.value.trim();
  if (typed !== '') {
    let n = Number(typed);
    if (!(n > 0)) {
      if (done) { box.value = ''; typed = ''; }
    } else {
      if (n !== Math.floor(n) && (done || n >= 1)) {
        n = Math.floor(n) || 1;
        box.value = n;
        if (!done) minutesRounded = String(n);
      }
      if (n > 15) { n = 15; box.value = 15; note = 'Timer set to 15 minutes (the most allowed).'; }
      else if (done && n < 1) { n = 1; box.value = 1; note = 'Timer set to 1 minute (the least allowed).'; }
    }
  }
  setMinutes = box.value.trim();
  if (note || !done) showMinutesNote(note);
  return setMinutes === '' ? 5 : Number(setMinutes);
}

function showMinutesNote(text) {
  minutesNote = text;
  const el = document.getElementById('minutes-note');
  if (!el) return;
  el.textContent = text;
  el.hidden = !text;
}

function pickTeams(v) { setTeams = Number(v); render(); }
function pickMap(v) { setMap = v; }
function pickScore(v) { setArea = v === 'area'; }

function play(clue) {
  const minutes = fixMinutes(true);
  minutesNote = '';
  action(() => post(`/start?mode=${clue ? 'clue' : 'classic'}&map=${setMap}&minutes=${minutes}`
                    + `&teams=${setTeams}&score=${setArea ? 'area' : 'countries'}`));
}

/// TYPING A PLACE ======================================================================
let feedback = null;   // { k, t }: the line under the box (kept while the screen updates)
let feedbackTimer = null;
let sending = false;

async function sendGuess() {
  const box = document.getElementById('guess');
  if (!box) return;
  const typed = box.value.trim();
  if (!typed || sending) return;
  sending = true;
  try {
    const res = await post('/guess', typed);
    const r = await res.json();
    showFeedback(r);
    if (r.k === 'new' || r.k === 'mine' || r.k === 'taken' || r.k === 'info') box.value = '';
  } catch (e) {
    showFeedback({ k: 'wrong', t: e.message });
  }
  sending = false;
  box.focus();
  poll(true);
}

// green ✓ a new place, orange someone else's (or not counted), grey already yours, red wrong
function showFeedback(r) {
  feedback = r;
  clearTimeout(feedbackTimer);
  feedbackTimer = setTimeout(() => { feedback = null; drawFeedback(); }, r.k === 'new' ? 2500 : 3500);
  drawFeedback();
  const box = document.getElementById('guess');
  if (box && r.k === 'wrong') {
    box.classList.remove('shake');
    void box.offsetWidth;
    box.classList.add('shake');
  }
}

function drawFeedback() {
  const el = document.getElementById('feedback');
  if (!el) return;
  if (!feedback) { el.className = 'feedback'; el.textContent = ''; return; }
  el.className = 'feedback show ' + feedback.k;
  el.textContent = (feedback.k === 'new' ? '✓ ' : feedback.k === 'wrong' ? '✕ ' : '') + feedback.t;
}

function toggleReady(on) { action(() => post('/ready?on=' + on)); }
function toggleSkip(on) { action(() => post('/skip?on=' + on)); }
function pickTeam(t) { action(() => post('/team?t=' + t)); }
function shuffleTeams() { action(() => post('/shuffle')); }
function sameTeams() { action(() => post('/same')); }
function startTeams() { action(() => post('/go')); }
function teamsBack() { action(() => post('/back')); }
function backToLobby() { action(() => post('/lobby')); }

/// THE MAP ============================================================================
// Map files are downloaded once (and kept by the browser): map-world.json and so on.
const maps = {};       // key -> { w, h, shapes, markers, active (Set) } once loaded
const mapLoading = {};

function loadMap(key, then) {
  if (maps[key]) return true;
  if (!mapLoading[key]) {
    mapLoading[key] = fetch(BASE + '/game/map-' + key + '.json').then(r => r.json()).then(m => {
      m.active = new Set(m.active);
      maps[key] = m;
      if (then) then();
      else render();
    }).catch(() => { delete mapLoading[key]; });
  }
  return false;
}

// The map as SVG: every shape, with tiny places as circles on top
function mapSvg(key, cls) {
  const m = maps[key];
  const shapes = m.shapes.map(sh =>
    `<path data-c="${sh.c}" class="${m.active.has(sh.c) ? 'on' : 'bg'}" d="${sh.d}"/>`).join('');
  const dots = m.markers.filter(k => m.active.has(k.c)).map(k =>
    `<circle data-c="${k.c}" class="dot on" cx="${k.x}" cy="${k.y}" r="${key === 'world' ? 3.2 : 4.5}"/>`).join('');
  return `<svg class="mq-map ${cls || ''}" viewBox="0 0 ${m.w} ${m.h}" xmlns="http://www.w3.org/2000/svg"
              preserveAspectRatio="xMidYMid meet"><g class="shapes">${shapes}</g><g class="dots">${dots}</g>
              <g class="ripples"></g></svg>`;
}

// What colour every place should be now
function fillsFor(s) {
  const fills = {};
  const m = maps[s.map];
  if (!m) return fills;
  const claimed = {};
  for (const c of s.claims || []) claimed[c[0]] = c[2];
  const missed = new Set(s.missed || []);
  const asked = s.asked ? new Set(s.asked) : null;
  for (const code of m.active) {
    if (claimed[code]) fills[code] = claimed[code];
    else if (s.state === 'FINAL') fills[code] = asked && !asked.has(code) ? NOT_ASKED : MISSED;
    else if (missed.has(code)) fills[code] = MISSED;
    else fills[code] = UNCLAIMED;
  }
  return fills;
}

let lastOrder = 0;    // the newest claim this page has seen (for the pulse)
let lastGames = -1;

// Colours the map in, and pulses newly found places (on phones: only your own)
function paintMap(root, s, pulseAll) {
  if (!root) return;
  const fills = fillsFor(s);
  root.querySelectorAll('[data-c].on').forEach(el => {
    const f = fills[el.dataset.c] || UNCLAIMED;
    if (el.getAttribute('fill') !== f) el.setAttribute('fill', f);
  });
  root.querySelectorAll('[data-c].bg').forEach(el => el.setAttribute('fill', BACKGROUND));
  if (s.games !== lastGames) { lastGames = s.games; lastOrder = 0; }
  let newest = lastOrder;
  for (const c of s.claims || []) {
    if (c[4] > lastOrder) {
      if (lastOrder > 0 || pulseAll === 'first') {
        if (pulseAll || c[1] === s.mySide) pulse(root, c[0], c[2], !pulseAll);
      }
      newest = Math.max(newest, c[4]);
    }
  }
  lastOrder = newest;
}

// A ripple in the finder's colour spreading out from the place, and a quick bright flash
function pulse(root, code, colour, zoom) {
  const svg = root.querySelector('svg.mq-map');
  if (!svg) return;
  const els = svg.querySelectorAll(`[data-c="${code}"]`);
  if (!els.length) return;
  let box = null;
  els.forEach(el => {
    const b = el.getBBox();
    if (!box || b.width * b.height > box.width * box.height) box = b;
    el.classList.remove('flash');
    void el.getBoundingClientRect();
    el.classList.add('flash');
  });
  // start from the country's main piece of land (Portugal's ripple shouldn't start out by the Azores)
  const m = state && maps[state.map];
  const label = m && m.labels && m.labels[code];
  let cx = box.x + box.width / 2, cy = box.y + box.height / 2, half = Math.max(box.width, box.height) / 2;
  if (label) {
    [cx, cy, half] = label;
    box = { x: cx - half, y: cy - half, width: 2 * half, height: 2 * half };
  }
  const r = Math.max(10, half + 8);
  const ring = document.createElementNS('http://www.w3.org/2000/svg', 'circle');
  ring.setAttribute('cx', cx); ring.setAttribute('cy', cy); ring.setAttribute('r', r);
  ring.setAttribute('class', 'ripple');
  ring.setAttribute('stroke', colour);
  ring.style.transformOrigin = cx + 'px ' + cy + 'px';
  svg.querySelector('.ripples').appendChild(ring);
  setTimeout(() => ring.remove(), 1300);
  if (zoom) peek(svg, box);
}

/// ZOOMING THE PHONE'S MAP ==============================================================
// Pinch (or the mouse wheel) to zoom, drag to move, tap a place to see who found it.
let view0 = null;     // the whole map: [x, y, w, h]
let viewNow = null;   // what's showing now
let peekTimer = null;

function setView(svg, v) {
  viewNow = v;
  svg.setAttribute('viewBox', v.map(n => Math.round(n * 10) / 10).join(' '));
}

function clampView(v) {
  const [x0, y0, w0, h0] = view0;
  let [x, y, w, h] = v;
  const k = Math.min(1, Math.max(0.06, w / w0));
  w = w0 * k; h = h0 * k;
  x = Math.min(Math.max(x, x0 - w * 0.1), x0 + w0 - w * 0.9);
  y = Math.min(Math.max(y, y0 - h * 0.1), y0 + h0 - h * 0.9);
  return [x, y, w, h];
}

// After you find a place, the map zooms in on it for a moment so you see your colour land
function peek(svg, box) {
  if (!view0) return;
  const before = viewNow || view0;
  const size = Math.max(box.width, box.height * view0[2] / view0[3], view0[2] * 0.16);
  const w = size * 1.8, h = w * view0[3] / view0[2];
  animateView(svg, before, clampView([box.x + box.width / 2 - w / 2, box.y + box.height / 2 - h / 2, w, h]), 350);
  clearTimeout(peekTimer);
  peekTimer = setTimeout(() => animateView(svg, viewNow, before, 450), 1400);
}

function animateView(svg, from, to, ms) {
  const t0 = performance.now();
  const step = t => {
    const k = Math.min(1, (t - t0) / ms);
    const e = k < 0.5 ? 2 * k * k : 1 - Math.pow(-2 * k + 2, 2) / 2;
    setView(svg, from.map((a, i) => a + (to[i] - a) * e));
    if (k < 1) requestAnimationFrame(step);
  };
  requestAnimationFrame(step);
}

function setupZoom(root) {
  const svg = root && root.querySelector('svg.mq-map');
  if (!svg || svg.dataset.zoom) return;
  svg.dataset.zoom = '1';
  const vb = svg.getAttribute('viewBox').split(' ').map(Number);
  view0 = vb;
  setView(svg, viewNow && viewNow.length === 4 ? viewNow : vb);
  const pts = new Map();
  let start = null, moved = false;
  const toMap = (cx, cy, v) => {
    const r = svg.getBoundingClientRect();
    const scale = Math.max(v[2] / r.width, v[3] / r.height);
    const offX = (r.width - v[2] / scale) / 2, offY = (r.height - v[3] / scale) / 2;
    return [v[0] + (cx - r.left - offX) * scale, v[1] + (cy - r.top - offY) * scale, scale];
  };
  svg.addEventListener('pointerdown', e => {
    svg.setPointerCapture(e.pointerId);
    pts.set(e.pointerId, [e.clientX, e.clientY]);
    start = { v: viewNow.slice(), pts: new Map(pts) };
    moved = false;
  });
  svg.addEventListener('pointermove', e => {
    if (!pts.has(e.pointerId) || !start) return;
    pts.set(e.pointerId, [e.clientX, e.clientY]);
    const a = [...pts.values()], b = [...start.pts.values()];
    if (a.length === 1 && b.length === 1) {
      const dx = a[0][0] - b[0][0], dy = a[0][1] - b[0][1];
      if (Math.abs(dx) + Math.abs(dy) > 6) moved = true;
      if (!moved) return;
      const [, , scale] = toMap(0, 0, start.v);
      setView(svg, clampView([start.v[0] - dx * scale, start.v[1] - dy * scale, start.v[2], start.v[3]]));
    } else if (a.length >= 2 && b.length >= 2) {
      moved = true;
      const dist = p => Math.hypot(p[0][0] - p[1][0], p[0][1] - p[1][1]);
      const k = dist(b) / Math.max(1, dist(a));
      const mid = [(b[0][0] + b[1][0]) / 2, (b[0][1] + b[1][1]) / 2];
      const [mx, my] = toMap(mid[0], mid[1], start.v);
      const w = start.v[2] * k, h = start.v[3] * k;
      setView(svg, clampView([mx - (mx - start.v[0]) * k, my - (my - start.v[1]) * k, w, h]));
    }
    e.preventDefault();
  });
  const up = e => {
    pts.delete(e.pointerId);
    // the svg holds on to the pointer while it's down (for dragging), so e.target is the svg
    // itself: look up what's under the finger instead
    if (!moved && pts.size === 0 && e.type === 'pointerup') tapPlace(document.elementFromPoint(e.clientX, e.clientY));
    start = pts.size ? { v: viewNow.slice(), pts: new Map(pts) } : null;
  };
  svg.addEventListener('pointerup', up);
  svg.addEventListener('pointercancel', up);
  svg.addEventListener('wheel', e => {
    e.preventDefault();
    const k = e.deltaY > 0 ? 1.15 : 1 / 1.15;
    const [mx, my] = toMap(e.clientX, e.clientY, viewNow);
    setView(svg, clampView([mx - (mx - viewNow[0]) * k, my - (my - viewNow[1]) * k, viewNow[2] * k, viewNow[3] * k]));
  }, { passive: false });
}

function resetZoom() {
  const svg = document.querySelector('#mq-map svg.mq-map');
  if (svg && view0) animateView(svg, viewNow || view0, view0, 300);
}

// Tapping a place: its name, then who found it: their player icon (in a team game it has their
// team's ring) and name. Places nobody has found stay a mystery until the end, then just their name.
function tapPlace(el) {
  const code = el && el.dataset ? el.dataset.c : null;
  const info = document.getElementById('tap-info');
  if (!info || !state) return;
  if (!code || el.classList.contains('bg')) { info.textContent = ''; return; }
  const c = (state.claims || []).find(x => x[0] === code);
  const name = (state.names && state.names[code]) || null;
  if (c) {
    const finder = c[6] >= 0 ? state.players[c[6]] : null; // null if they've left
    info.innerHTML = `<span class="who"><span>${esc(c[5])} ·&nbsp;</span>${icon(finder)}<span>${esc(c[3])}</span></span>`;
  } else if (state.state === 'FINAL' && name) {
    info.textContent = name;
  } else {
    info.textContent = 'Nobody has found this one yet';
  }
}


/// SCREENS ============================================================================
function mapQuizView(s, me) {
  switch (s.state) {
    case 'LOBBY': return lobbyView(s);
    case 'TEAMS': return teamsView(s, me);
    case 'PLAY': return playView(s, me);
    case 'FINAL': return finalView(s, me);
  }
  return card('Unknown state');
}

function lobbyView(s) {
  const n = s.players.length;
  const teamOptions = ['<option value="0">Solo</option>'];
  for (let t = 2; t <= 6; t++) {
    teamOptions.push(`<option value="${t}"${t * 2 > n ? ' disabled' : ''}${t === setTeams ? ' selected' : ''}>${t} teams</option>`);
  }
  if (setTeams * 2 > n) setTeams = 0;
  return card(`<p class="h1">Game setup:</p>
      <div class="limits">
        <label>Timer (minutes):
          <input type="number" id="minutes" min="1" max="15" inputmode="numeric" placeholder="5"
                 value="${esc(setMinutes)}" oninput="fixMinutes(false)" onchange="fixMinutes(true)"></label>
        <label>Teams:
          <select id="teams" onchange="pickTeams(this.value)">${teamOptions.join('')}</select></label>
        <label>Region:
          <select id="region" onchange="pickMap(this.value)">
            ${[...MAP_KEYS, 'random'].map(k => `<option value="${k}"${k === setMap ? ' selected' : ''}>${MAP_NAMES[k]}</option>`).join('')}
          </select></label>
        <label>Scoring:
          <select id="score" onchange="pickScore(this.value)">
            <option value="countries"${setArea ? '' : ' selected'}>1 point per ${setMap === 'us' ? 'state' : 'country'}</option>
            <option value="area"${setArea ? ' selected' : ''}>Land area</option>
          </select></label>
      </div>
      <p class="notice turn-note" id="minutes-note"${minutesNote ? '' : ' hidden'}>${esc(minutesNote)}</p>
      ${n < 4 ? '<p class="muted small-note">Teams need at least 2 players each.</p>' : ''}
      <button onclick="play(false)">Start Classic Game</button>
      <button class="alt" onclick="play(true)">Start Clue Game</button>`)
    + card(`${playersHeading(s)}
      <ul class="players">${s.players.map((p, i) => `<li>${who(s, i)}</li>`).join('')}</ul>`);
}

function teamsView(s, me) {
  const mine = me.teamNo;
  const teamless = s.players.map((p, i) => ({ p, i })).filter(x => x.p.teamNo < 0);
  const rows = list => list.length
    ? `<ul class="players">${list.map(i => `<li>${who(s, i)}</li>`).join('')}</ul>`
    : '<p class="muted" style="margin:4px 0 0">Nobody yet</p>';
  let html = `<button class="team-slot${mine < 0 ? ' mine' : ''}" onclick="pickTeam(-1)">
      <p class="h1">No team (${teamless.length}):</p>${rows(teamless.map(x => x.i))}</button>`;
  s.teamList.forEach((t, k) => {
    const full = t.members.length >= s.teamLimit && mine !== k;
    const colour = t.color ? safeColor(t.color) : 'var(--line)';
    html += `<button class="team-slot${mine === k ? ' mine' : ''}" style="border-color:${colour}"
        onclick="pickTeam(${k})" ${full ? 'disabled' : ''}>
        <p class="h1"><span class="chip" style="background:${colour}"></span>${esc(t.name)} (${t.members.length}/${s.teamLimit}):</p>
        ${rows(t.members)}</button>`;
  });
  const problem = s.teamProblem;
  return card(`<p class="h1">Pick a team:</p>
      <div class="team-slots">${html}</div>`)
    + card(`${problem ? `<p class="notice" style="margin-top:0">${esc(problem)}</p>` : ''}
      <button style="margin-top:${problem ? '10px' : '0'}" class="${s.mode === 'clue' ? 'alt' : ''}" onclick="startTeams()" ${problem ? 'disabled' : ''}>
        ${s.mode === 'clue' ? 'Start Clue Game' : 'Start Classic Game'}</button>
      <button class="secondary-btn" onclick="shuffleTeams()">Shuffle teams</button>
      <button class="secondary-btn" onclick="teamsBack()">Back to lobby</button>`);
}

function playView(s, me) {
  if (!loadMap(s.map)) return card('<p class="muted" style="margin:0">Loading the map…</p>');
  queueMicrotask(hydrate);
  const noun = s.map === 'us' ? 'state' : 'country';
  return `<div id="mq-root" data-screen="${screenKey(s)}">
    <div class="card map-card"><div id="mq-map">${mapSvg(s.map)}</div>
      <button class="zoom-reset" onclick="resetZoom()" aria-label="Show the whole map">⤢</button>
      <p class="tap-info" id="tap-info"></p></div>
    <div id="mq-clue">${clueCard(s)}</div>
    <div id="mq-countdown">${countdownPart(s)}</div>
    <div class="card type-card">
      <div class="type-row">
        <input type="text" id="guess" maxlength="60" placeholder="${s.startsIn ? 'Get ready…' : 'Type a ' + noun}"
               autocomplete="off" autocorrect="off" autocapitalize="words" spellcheck="false" enterkeyhint="go"
               onkeydown="if (event.key === 'Enter') sendGuess()" ${s.startsIn ? 'disabled' : ''}>
        <button onclick="sendGuess()" aria-label="Send">➜</button>
      </div>
      <p class="feedback" id="feedback" aria-live="polite"></p>
      <div id="mq-toggles">${togglesPart(s, me)}</div>
    </div>
    <div id="mq-scores">${scoresPart(s)}</div>
  </div>`;
}

// what's on the page now: if it's still the same screen, it's updated in place
function screenKey(s) {
  return [s.state, s.mode, s.map, s.games, s.teams].join(':');
}

let zoomScreen = null; // which screen the zoom belongs to (a new screen starts zoomed out)
function hydrate() {
  const root = document.getElementById('mq-root');
  if (!root || !state) return;
  if (zoomScreen !== root.dataset.screen) { viewNow = null; zoomScreen = root.dataset.screen; }
  setupZoom(root);
  for (const k in shown) delete shown[k]; // a fresh screen: everything gets drawn
  paintMap(root, state, false);
  drawFeedback();
}

function mapQuizPatch(s, me) {
  const root = document.getElementById('mq-root');
  if (!root || root.dataset.screen !== screenKey(s) || !maps[s.map]) return false;
  paintMap(root, s, false);
  setHTML('mq-clue', clueCard(s));
  setHTML('mq-countdown', countdownPart(s));
  setHTML('mq-toggles', togglesPart(s, me));
  setHTML('mq-scores', s.state === 'FINAL' ? finalScores(s) : scoresPart(s));
  const box = document.getElementById('guess');
  if (box && s.state === 'PLAY') {
    const wait = !!s.startsIn;
    if (box.disabled !== wait) {
      box.disabled = wait;
      box.placeholder = wait ? 'Get ready…' : 'Type a ' + (s.map === 'us' ? 'state' : 'country');
      if (!wait) box.focus();
    }
  }
  return true;
}

// only touches the page when something actually changed (keeps animations smooth)
const shown = {};
function setHTML(id, html) {
  if (shown[id] === html) return;
  const el = document.getElementById(id);
  if (!el) return;
  shown[id] = html;
  el.innerHTML = html;
}

function countdownPart(s) {
  return s.endsIn !== undefined
    ? countdownBar(s.endsIn, 'Everyone is ready!<br>Game ends in') : '';
}

function togglesPart(s, me) {
  if (s.state !== 'PLAY') return '';
  const side = (s.sides || []).find(x => x.key === s.mySide);
  if (!side) return '';
  const team = s.teams > 0;
  const ready = `<button class="good toggle${side.ready ? ' on' : ''}" onclick="toggleReady(${!side.ready})">
      ${side.ready ? '✓ ' : ''}Ready to end</button>`;
  const skip = s.mode === 'clue' && s.clue
    ? `<button class="secondary-btn toggle${side.skip ? ' on' : ''}" onclick="toggleSkip(${!side.skip})">
        ${side.skip ? '✓ ' : ''}Skip</button>` : '';
  const note = team ? 'Anyone on your team can tap these for the whole team.' : '';
  return `<div class="toggles">${skip}${ready}</div>${note ? `<p class="muted small-note">${note}</p>` : ''}`;
}

// The clues (Clue Game): up to three, 10 seconds apart, with a bar showing the time to the next
function clueCard(s) {
  if (s.mode !== 'clue' || s.state !== 'PLAY') return '';
  if (s.startsIn) return card('<p class="big" style="margin:0">Get ready…</p>');
  if (s.reveal) {
    const r = s.reveal;
    const side = (s.sides || []).find(x => x.key === r.side);
    return `<div class="card clue-card reveal ${r.side ? 'got' : 'missed'}">
      ${r.side ? `<p class="clue-answer"><span class="chip" style="background:${safeColor(side ? side.color : '#888')}"></span>✓ ${esc(r.name)}</p>
                  <p class="muted" style="margin:4px 0 0">${esc(r.by)} got it${s.teams && side ? ' for ' + esc(side.name) : ''}!</p>`
               : `<p class="clue-answer">Nobody got it: ${esc(r.name)}</p>`}</div>`;
  }
  if (!s.clue) return '';
  // up to three clues, 10 seconds apart (the flag last); the earlier ones stay, the newest is brightest
  const c = s.clue;
  const clues = c.clues.map((t, i) => `<div class="clue-line${i === c.clues.length - 1 ? ' newest' : ''}">
      <span class="clue-num">${i + 1}</span>${t === null
        ? `<img class="clue-flag" src="${BASE}/flag?n=${s.clueNumber}" alt="A flag">`
        : `<p class="clue-text">${esc(t)}</p>`}</div>`).join('');
  return `<div class="card clue-card">
    <p class="h1">${s.map === 'us' ? 'State' : 'Country'} ${s.clueNumber}:</p>${clues}
    <div class="clue-bar"><div style="animation-duration:${c.left}ms;width:${100 * c.left / c.ms}%"></div></div></div>`;
}

// Everyone's score (or each team's), best first, with ✓ for anyone ready to end
function scoresPart(s) {
  return card(`<p class="h1">Scores:</p>${scoreRows(s, false)}`);
}

function scoreValue(s, side) {
  if (!s.byArea) return String(side.found);
  return pct(side.area, s.land);
}

function pct(area, land) {
  const p = land ? 100 * area / land : 0;
  return (p >= 10 ? p.toFixed(0) : p >= 1 ? p.toFixed(1) : p.toFixed(2)) + '%';
}

function sortedSides(s) {
  return (s.sides || []).slice().sort((a, b) => s.byArea ? b.area - a.area || b.found - a.found
                                                          : b.found - a.found || b.area - a.area);
}

function scoreRows(s, final) {
  const sides = sortedSides(s);
  if (!s.teams) {
    return `<ul class="players${final ? '' : ' three'}">${sides.map((x, n) => {
      const i = x.player;
      const name = i >= 0 ? who(s, i, final ? `<span class="rank">${place(sides, n, s)}.</span>` : '')
                          : `<span class="who left">${goneIcon()}<span>${esc(x.name)} (left)</span></span>`;
      return `<li>${name}${final ? '' : `<span class="${x.ready ? 'check' : 'muted'}">${x.ready ? '✓' : ''}</span>`}<b>${scoreValue(s, x)}</b></li>`;
    }).join('')}</ul>`;
  }
  return sides.map((t, n) => `<div class="team-score" style="border-color:${safeColor(t.color)}">
      <p class="team-name">${final ? `<span class="rank">${place(sides, n, s)}.</span>` : `<span class="chip" style="background:${safeColor(t.color)}"></span>`}${esc(t.name)}
        ${!final && t.ready ? '<span class="check">✓</span>' : ''}<b>${scoreValue(s, t)}</b></p>
      <p class="team-members">${(t.members || []).map(i => `${icon(s.players[i])}<span>${esc(s.players[i].name)} ${s.byArea ? pct(s.players[i].land, s.land) : s.players[i].found}</span>`).join(' ')}</p>
    </div>`).join('');
}

// places share a number when tied (1, 1, 3)
function place(sides, n, s) {
  return placeIn(sides, n, x => s.byArea ? x.area : x.found);
}

/// THE FINAL MAP ======================================================================
function finalView(s, me) {
  if (!loadMap(s.map)) return card('<p class="muted" style="margin:0">Loading the map…</p>');
  queueMicrotask(hydrate);
  const sides = sortedSides(s);
  const v = x => s.byArea ? x.area : x.found;
  const title = sides.length ? winnerTitle(sides, v) : 'Game over!';
  // no winner block when only one person played: there's nobody to beat
  return `<div id="mq-root" data-screen="${screenKey(s)}">
    ${sides.length > 1 ? `<div class="spotlight">${title}</div>` : ''}
    <div class="card map-card"><div id="mq-map">${mapSvg(s.map)}</div>
      <button class="zoom-reset" onclick="resetZoom()" aria-label="Show the whole map">⤢</button>
      <p class="tap-info" id="tap-info">Tap a ${s.map === 'us' ? 'state' : 'country'} to see its name.</p></div>
    <div id="mq-scores">${finalScores(s)}</div>
    ${card(`${s.sameTeams ? '<button style="margin-top:0" class="alt" onclick="sameTeams()">Same teams as last game</button>' : ''}
      <button style="margin-top:${s.sameTeams ? '10px' : '0'}" onclick="backToLobby()">Back to lobby</button>`)}
  </div>`;
}

function finalScores(s) {
  const noun = s.map === 'us' ? 'states' : 'countries';
  let stats = '';
  const people = s.players.map((p, i) => ({ p, i }));
  const most = people.slice().sort((a, b) => b.p.found - a.p.found)[0];
  const land = people.slice().sort((a, b) => b.p.land - a.p.land)[0];
  if (people.length > 1 && most && most.p.found) { // (nothing to highlight if nobody found any)
    stats = card(`<p class="h1">Highlights:</p><ul class="players">
      ${most && most.p.found ? `<li>${who(s, most.i)}<span>most ${noun}: ${most.p.found}</span></li>` : ''}
      ${land && land.p.land ? `<li>${who(s, land.i)}<span>most land: ${pct(land.p.land, s.land)}</span></li>` : ''}
    </ul>`);
  }
  return card(`<p class="h1">Final scores:</p>${scoreRows(s, true)}${s.byArea ? kmList(s) : ''}`) + stats;
}

function kmList(s) {
  return `<p class="muted km">${sortedSides(s).map(x => `${esc(x.name)}: ${Math.round(x.area).toLocaleString()} km²`).join(' · ')}</p>`;
}

/// THE TV SCREEN (the left two-thirds; the platform draws the right third) ==============
function mapQuizScreen(s) {
  if (s.state !== 'PLAY' && s.state !== 'FINAL') {
    return card(`<p class="big">${s.state === 'TEAMS' ? 'Picking teams…' : 'Waiting in the lobby…'}</p>`);
  }
  if (!loadMap(s.map)) return card('<p class="muted" style="margin:0">Loading the map…</p>');
  queueMicrotask(hydrateScreen);
  return `<div id="mq-root" class="screen" data-screen="${screenKey(s)}">
    <div id="sc-title">${screenTitle(s)}</div>
    <div id="mq-clue">${clueCard(s)}</div>
    <div id="mq-countdown">${countdownPart(s)}</div>
    <div id="mq-map">${mapSvg(s.map, 'big')}</div>
  </div>`;
}

// above the map: "Get ready…" before it starts, how it ended at the end
function screenTitle(s) {
  if (s.state === 'FINAL') return `<div class="spotlight">${endTitle(s)}</div>`;
  return s.startsIn ? '<p class="tv-line">Get ready…</p>' : '';
}

// The TV's players block (the right third): the scores, or the teams in a team game
function mapQuizTvPlayers(s) {
  if (s.state !== 'PLAY' && s.state !== 'FINAL') return null; // the standard list
  const n = s.teams ? (s.sides || []).length : s.players.length;
  return card(`<p class="h1">${s.teams ? 'Teams' : 'Players'} (${n}):</p>${scoreRows(s, s.state === 'FINAL')}`);
}

function hydrateScreen() {
  const root = document.getElementById('mq-root');
  if (!root || !state) return;
  for (const k in shown) delete shown[k];
  paintMap(root, state, 'first');
}

function screenPatch(s) {
  const root = document.getElementById('mq-root');
  if (!root || root.dataset.screen !== screenKey(s) || !maps[s.map]) return false;
  paintMap(root, s, true);
  setHTML('sc-title', screenTitle(s));
  setHTML('mq-clue', clueCard(s));
  setHTML('mq-countdown', countdownPart(s));
  return true;
}

/// LOADING SCREENS ======================================================================
function mapQuizTransition(o, s) {
  if (o.state === s.state && o.games === s.games) return null;
  switch (s.state) {
    case 'TEAMS': return { title: 'Pick your teams' };
    case 'PLAY':
      if (s.randomMap) {
        return wheelTransition('Picking a map…', MAP_KEYS.map(k => MAP_NAMES[k]), s.mapName);
      }
      return { title: s.mapName + '!' };
    case 'FINAL': return { title: endTitle(s) };
    case 'LOBBY': return o.state === 'FINAL' ? { title: 'Back to the lobby' } : null;
  }
  return null;
}

function endTitle(s) {
  return s.endReason === 'time' ? "Time's up!" : s.endReason === 'complete' ? 'Map complete!' : 'Game over!';
}

/// INSTRUCTION POPUPS ===================================================================
function mapQuizHelp(s, me) {
  const key = s.state + ':' + s.games + ':' + s.mode;
  const noun = s.map === 'us' ? 'state' : 'country';
  switch (s.state) {
    case 'LOBBY': return { key, title: 'Lobby', items: [
      'Optional: edit game setup.',
      '<b>Classic Game</b>: name any country you can.',
      '<b>Clue Game</b>: name each country from up to 3 clues.',
      'Anyone can tap a <b>Start</b> button.'] };
    case 'TEAMS': return { key, title: 'Teams', items: [
      'Tap a team to join it, or tap <b>Shuffle teams</b>.',
      'Teams must be within one player of each other.',
      'Anyone can tap <b>Start</b> once everyone has a team.'] };
    case 'PLAY':
      if (s.mode === 'clue') return { key, title: 'Clues', items: [
        `Type the ${noun} the clues are about.`,
        'A new clue every 10 seconds, up to 3. The last one is its flag.',
        `First to get it colours it in. Nobody 10 seconds after the flag? It's out.`,
        'Stuck? Tap <b>Skip</b>.',
        'Done playing? Tap <b>Ready to end</b>.'] };
      return { key, title: 'Classic', items: [
        `Type any ${noun} on the map.`,
        'First to name it colours it in.',
        'Pinch the map to zoom. Tap a place to see who found it.',
        'Done? Tap <b>Ready to end</b>.'] };
    case 'FINAL': return { key, title: 'Final', items: [
      'Tap the map to see what everyone missed.',
      'Tap <b>Back to lobby</b> to play again.'] };
  }
  return null;
}

/// THE LINE UNDER THE LOGO =============================================================
// The lobby: its settings ("Europe · Solo · 5 minutes"). Playing: how far along
// ("Europe · 23 of 45 found", or "Africa · Country 12 · 8 found"). Final: the final count.
function mapLine(s) {
  // none in the lobby (like HEADBANDS): the settings are right there on the screen
  if (s.state === 'LOBBY') return '';
  if (s.state === 'TEAMS') {
    return `${s.mapName} · ${s.teams} teams · ${s.minutes} minute${s.minutes === 1 ? '' : 's'}`;
  }
  const found = (s.claims || []).length;
  if (s.mode === 'clue' && s.state === 'PLAY') {
    return `${s.mapName} · ${s.map === 'us' ? 'State' : 'Country'} ${s.clueNumber || 1} · ${found} found`;
  }
  return `${s.mapName} · ${found} of ${s.placeCount} found`;
}
