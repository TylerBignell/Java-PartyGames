// Copyright (c) 2026 Tyler Bignell
// Licensed under the MIT License - see LICENSE file for details

// Headbands: the game's screens on the phone.
// The shared page (platform/web/index.html) loads this file. It handles joining, the Leave
// button, the instructions popup and transition screens, and gives us helpers like
// post, action, card, esc, ranked and who, plus the building blocks every game shares
// (playersCard, orderList, tile, countdownBar, wheelTransition, finalScreen...).

GAME = {
  view: headbandsView,
  subtitle: roundLine,
  // the shared timer at the top: only in a timed game, while guessing
  timer: s => s.state === 'GUESS' && s.turnSeconds > 0
    ? { seconds: s.turnSeconds, left: s.timerLeft, zero: s.timerZero,
        done: "Time's up! Next player's turn." } : null,
  transition: headbandsTransition,
  screen: headbandsScreen, // the TV screen (see TV SCREEN below)
  tvPlayers: headbandsTvPlayers,
  // the Notes button only shows while guessing; a new round starts with empty notes
  notes: s => s.state === 'GUESS' ? 'round ' + s.round : null,
  help: headbandsHelp,
  onUpdate(o, s) {
    // someone else moved the game on while "End the game?" was open: it no longer applies
    if (o.state !== s.state) closeAsk('end-game');
    // the countdown just started: scroll to the top so the yellow bar is in full view
    if (s.endsIn !== undefined && o.endsIn === undefined) {
      setTimeout(() => window.scrollTo({ top: 0, behavior: 'smooth' }), 50);
    }
  }
};

/// BUTTONS ==========================================================================
// Each turn: a number of questions (a guess counts as one) or a timer. The limits match the
// server's: 1-20 questions, or 10 seconds to 9:59. Blank means the placeholder's value.
// The box fixes itself: too big is lowered as you type (e.g. 15 minutes becomes 599 seconds,
// shown as 9:59) and decimals are rounded down as you type (4.7 becomes 4). Too small is
// fixed when you leave the box (fixing it while typing would turn the "4" of "45" into 10).
// A short note says when a limit changed it.
const TURN_DEFAULTS = { questions: 5, seconds: 60, minutes: 1 };
let turnUnit = 'questions';  // what's picked in the dropdown (kept when the lobby redraws)
let turnNote = '';           // e.g. "Timer set to 9:59 (the most allowed)."
let turnRounded = null;      // after "4.7" was rounded to "4": more digits typed are the
                             // rest of the decimal, so they're ignored ("4.75" stays 4)

function pickTurnUnit(unit) {
  turnUnit = unit;
  turnRounded = null;
  const box = document.getElementById('turn');
  if (box) box.placeholder = TURN_DEFAULTS[unit];
  showTurnNote('');
  fixTurn(true); // e.g. 15 typed, then minutes picked: lowered to 9:59
}

// Shows (or hides, with '') the note under Game setup (shared by Each turn and Number of
// rounds), without redrawing the lobby
function showTurnNote(text) {
  turnNote = text;
  const note = document.getElementById('turn-note');
  if (!note) return;
  note.textContent = text;
  note.hidden = !text;
}

// Keeps the Each turn box within the limits.
// done: false while typing (lowers numbers that are too big, rounds decimals down), true once
// they leave the box or tap Start (also raises numbers that are too small).
// Returns the amount to use (blank = the suggestion).
function fixTurn(done) {
  const box = document.getElementById('turn');
  if (!box) return TURN_DEFAULTS[turnUnit];
  if (turnRounded !== null) {
    const v = box.value.trim();
    if (!done && v.length > turnRounded.length && v.startsWith(turnRounded) && /^\d+$/.test(v)) {
      box.value = turnRounded;               // a digit typed after the decimal: ignore it
    } else if (done || v !== turnRounded) {
      turnRounded = null;                    // they deleted or changed it, or left the box
    }
  }
  const typed = box.value.trim();
  if (typed === '') {
    if (!done) showTurnNote('');
    return TURN_DEFAULTS[turnUnit];
  }
  let amount = Number(typed);
  if (!(amount > 0)) {                       // 0, negative or not a number
    if (!done) return amount;
    box.value = '';
    return TURN_DEFAULTS[turnUnit];
  }
  // decimals are rounded down as they're typed (4.7 becomes 4); under 1 (e.g. 0.5) waits
  // until they leave the box, then becomes 1 (and then the usual limits apply)
  if (amount !== Math.floor(amount) && (done || amount >= 1)) {
    amount = Math.floor(amount) || 1;
    box.value = amount;
    if (!done) turnRounded = String(amount);
  }
  let note = '';
  if (turnUnit === 'questions') {
    if (amount > 20) { amount = 20; note = 'Set to 20 questions (the most allowed).'; }
  } else {
    const seconds = turnUnit === 'minutes' ? amount * 60 : amount;
    if (seconds > 599) {
      amount = 599; note = 'Timer set to 9:59 (the most allowed).';
      setTurnUnit('seconds');
    } else if (done && seconds < 10) {
      amount = 10; note = 'Timer set to 10 seconds (the least allowed).';
      setTurnUnit('seconds');
    }
  }
  if (note) {
    box.value = amount;
    showTurnNote(note);
  } else if (!done) {
    showTurnNote('');  // they typed a number that's fine: the old note no longer applies
  }
  return amount;
}

// Changes the dropdown (and the suggestion in the box) without the user picking it
function setTurnUnit(unit) {
  turnUnit = unit;
  const list = document.getElementById('turn-unit');
  if (list) list.value = unit;
  const box = document.getElementById('turn');
  if (box) box.placeholder = TURN_DEFAULTS[unit];
}

// Number of rounds: blank = no limit, otherwise 1-99 whole rounds. Like Each turn, decimals
// are rounded down as you type (2.5 becomes 2) and more than 99 is lowered to 99 straight
// away; 0 (or less) is cleared when you leave the box, since blank already means no limit.
const MAX_ROUNDS = 99;
let roundsRounded = null; // like turnRounded: digits typed after a rounded-off decimal are ignored

function fixRounds(done) {
  const box = document.getElementById('rounds');
  if (!box) return '';
  if (roundsRounded !== null) {
    const v = box.value.trim();
    if (!done && v.length > roundsRounded.length && v.startsWith(roundsRounded) && /^\d+$/.test(v)) {
      box.value = roundsRounded;             // a digit typed after the decimal: ignore it
    } else if (done || v !== roundsRounded) {
      roundsRounded = null;
    }
  }
  const typed = box.value.trim();
  if (typed === '') {
    if (!done) showTurnNote('');
    return '';
  }
  let n = Number(typed);
  if (n !== Math.floor(n) && (done || n >= 1)) {
    n = Math.floor(n);
    box.value = n;
    if (!done) roundsRounded = String(n);
  }
  if (!(n >= 1)) {                           // 0, negative, under 1 or not a number
    if (!done) return '';
    box.value = '';
    showTurnNote('Number of rounds cleared: blank means no limit.');
    return '';
  }
  if (n > MAX_ROUNDS) {
    n = MAX_ROUNDS;
    box.value = n;
    showTurnNote('Set to 99 rounds (the most allowed).');
  } else if (!done) {
    showTurnNote('');
  }
  return String(n);
}

function startGame(themed) {
  const amount = fixTurn(true);   // usually already fixed when they left the box
  const rounds = fixRounds(true);
  turnNote = '';
  action(() => post('/start?themed=' + themed + '&turn=' + amount + '&unit=' + turnUnit
                    + '&rounds=' + encodeURIComponent(rounds)));
}

function sendTheme() {
  const theme = document.getElementById('theme').value.trim();
  if (!theme) { showError('Type a theme first.'); return; }
  action(() => post('/theme', theme));
}

// The photo picker. It's outside the screen's HTML so it isn't replaced when the screen
// redraws (other players uploading redraws the screen, which could lose the photo you picked)
document.body.insertAdjacentHTML('beforeend',
  '<input type="file" id="file-input" accept="image/*" class="offscreen" onchange="upload(this)">');

// Opens the phone's photo picker
function pickImage() {
  const input = document.getElementById('file-input');
  input.value = ''; // so picking the same photo again still counts
  input.click();
}

// Sends the image in one go: a small copy first (for everyone's picture tiles), then the
// image itself (shown when someone taps a tile). thumb= says where one ends.
async function upload(input) {
  const file = input.files[0];
  if (!file) return;
  await action(async () => {
    const { full, thumb } = await shrink(file);
    if (full.size + (thumb ? thumb.size : 0) > 3 * 1024 * 1024) throw new Error('That image is too big (max 3 MB).');
    const type = full.type || file.type || 'image/jpeg';
    if (thumb) {
      await post('/upload?thumb=' + thumb.size, new Blob([thumb, full], { type }), type);
    } else {
      await post('/upload', full, type);
    }
  });
  input.value = '';
}

const FULL_SIZE = 800;  // px: the image (sharp on any phone, even enlarged)
const SMALL_SIZE = 320; // px: the small copy for the picture tiles

// Shrinks photos so uploads are quick and use little data: an 800 px image and a 320 px
// small copy, as WebP (about half the size of a JPEG that looks the same), or JPEG on
// browsers that can't make WebP. Every phone can show them (iPhone photos can be HEIC,
// which most non-Apple browsers can't display).
function shrink(file) {
  return new Promise(resolve => {
    const url = URL.createObjectURL(file);
    const img = new Image();
    img.onload = async () => {
      URL.revokeObjectURL(url);
      const full = await drawAt(img, FULL_SIZE);
      const thumb = await drawAt(img, SMALL_SIZE, full && full.type);
      resolve(full ? { full, thumb } : { full: file, thumb: null });
    };
    img.onerror = () => { URL.revokeObjectURL(url); resolve({ full: file, thumb: null }); };
    img.src = url;
  });
}

// Draws the picture at most size px across, as WebP (or JPEG if WebP doesn't work here,
// or the given type, so both copies match)
function drawAt(img, size, type) {
  return new Promise(resolve => {
    const scale = Math.min(1, size / Math.max(img.width, img.height));
    const canvas = document.createElement('canvas');
    canvas.width = Math.max(1, Math.round(img.width * scale));
    canvas.height = Math.max(1, Math.round(img.height * scale));
    const ctx = canvas.getContext('2d');
    // a white background behind see-through images (common for PNGs from Google Images),
    // so the transparent parts never turn black
    ctx.fillStyle = '#ffffff';
    ctx.fillRect(0, 0, canvas.width, canvas.height);
    ctx.drawImage(img, 0, 0, canvas.width, canvas.height);
    const jpeg = () => canvas.toBlob(b => resolve(b), 'image/jpeg', 0.85);
    if (type === 'image/jpeg') { jpeg(); return; }
    // some browsers quietly make a PNG when asked for WebP: then use JPEG instead
    canvas.toBlob(b => (b && b.type === 'image/webp') ? resolve(b) : jpeg(), 'image/webp', 0.8);
  });
}

// Opens Google Images in a new tab, so this game page stays open in its own tab.
// The address is built here from the game state, never written into the button itself,
// so a theme with quotes or code in it can't break out of the button.
function openSearch() {
  const url = state && state.themed && state.theme
    ? 'https://www.google.com/search?tbm=isch&q=' + encodeURIComponent(state.theme)
    : 'https://images.google.com';
  const tab = window.open(url, '_blank', 'noopener');
  if (!tab) {
    // pop-ups blocked: try a link that opens in a new tab instead
    const a = document.createElement('a');
    a.href = url;
    a.target = '_blank';
    a.rel = 'noopener';
    document.body.appendChild(a);
    a.click();
    a.remove();
  }
}

// Got it! / Forfeit are toggles on screen, but the phone tells the game the choice it
// wants ("got", "forfeit" or "none"), so a retried message can't switch it back
function guess(gotIt) {
  const me = state.players[state.me];
  const hasGot = me.done && me.place > 0;
  const hasForfeit = me.done && me.place === 0;
  const choice = gotIt ? (hasGot ? 'none' : 'got') : (hasForfeit ? 'none' : 'forfeit');
  action(() => post('/guess?choice=' + choice));
}

function nextRound() { action(() => post('/next')); }
// ends it for everyone, so check first
function endGame() {
  askConfirm({ title: 'End the game?', text: 'Everyone goes to the final scores.', tag: 'end-game',
               yes: 'End game', yesClass: 'bad', no: 'Keep playing' }, () => action(() => post('/end')));
}

function backToLobby() { action(() => post('/lobby')); }

/// SCREENS ==========================================================================
function headbandsView(s, me) {
  switch (s.state) {
    case 'LOBBY': {
      const enough = s.players.length >= s.minPlayers;
      // the game's setup and Start buttons first, then who's here
      return card(`<p class="h1">Game setup:</p>
        <div class="limits">
          <label>Each turn:
            <div class="turn-row">
              <input type="number" id="turn" min="1" inputmode="numeric" placeholder="${TURN_DEFAULTS[turnUnit]}"
                     oninput="fixTurn(false)" onchange="fixTurn(true)">
              <select id="turn-unit" onchange="pickTurnUnit(this.value)">
                ${['questions', 'seconds', 'minutes'].map(u =>
                  `<option value="${u}"${u === turnUnit ? ' selected' : ''}>${u}</option>`).join('')}
              </select>
            </div></label>
          <label>Number of rounds:
            <input type="number" id="rounds" min="1" max="99" inputmode="numeric" placeholder="No limit"
                   oninput="fixRounds(false)" onchange="fixRounds(true)"></label>
        </div>
        <p class="notice turn-note" id="turn-note"${turnNote ? '' : ' hidden'}>${esc(turnNote)}</p>
        <button onclick="startGame(false)" ${enough ? '' : 'disabled'}>Start No Theme Game</button>
        <button onclick="startGame(true)" class="alt" ${enough ? '' : 'disabled'}>Start Themed Game</button>`)
        + card(`${playersHeading(s)}
        <ul class="players">${ranked(s).map(({ i }) => `<li>${who(s, i)}</li>`).join('')}</ul>`);
    }

    case 'THEME':
      if (me.done) {
        return card('<p class="big">Theme sent!</p>')
             + playersCard(s, p => p.done);
      }
      return card(`<p class="h1">Suggest a theme:</p>
        <input type="text" id="theme" maxlength="40" placeholder="Your theme"
               onkeydown="if (event.key === 'Enter') sendTheme()">
        <button onclick="sendTheme()">Submit</button>`) + playersCard(s, p => p.done);

    case 'UPLOAD': {
      // the image you found, so you can check it's the right one. v= changes only when the
      // image does (replaced, or cleared by New theme), so it isn't downloaded again every
      // time someone else does something
      const found = s.players[s.target];
      const preview = me.done
        ? `<img class="preview zoomable" alt="Your image"
               src="${BASE}/image?id=${encodeURIComponent(myId)}&of=${s.target}&v=${encodeURIComponent(s.imageKey)}-${found ? found.imageV : 0}">`
        : '';
      // Themed Game: the theme gets its own bold purple block. No Theme Game: no theme at all.
      const themeBox = s.themed
        ? `<div class="box purple"><p class="h1">Theme:</p><div class="box-big">${esc(s.theme)}</div></div>`
        : '';
      const changed = s.themed && s.themeChanges > 0
        ? '<div class="notice">The host picked a new theme. Upload a new image!</div>'
        : '';
      return inAppBrowserWarning()
        + `<div class="box yellow"><p class="h1">You're finding an image for:</p><div class="box-big">${esc(s.targetName)}</div></div>`
        + themeBox
        + changed
        + card(`<button class="search-btn" onclick="openSearch()" style="margin-top:0">Search Google Images</button>
        ${me.done ? '<div style="margin-top:12px">' + preview + '</div>' : ''}
        <button onclick="pickImage()">${me.done ? 'Replace image' : 'Upload image'}</button>`)
        + playersCard(s, p => p.done);
    }

    case 'GUESS': {
      const tiles = s.players.map((p, i) => i === s.me
        ? tile(s, p, i, '<div class="hidden">?</div>', guessTag(p), doneShade(p), ' · ' + p.total)
        : tile(s, p, i, image(s, i), guessTag(p), doneShade(p), ' · ' + p.total)).join('');
      // the two buttons are toggles: tap to select, tap again to un-select
      const gotIt = me.done && me.place > 0;
      const forfeit = me.done && me.place === 0;
      const bottom = `
          <button class="good toggle ${gotIt ? 'on' : ''}" onclick="guess(true)" style="margin-top:0">${gotIt ? '✓ ' : ''}Got it!</button>
          <button class="bad toggle ${forfeit ? 'on' : ''}" onclick="guess(false)">${forfeit ? '✕ ' : ''}Forfeit</button>`;
      // Everyone has a button selected: a big yellow countdown replaces everything above
      // the buttons, so nobody misses that they only have a moment to change their mind
      if (s.endsIn !== undefined) {
        return countdownBar(s.endsIn, "Everyone's in!<br>Round ends in")
             + card(bottom) + finishOrder(s); // scores are on the tiles and in the finish order
      }
      // stays up after you tap a button; it only goes when the countdown above replaces it
      let first = '';
      if (s.firstGuesser === s.me) {
        first = '<div class="spotlight">You guess first!</div>';
      } else if (s.firstGuesser >= 0) {
        first = `<div class="spotlight small">${icon(s.players[s.firstGuesser])}${esc(s.players[s.firstGuesser].name)}
                 guesses first, then go clockwise (to the left).</div>`;
      }
      return first
           + (s.themed ? `<div class="strip purple"><span class="h1">Theme:</span> ${esc(s.theme)}</div>` : '')
           + `<div class="grid">${tiles}</div>` + card(bottom) + finishOrder(s); // scores are on the tiles and in the finish order
    }

    case 'REVEAL': {
      const tiles = s.players.map((p, i) => tile(s, p, i,
          p.hasImage ? image(s, i) : '<div class="hidden" style="font-size:1rem">No picture</div>',
          (p.place > 0 ? ordinal(p.place) + ' · +' + p.points : 'No points')
          + (p.foundBy ? '<br>Image from ' + esc(p.foundBy) : ''))).join('');
      // orange = the host stepped in
      const board = ranked(s)
        .map(({ p, i }) => `<li>${who(s, i)}<b>${p.total}</b></li>`).join('');
      const theme = s.themed && s.theme
        ? `<div class="strip purple"><span class="h1">Theme:</span> ${esc(s.theme)}${s.themeFrom ? ' (chosen by ' + esc(s.themeFrom) + ')' : ''}</div>`
        : '';
      return (s.endedByHost ? '<div class="notice">The host ended this round.</div>' : '')
           + theme
           + '<p class="h1 section">Here\'s what everyone had:</p>'
           + `<div class="grid">${tiles}</div>`
           + card(`<p class="h1">Scores:</p><ul class="players">${board}</ul>`)
           // the buttons in their own block (no heading: they explain themselves)
           + card(`${s.gameOver ? '<p class="big" style="margin-top:0">That was the last round!</p>' : ''}
                   <button onclick="nextRound()" style="margin-top:0">${s.gameOver ? 'See final scores' : 'Play another round'}</button>
                   ${s.gameOver ? '' : '<button class="bad" onclick="endGame()">End game</button>'}`);
    }

    case 'FINAL':
      return finalScreen(s, '<button onclick="backToLobby()">Back to lobby</button>');
  }
  return card('Unknown state');
}

/// TV SCREEN ========================================================================
// The left two-thirds of the TV (the QR code, timer and players are on the right).
// Everyone can see the TV, including whoever is guessing, so it never shows an image while
// guessing: just the finish order. At the reveal it shows everyone's image (the server only
// gives the TV images then).
function headbandsScreen(s) {
  const theme = s.themed && s.theme && s.state !== 'THEME'
    ? `<div class="strip purple"><span class="h1">Theme:</span> ${esc(s.theme)}</div>` : '';
  switch (s.state) {
    case 'LOBBY':
      return card('<p class="big">Getting ready…</p>');
    case 'THEME':
      return card('<p class="big">Everyone\'s suggesting a theme…</p>');
    case 'UPLOAD':
      return theme + card('<p class="big">Everyone\'s finding an image…</p>');
    case 'GUESS': {
      const first = s.firstGuesser >= 0
        ? `<div class="spotlight small">${icon(s.players[s.firstGuesser])}${esc(s.players[s.firstGuesser].name)}
           guesses first, then go clockwise (to the left).</div>` : '';
      const ending = s.endsIn !== undefined ? countdownBar(s.endsIn, "Everyone's in!<br>Round ends in") : '';
      return (ending || first) + theme + finishOrder(s);
    }
    case 'REVEAL': {
      const tiles = s.players.map((p, i) => tile(s, p, i,
          p.hasImage ? image(s, i) : '<div class="hidden" style="font-size:1rem">No picture</div>',
          (p.place > 0 ? ordinal(p.place) + ' · +' + p.points : 'No points')
          + (p.foundBy ? '<br>Image from ' + esc(p.foundBy) : ''))).join('');
      return theme + '<p class="h1 section">Here\'s what everyone had:</p>' + `<div class="grid">${tiles}</div>`
           + (s.gameOver ? '<p class="tv-line">That was the last round!</p>' : '');
    }
    case 'FINAL': {
      // the winner (the final scores are on the right)
      const top = ranked(s);
      if (top.length < 2) return card('<p class="big">Game over!</p>');
      return `<div class="spotlight">${winnerTitle(top.map(x => x.p), p => p.total)}</div>`;
    }
  }
  return '';
}

// The TV's players block: who's done while suggesting themes and finding images
function headbandsTvPlayers(s) {
  return s.state === 'THEME' || s.state === 'UPLOAD' ? playersCard(s, p => p.done) : null;
}

/// TRANSITION SCREENS ===============================================================
// Decides whether going from the old state (o) to the new one (s) needs a transition
// (joining and the waiting list are handled by the shared page)
// Titles only (no second line), kept short so they can be read at a glance.
function headbandsTransition(o, s) {
  if (o.state === s.state) {
    if (s.state === 'UPLOAD' && s.themeChanges > (o.themeChanges || 0)) {
      // the host's New theme: the wheel spins through the other suggestions
      const old = (o.theme || '').toLowerCase();
      return wheelTransition('Picking a new theme…', (s.themes || []).filter(t => t.toLowerCase() !== old), s.theme);
    }
    return null;
  }
  switch (s.state) {
    case 'THEME':
      return { title: o.state === 'LOBBY' ? 'Themed Game' : `Round ${s.round}` };
    case 'UPLOAD':
      // the wheel shows everyone's suggestions (no names: those come at the end of the round)
      if (o.state === 'THEME') return wheelTransition('Picking a theme…', s.themes || [], s.theme);
      return { title: o.state === 'LOBBY' ? 'No Theme Game' : `Round ${s.round}` };
    case 'GUESS':
      return { title: 'Time to guess!' };
    case 'REVEAL':
      return { title: s.endedByHost ? 'The host ended the round' : 'Round over!' };
    case 'FINAL':
      return { title: 'Game over!' };
    case 'LOBBY':
      return { title: 'Back to the lobby' };
  }
  return null;
}

/// INSTRUCTION POPUPS ===============================================================
// The instructions for each stage. Text in ${} is filled in from the game.
function headbandsHelp(s, me) {
  const key = s.state + ':' + s.round;
  switch (s.state) {
    // kept short on purpose: people skip long instructions. Only what to do on this
    // screen, about 10 words a point; anything the screen already shows is left out.
    // title: one short word, shown as "How to play: Lobby"
    case 'LOBBY': return { key, title: 'Lobby', items: [
      `Wait for at least ${s.minPlayers} players.`,
      'Optional: edit game setup.',
      'Anyone can tap <b>Start</b>.'] };
    case 'THEME': return { key, title: 'Theme', items: [
      "Suggest a theme, like 'Celebrities'."] };
    case 'UPLOAD': {
      const t = esc(s.targetName);
      return { key, title: 'Image', items: [
        `Find an image <b>${t}</b> will know${s.themed ? ' that fits the theme' : ''}.`,
        'Download it and then tap <b>Upload image</b>.',
        `Don't let ${t} see your screen!`] };
    }
    case 'GUESS': return { key, title: 'Guessing', items: [
      s.turnSeconds > 0
        ? 'On your turn, tap the timer at the top. Ask questions and make guesses until it runs out.'
        : `On your turn, ask up to ${s.turnQuestions || 5} yes/no questions. A guess counts as one.`,
      'Right? Tap <b>Got it!</b>',
      'Faster guesses score more points.',
      'Give up? Tap <b>Forfeit</b>.',
      'Tap the book at the top to write notes.'] };
    case 'REVEAL': return { key, title: 'Results', items: [
      s.gameOver ? 'Tap <b>See final scores</b>.'
                 : 'Anyone can tap <b>Play another round</b> or <b>End game</b>.'] };
    case 'FINAL': return { key, title: 'Final', items: [
      'Tap <b>Back to lobby</b> to play again.'] };
  }
  return null;
}

/// SMALL HELPERS ====================================================================
// The line under the logo during a game: the round and the turn rule, e.g.
// "Round 2 of 5 · 5 questions per turn", "Round 2 · 60 seconds per turn" or
// "Round 2 of 5 · 1:30 minutes per turn"
function roundLine(s) {
  if (!s.round || s.state === 'LOBBY' || s.state === 'FINAL') return '';
  return 'Round ' + s.round + (s.maxRounds ? ' of ' + s.maxRounds : '') + ' · ' + turnRule(s);
}

// The turn rule in words: "5 questions per turn", "1 question per turn",
// "60 seconds per turn" (60 or less), or "1:30 minutes per turn" (over 60 seconds)
function turnRule(s) {
  if (s.turnSeconds > 0) {
    const t = s.turnSeconds;
    return t <= 60 ? t + ' seconds per turn'
                   : Math.floor(t / 60) + ':' + String(t % 60).padStart(2, '0') + ' minutes per turn';
  }
  const q = s.turnQuestions || 5;
  return q + (q === 1 ? ' question' : ' questions') + ' per turn';
}

// Everyone who has "Got it!" selected, numbered in the order they got it, then everyone
// who has "Forfeit" selected (a red ✕ where the number would be), in the order they forfeited.
// Someone who gets it after a forfeit still goes above them.
// Shown to the whole group so they can spot a tap that was a mistake.
function finishOrder(s) {
  const all = s.players.map((p, i) => ({ p, i }));
  const got = all.filter(({ p }) => p.place > 0).sort((a, b) => a.p.place - b.p.place).map(({ i }) => i);
  const out = all.filter(({ p }) => p.forfeitAt > 0).sort((a, b) => a.p.forfeitAt - b.p.forfeitAt).map(({ i }) => i);
  // far right: their score before this round + what this round adds right now (it changes
  // live as people tap and untap; green for Got it!, grey "+ 0" for a forfeit)
  const points = i => {
    const p = s.players[i];
    return `${p.total} <span class="plus${p.place > 0 ? '' : ' none'}">+ ${p.place > 0 ? p.points : 0}</span>`;
  };
  return card('<p class="h1">Finish order:</p>' + orderList(s, got, out, 'Nobody yet', points));
}

function image(s, i) {
  // the tile shows the small copy; tapping it loads the full image (data-full).
  // r is new every round ever played, k changes when someone leaves and v when the image
  // is replaced, so the phone never shows a saved copy of the wrong image (and keeps the
  // right one instead of downloading it again)
  const p = s.players[i];
  const at = `${BASE}/image?id=${encodeURIComponent(myId)}&of=${i}&r=${encodeURIComponent(s.imageKey)}&k=${s.roster}&v=${p ? p.imageV : 0}`;
  return `<img alt="" src="${at}&size=small" data-full="${at}">`;
}

// While guessing, a done player's whole tile is shaded: green = Got it!, red = Forfeit.
// The wash is light, because people still answer questions about that image.
function doneShade(p) {
  if (!p.done) return '';
  return p.place > 0 ? 'yes' : 'no';
}

function guessTag(p) {
  if (!p.done) return 'Still guessing…';
  return p.place > 0 ? 'Got it - ' + ordinal(p.place) : 'Forfeited';
}
