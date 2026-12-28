# Party Games

Party games everyone plays in their phone's browser, with nothing to download. Host from a free website (Render) or from a laptop (Cloudflare), and players scan a QR code to join. The laptop version comes as a ready-made app for Windows, Mac and Linux, so nothing else needs installing. Right now there's one game, **Headbands**.

---

## Quick Start

### Play Online (Render)

1. Open the website (e.g. `https://party-games.onrender.com`) on any phone or computer. If nobody has used it for a while, it takes about a minute to wake up.
2. Tap **Host a game**. You get the **host page**: a QR code and a 4-letter code for your group.
3. Pick **Headbands** and tap **Play**. Players scan the QR code (or open the website and type the code).
4. To play too, tap **Join as a player**. The gear on your player screen has **Open host controls** to come back.

Setting up the website is a one-time job, see [Putting It Online (Render)](#putting-it-online-render).

### Host From a Laptop (Cloudflare)

**With the app (nothing to install):**

1. On the project's GitHub page, open **Releases** and download the file for your laptop (see [The Downloadable App](#the-downloadable-app)).
2. Unzip it and open **PartyGames**. The first time, Windows or the Mac asks if you trust it (see [Opening It the First Time](#opening-it-the-first-time)).
3. The laptop's browser opens the host page by itself, and the QR code appears once the internet link is ready.
4. Pick **Headbands** and tap **Play**. Once at least 2 people are in, anyone can press **Start Themed Game** or **Start No Theme Game** on their phone.

**From IntelliJ (to change the code):**

1. Install `cloudflared` once (see [One-Time Setup](#one-time-setup-1)).
2. Open the `PartyGames` folder in IntelliJ. If `src` isn't blue, right-click it → **Mark Directory as → Sources Root**.
3. Run `Main`. Everything else is the same as the app.

**Testing alone:** the host page shows a `http://localhost/...` address. Open it in 2 or more browser tabs; each tab counts as a separate player.

---

## File Structure

```
├── src/                                ← All the code (mark as Sources Root in IntelliJ)
│   ├── Main.java                       ← Main settings, lists the games, starts the laptop or online version (run this)
│   ├── games/
│   │   └── headbands/                  ← Headbands' own rules and screens
│   │       ├── HeadbandsGame.java      ← All of Headbands' rules and states
│   │       ├── HeadbandsPlayer.java    ← A player's theme, target, image and guess this round
│   │       ├── HeadbandsTest.java      ← JUnit 5 tests for Headbands
│   │       ├── HeadbandsView.java      ← What phones and the host page's player list show
│   │       ├── Scoring.java            ← Places and points from the Got it! order
│   │       ├── Targets.java            ← Who finds an image for whom
│   │       ├── logo.svg                ← The HEADBANDS logo
│   │       ├── phone.css               ← Styles only Headbands uses
│   │       └── phone.js                ← Headbands' screens on the phone
│   ├── io/nayuki/qrcodegen/            ← QR code library by Project Nayuki (don't edit)
│   └── platform/                       ← Everything games share
│       ├── CloudflareTunnel.java       ← Starts cloudflared and reads its internet address
│       ├── Game.java                   ← The interface every game implements
│       ├── GameServer.java             ← The web server: rooms' addresses, the host page's buttons, QR codes
│       ├── HostButton.java             ← A game's own buttons on the host page
│       ├── InternetLink.java           ← Laptop: the Cloudflare link and how it's going
│       ├── Json.java                   ← Small helper: JSON text
│       ├── LogoColors.java             ← Shuffles a game's logo each time it loads
│       ├── PlatformTest.java           ← JUnit 5 tests for the platform
│       ├── Player.java                 ← What every game knows about a player
│       ├── PlayerColors.java           ← The 30 icon colours, in stages of 6
│       ├── PlayerStatus.java           ← A player's row on the host page
│       ├── Request.java                ← What a phone sent
│       ├── Resources.java              ← Reads the program's own files
│       ├── Response.java               ← What goes back to a phone
│       ├── Room.java                   ← One group: its code, everyone who has joined, and its game
│       ├── Rooms.java                  ← Every room on the server, and the online limits
│       ├── StayAwake.java              ← Laptop: keeps it awake while the game runs
│       ├── Text.java                   ← Small helper: tidying typed text and initials
│       └── web/
│           └── index.html              ← The page: start page, player screens and host page, with the building blocks
├── .github/
│   └── workflows/
│       └── release.yml                 ← Makes the laptop apps on GitHub for every release
├── .dockerignore                       ← Used by Render (what the build needs)
├── .gitignore                          ← Used by GitHub
├── Dockerfile                          ← How Render builds and runs the online version
├── LICENSE                             ← MIT license
├── README.md                           ← Read this for instructions
├── build-app.sh                        ← Builds the laptop app (with Java and cloudflared inside)
└── render.yaml                         ← Render's settings (one free web service)
```

---

## Putting It Online (Render)

The online version runs on [Render](https://render.com)'s free plan, built straight from the GitHub project. Nobody needs a laptop, and nobody installs anything.

### One-Time Setup

1. Put the project on GitHub (it can be private).
2. Sign up at render.com with your GitHub account.
3. Choose **New → Blueprint** and pick the repository. Render reads `render.yaml` and sets up one free web service built from the `Dockerfile`. (Or **New → Web Service**, pick the repository, choose **Docker** and the **Free** plan.)
4. Render gives the website its address, e.g. `https://party-games.onrender.com`. That's the link to share.

From then on, every change pushed to GitHub updates the website by itself.

### What the Free Plan Means

- **Sleeping:** with no visitors for 15 minutes, the website goes to sleep. The next visit wakes it in about a minute (Render shows a loading page meanwhile). During a game it never sleeps, because phones are always in touch.
- **Data:** the free plan includes a monthly amount of data sent out, shown under **Monthly Included Usage** on Render's Billing page (reported as 5 GB in 2026). A six-player game uses roughly 20-25 MB an hour, so 5 GB is about **200 hours of six-player games a month**, shared by every group using your website (three groups at once get about a third each). It depends mostly on how big people's photos are.
- **Don't add a payment method** to the Render account if it should stay free: when the month's data runs out, Render bills extra data to a saved payment method. With none saved, it pauses the website until the next month instead.
- **Hours:** the free plan has 750 hours a month, more than a whole month of running, and sleeping doesn't use them up.
- **Restarts:** games aren't saved. If Render restarts the website (rare), games in progress end, and everyone starts a new one.
- **Your own copy:** anyone can set up their own website from the same GitHub project (their own Render account, their own 5 GB).

### Rooms and Limits

Each host gets a **room** with a 4-letter code (e.g. `KQXT`), so many groups can play at once. Codes have no vowels, so they never spell words. The join link is the website's address with the code, e.g. `https://party-games.onrender.com/KQXT/`, and the QR code includes it, so players never type the code unless they want to. A wrong or finished code shows "No game with code KQXT", with **Back to the start**.

Because the website is on the open internet, it has limits (in `platform/Rooms.java`):

| Limit | Value |
|---|---|
| Rooms open at once | 40 |
| Players per room (including the wait list) | 24 |
| New rooms from one internet address | 6 every 10 minutes |
| An empty room closes after | 15 minutes with nobody on it |
| Any room closes after | 3 hours with nobody using it |
| Requests from one internet address | 1500 a minute (a whole Wi-Fi can share one address) |
| Uploaded image | 3 MB (phones shrink images to about 100 KB first) |

---

## Hosting From a Laptop (Cloudflare)

The laptop version is the backup if the website is ever down: the same game, run on a laptop from the downloadable app or IntelliJ, with a free Cloudflare Quick Tunnel so players can join from any connection (mobile data, school Wi-Fi, another network). No Cloudflare account is needed.

### One-Time Setup

The downloadable app already has `cloudflared` inside it, so this is only for running from IntelliJ. Install `cloudflared`:
- Windows: in Command Prompt, run `winget install --id Cloudflare.cloudflared`, then restart IntelliJ.
- Mac: `brew install cloudflared`.

### What Happens When You Run It

1. The server starts, on this laptop only: it only answers the laptop itself, and players come in through the Cloudflare link. Nobody on the same Wi-Fi can get in around it.
2. The laptop's default browser (Chrome, Safari, Edge...) opens the **host page**. The Run window also prints its address, in case it doesn't open.
3. The host page says "Starting the internet link…", then "Checking the internet link works…" while the laptop makes sure the new address really works, so nobody scans it too early. Then the QR code appears, with an address like `https://seasonal-deck-organisms-sf.trycloudflare.com/KQXT/`. The address is random and changes every time you start, so have people scan the QR code.
4. The laptop and its screen stay awake while the game runs (Mac: `caffeinate`; Windows: a hidden PowerShell that turns on the "keep awake" setting video players use; Linux: `systemd-inhibit`). The Run window says "Keeping this laptop and its screen awake..." when it works. Closing the lid still sleeps most laptops, and a screen that stays on uses more battery, so plug in for long games.

- **The laptop needs internet** for the link to work. There's no same-Wi-Fi option any more.
- **If the link doesn't start** (cloudflared not installed, no internet, or no answer within 30 seconds), the host page says why in orange, with **Try again**. Testing on the laptop itself still works meanwhile.
- **Anyone with the address can join**, so only share it with your group. You can kick anyone from the host page.
- **Closing the host page's tab doesn't stop the game.** Open the host page's address again to get back to it.
- **To stop**, press **End session** on the host page (it asks first): every phone shows "Game closed", the link stops and the program closes. On Windows, closing the app's black window also stops it. IntelliJ's red stop button also works, but may leave a `cloudflared` running in Task Manager (harmless, and you can end it there).
- **Opening it twice** starts a second, separate game (on port 7070). Press **End session** on the one you don't want.

### The Downloadable App

Each release on GitHub has four downloads. Each is the whole game plus its own Java and `cloudflared`, so the laptop doesn't need either installed:

| Download | For |
|---|---|
| `PartyGames-Windows.zip` | Windows 10 and 11 |
| `PartyGames-Mac-Apple-Chip.zip` | Macs from late 2020 on (M1, M2, M3...). Check in the Apple menu → **About This Mac**: "Chip" means this one |
| `PartyGames-Mac-Intel.zip` | Older Macs ("Processor ... Intel") |
| `PartyGames-Linux.tar.gz` | Linux (64-bit) |

Each is about 50 MB to download.

- **Windows:** unzip it (right-click → **Extract All**), then open the `PartyGames` folder and double-click **PartyGames.exe**. A black window opens with the host page's address. Keep it open while you play.
- **Mac:** double-click the zip to unzip it, and drag **PartyGames** into **Applications**. Then open it from there.
- **Linux:** unpack it (`tar -xzf PartyGames-Linux.tar.gz`) and run `PartyGames/bin/PartyGames`.

### Opening It the First Time

The app isn't signed (Apple and Microsoft charge for that), so the first time, the laptop asks whether you trust it:

- **Windows:** "Windows protected your PC" → **More info** → **Run anyway**.
- **Mac:** it says the app can't be checked. Click **Done**, then open **System Settings → Privacy & Security**, scroll down and click **Open Anyway** next to PartyGames, and confirm. After that it opens normally.
- **If the Mac's internet link says it didn't start**, the Mac may be blocking the `cloudflared` inside the app. In Terminal, run `xattr -dr com.apple.quarantine /Applications/PartyGames.app`, then open the app again.

### Making a Release

GitHub builds the apps for you (GitHub Actions, free):

1. On the project's GitHub page, click **Releases → Draft a new release**.
2. Under **Choose a tag**, type a new version like `v1.0.0` (numbers only, starting at 1), and give the release a title.
3. Click **Publish release**.
4. Open the **Actions** tab to watch: four builds run (Windows, both Macs, Linux), about 5 minutes. When they finish, the four downloads are attached to the release, under **Assets**.

- To try a build without making a release, open **Actions → Build the laptop apps → Run workflow**. The downloads appear at the bottom of that run's page.
- Each build uses the newest `cloudflared` at that moment.
- `build-app.sh` also works on its own, on the computer it's run on (`bash build-app.sh`, needs Java 21). The download appears in `dist/`.

### Settings You Might Change

| Setting | What it does |
|---|---|
| `Main.TITLE` | The name on the start page and game picker (`"PARTY GAMES"`) |
| `Main.PORT`, `Main.BACKUP_PORT` | Laptop: 80, and 7070 if 80 is taken |
| `Main.USE_INTERNET`, `Main.CLOUDFLARED` | Laptop: the internet link on or off (off: only the laptop itself can join, for testing), and where cloudflared is |
| `Main.OPEN_BROWSER` | Laptop: open the host page by itself |
| `HeadbandsGame.TITLE` | Headbands' big title (`"HEADBANDS"`; anything else replaces the logo with plain text) |
| `HeadbandsGame.minPlayers` | Players needed to start (2, can't go lower) |
| `HeadbandsGame.guessDelayMs` | The countdown after everyone has tapped (3000 = 3 seconds) |
| `TRANSITION_MS` in `platform/web/index.html` | How long loading screens show (2000 = 2 seconds) |
| `Rooms.MAX_ROOMS` and the other limits in `platform/Rooms.java` | Online limits (see above) |

---

## The Host Page

Both versions use the same host page (`/KQXT/host`). It only works on the device that started the room: the room's secret host key arrives after the `#` in the address (which browsers never send anywhere) and is kept on that device, so refreshing still works. On any other device it says "Only the device that started game KQXT can use its host controls."

From top to bottom:
- **Scan to join:** the QR code, the room's code (online), the address to type, and **Copy link**. On the laptop, the internet link's progress or problem shows here, and a small line gives the address for testing on the laptop itself.
- **The game picker** (before a game is picked): each game's logo, **Description:** and **Play**.
- **The status line**, e.g. "Game in progress - Round 2 of 5".
- **Buttons:**
  - **Sound**: the small square speaker, always first: **green with sound waves** = on, **grey with an X** = off. Tap to switch (no "are you sure?"). When it's on, every phone and the host page play a soft five-note chime when a turn timer runs out (see [Chime](#chime)). It's the room's, so it stays as set after Change game.
  - The game's own buttons (Headbands: **New theme**, **End round**), each asking first.
  - **End game** (red) is always there and always works. During a game it shows everyone the final scores; if people are guessing at that moment, the round is counted first (like End round), so nobody loses points they already earned. On the final scores it sends everyone back to the lobby. In the lobby it resets everything, as a clean slate if something ever gets stuck.
  - **Change game** (grey, lobby only) goes back to the game picker. Everyone stays joined (scores start over), and their phones say "The host is choosing a game". It's hidden during a game, so nobody gets pulled out mid-round.
- **Players (n):** everyone who has joined, with their icon, name and what they're doing (e.g. "Finding image - done" or "Wait list"), shaded green or red like their tile. A player whose phone has gone quiet (screen locked, page closed, lost connection) gets an orange edge and "(offline)". The red **✕** kicks them after you confirm: the round carries on without them, and if they were the one everyone was waiting on, the game moves on. Their phone shows "Removed by the host", then goes back to the name screen so they can join fresh.
- **Join as a player** opens the player screen in the same browser (the gear there has **Open host controls** to come back), and on the laptop, **End session**.

**If players leave:** if fewer than 2 players are left, the game ends (final scores, or the lobby if the final scores are already showing). If nobody is left, it goes straight back to the lobby.

**Joining mid-game:** anyone who joins during a game goes on a waiting list and joins when the next round starts (or when the game ends). Joining while themes are being typed puts you straight in.

---

## What Players See

These features are part of the platform, so every game gets them.

### Joining

- **Name and colour:** the join screen, **Create player profile:**, asks players to **Enter name:** and **Pick colour:** (or leave it on **Random**, the ? swatch). Above **Join** is a checkbox, **Show How to play popups** ("You can change this later in Settings."), unticked to start, since players found the popups intrusive. Tapping the words ticks it too. It's the same switch as the Settings toggle, so changing one changes the other.
- **Player icons:** everyone has a coloured circle with their initials, on every phone screen and on the host page. Initials are the first letter of the first word plus the first letter of the last word: John is **J**, John Smith is **JS**, John Smith Clark is **JC**. Colours unlock in stages of 6 (red, orange, yellow, green, blue and purple first, then the next 6 once those are taken, up to 30), and no two players share a colour until all 30 are taken. Colours aren't saved: in a new room, everyone picks fresh. The colours are in `platform/PlayerColors.java`.
- **Rejoining:** if a phone closes the tab or switches browsers, type the same name again. Once the old connection is offline (5-15 seconds after it went quiet, the same moment the host page's row turns orange), you get your spot back with your score. An orange popup asks first: **"Ann is in this game"**, with **Continue** and **Rename**, so nobody takes someone else's spot by accident. Until then, the name counts as taken.
- **Built-in app browsers:** apps like Instagram, Snapchat, Facebook, TikTok and some QR scanners open links in their own browser, which often can't upload photos. The game first tries to switch to Chrome (Android) or Safari (iPhone) by itself. If the app blocks that, the join screen becomes "Open this game in your browser:" with **Open in Chrome / Safari**, **Copy link** and instructions. A small "Continue anyway" link is there in case a normal browser is mistaken for an app's. Anyone already playing in one sees an orange note on the upload screen.

### The Top Bar

After joining, the top of the screen has: **Leave** on the left, the **(Timer)** in the middle, and **(Notes) | gear | your icon** on the right.
- **Leave** (red pill) quits after confirming. The game carries on without them, the same as being kicked.
- **Timer** appears only when the game turns it on (in Headbands, while guessing in a timed game). It's one shared countdown: anyone can tap it to start, and every phone shows the same time. It counts in seconds ("45") for 60 seconds or less, and in minutes and seconds ("1:30") for anything longer. Colours: **blue with an hourglass** = tap to start, **yellow** = counting down, **orange** = less than 1/6 of the time left, **red "0"** = time's up (for 2 seconds, then back to blue). Meanwhile, a red-tinted line right below it says **"Time's up!"** (Headbands: "Time's up! Next player's turn."). It sits a little left of the middle, centred in the gap between Leave and Notes, so even "9:59" never touches the buttons. Tapping it while it runs asks **"Stop the timer?"** (**Stop** in red, **Keep going** in grey).
- **Your icon** (at the far right, with a white ring) opens **Edit player profile**, any time, even mid-round, to change your name or colour. Renaming is blocked only if someone here has that name.
- **Notes** (grey book) appears only when the game allows it (in Headbands, while guessing). It opens a full-screen private notepad; close it with the ✕ in the corner, like the other popups (the top bar hides meanwhile). Typing saves by itself. Notes stay on that phone only, never sent to the server, survive the screen locking or a reload, and empty when that stage ends (the notepad closes by itself if it's open). It fits the part of the screen above the keyboard, so the ✕ can't slide off while typing.
- **Gear** (grey) opens **How to play:** for the current screen (its short name next to the heading in grey, e.g. "How to play: Guessing", then numbered points), and below it, in its own block, **Settings:** with toggle buttons (solid green with ✓ = on):
  - **How to play popups:** whether the How to play popup opens by itself at each new stage. Off to start, unless ticked on the join screen. The gear always shows the current stage's How to play either way.
  - **Loading screens:** whether the title screens between stages show. Off also skips the theme wheel; "Removed by the host" and "You left the game" still show, because they explain why you're back at the start. It only affects that phone, and the game never waits for loading screens either way.
  - **Sounds** (on to start with): whether this phone plays the chime (see [Chime](#chime)).
  - **Keep screen on** (on to start with): the phone's screen doesn't turn off while you're in a game (joined or on the waiting list), so nobody misses their turn or has to unlock to see the images. It uses the browser's own "keep screen on" feature (Screen Wake Lock), which browsers only allow on secure (https) links, as the website and the Cloudflare link are. (If a browser can't do it, the setting is hidden.) If a phone refuses (e.g. battery saver), the screen also just sleeps as normal. It lets go when you leave, are removed, the game ends, or you switch to another app (and comes back when you return). Pressing the power button still locks the phone as usual.
  - **Open host controls** (only on the host's device): back to the host page.

  Settings last for that visit only (they survive a reload, but a new visit starts with everything on), so someone coming back months later isn't stuck with old choices.

### Loading Screens and Instructions

- **Loading screens:** between stages, each phone shows a 2-second full-screen title so everyone notices the change. Titles only, kept short: "Welcome, Ann!", "Round 2", "Time to guess!", "Round over!", "Game over!".
- **How to play popups:** each stage opens with short numbered instructions, "How to play: Lobby" and so on, for players who ticked **Show How to play popups** when joining or turned it on in Settings. Tap **✕** to close. Reloading the page doesn't bring back one you already closed.

### Chime

When something should chime (in Headbands, a turn timer running out), every phone and the host page play a soft five-note chime at the same moment: G, C, E, G, C, rising and landing on the high C, like a gentle music box, under 2 seconds. The browser makes it (no sound file): each note starts and ends with a short, smooth fade, so there are no clicks. It plays if the host's **Sound** switch is on and the phone's own **Sounds** setting is on. Phones only allow sound after a tap on the page (everyone taps Join anyway), iPhones on silent stay silent, and it plays at the phone's media volume. A game makes it happen with `room.chime()`.

### Staying Connected

- **Changes show up straight away:** each phone asks the server for news, and the server holds the question until something changes (or 8 seconds pass), so a tap on one phone shows on the others the moment it happens, and almost nothing is sent while nothing happens. A phone waiting for news counts as online.
- **Screens timing out and switching apps:** players can let their screen lock, switch to other apps (like Google Images or the photo gallery), or lose signal for a bit, without it affecting the game. They're never removed for being away. The page catches up the moment they come back, taps made on a weak connection are retried automatically, and a retried tap can't undo itself. Two people pressing the same button at once is fine too.
- **Closed games and old tabs:** when the host ends the session (laptop), every phone shows a black "Game closed" screen within a few seconds (it reconnects by itself after a short drop). A room that has closed (online) or a wrong code shows "No game with code KQXT" with **Back to the start**.
- **Kept on the phone:** the page and the game's files are kept on the phone and only downloaded again when they change, and everything is sent compressed.
- **Tap to enlarge:** tap any picture to see it full screen, and tap again to close. Picture tiles show a small copy (quick to load, little data); tapping one loads the full image.

---

## Headbands

Everyone can see your image except you. Ask yes or no questions and guess it!

### Two Game Modes

Picked in the lobby; the mode stays the same every round until the game ends.
- **Themed Game:** everyone suggests a theme → one is picked at random → everyone finds an image → guess → reveal.
- **No Theme Game:** everyone finds an image → guess → reveal. There are no themes anywhere.

**Each turn:** whoever presses Start picks how long a turn is: a number, then **questions**, **seconds** or **minutes** from the list. Blank means the grey suggestion (5 questions, 60 seconds or 1 minute).
- **Questions** (the default, 5): ask up to that many yes/no questions on your turn. A guess counts as one. Allowed: 1 to 20.
- **Seconds / minutes:** the shared **timer** appears in the top bar while guessing. Tap it at the start of your turn and ask questions and make guesses until it runs out. Got it! and Forfeit don't stop it. Allowed: 10 seconds to 9:59. Whole numbers only.
- The box keeps itself within the limits, with a short note saying what changed (e.g. "Timer set to 9:59 (the most allowed)."). A number that's too big is lowered as you type (15 minutes becomes 599 seconds, shown as 9:59, and the list switches to seconds). Decimals are rounded down as you type, like a floor (4.7 becomes 4; digits typed right after are ignored, so 4.75 stays 4). A number that's too small is fixed when you leave the box, since fixing it while typing would turn the "4" of "45" into 10 (a number under 1, like 0.5, becomes 1, then the usual limits apply). Picking a different unit checks the number again. The note goes away when you type again. Start always works on the first tap.

**Game length:** **Number of rounds** is optional. Blank means play until the host presses End game. Allowed: 1 to 99 whole rounds, and the box keeps itself within that like Each turn: decimals are rounded down as you type (2.5 becomes 2), more than 99 is lowered to 99 straight away, and 0 is cleared when you leave the box (blank already means no limit), each with a short note. Otherwise players see the last round's reveal, then **See final scores**.

**The line under the logo** shows the round and the turn rule: "Round 2 · 5 questions per turn", "Round 2 of 5 · 1 question per turn", "Round 2 of 5 · 45 seconds per turn" (60 seconds or less), or "Round 2 of 5 · 1:30 minutes per turn" (over 60 seconds, whichever unit was picked).

**The lobby** has two blocks: **Game setup:** (Each turn and Number of rounds, one per row, and the **Start Themed Game** / **Start No Theme Game** buttons), then **Players (n):** with everyone who has joined.

### A Round, Step by Step

1. **Suggest a theme** (Themed Game only): everyone types a theme and taps Submit. Below, **Players (n):** shows everyone with a green ✓ once they've submitted (and their score), so you can see who you're waiting on.
2. **Theme wheel:** the loading screen "Picking a theme…" spins through everyone's suggestions (no names; those come at the end of the round). Like a real wheel, the suggestions go round in the order people submitted them, the same list repeating, so it's clearly everyone's themes in a row. It slows down and lands on the theme, which turns purple. It's only a picture: the server picks the theme first. A theme suggested twice is in the list twice (it had twice the chance). It lasts about 3.7 seconds (`WHEEL_SPIN_MS` and `WHEEL_REST_MS` in `platform/web/index.html`).
3. **Find an image:** each player is told who to find an image for (never themselves), in a yellow box, plus the theme in a purple box. **Search Google Images** opens Google Images in a new tab (searching for the theme in a Themed Game). After downloading an image, they tap **Upload image** and see a preview. Before uploading, the phone shrinks the image to 800 px, plus a 320 px small copy for everyone's picture tiles, as WebP (about half the size of a JPEG that looks the same; JPEG on browsers that can't make WebP). So uploads are quick, use little data, and every phone can show them (iPhone HEIC photos included; see-through parts become white). Players can replace their image until everyone has uploaded. The same **Players (n):** block with ✓ shows who has uploaded.
4. **Guess:** everyone sees everyone's image except their own (a "?"). A yellow block says who guesses first; it goes clockwise from there. On your turn, ask your questions (up to the number set in the lobby; a guess counts as one), or, in a timed game, tap the timer and ask questions and make guesses until it runs out.
   - **Got it! / Forfeit** are toggles: tap to select, tap again to undo, or tap the other to switch. The selected one shows ✓ (Got it!) or ✕ (Forfeit).
   - **Done tiles:** once a player has picked, their whole tile is shaded (light green for Got it!, red for Forfeit). The wash is light, because people still answer questions about that image, and the text under the name says "Got it - 1st" or "Forfeited", so it doesn't rely on colour alone.
   - **Finish order** (under the buttons): everyone who got it, numbered in order, then forfeits with a red ✕ in the order they forfeited. Someone who gets it after a forfeit still goes above them. The order goes by when Got it! was last selected, so undoing and re-selecting puts you at the back. On the right of each row is their score before this round plus what this round adds right now, e.g. "4 + 3" (green; a forfeit shows a grey "+ 0"). It updates live as people tap and untap.
   - **Scores on the tiles:** each tile's name line shows the player's score, e.g. "Ben · 4". (The guessing screen has no separate players list; the tiles show everyone.)
   - **The countdown:** once everyone has picked, a solid yellow "Round ends in 3…" bar appears. Tapping during it cancels the countdown, so an accidental tap can always be undone.
   - If the first guesser leaves mid-round, a new one is picked at random.
5. **Reveal:** "Here's what everyone had:" with every image and who found it ("Image from Sam"), the theme and who chose it, then **Scores:** (the new totals), then a block with **Play another round** and **End game** (after an "End the game?" popup). After the last round, that block says "That was the last round!" with **See final scores**.
6. **Final scores:** the winner (or everyone tied), the final scores numbered so ties share a place (e.g. 1, 1, 3), and **Back to lobby**.

**Scoring:** the first to get it scores (number of players − 1), the next one less, and so on, so whoever gets it last scores 0. Forfeit also scores 0. Points are added when the round ends.

**How the lists are ordered:**

| List | Order |
|---|---|
| Lobby **Players (n):** | The order people joined |
| **Players (n):** with ✓ (theme, image screens) | Highest score first |
| Picture tiles (guessing, reveal) | The order people joined (they never move, so each image stays in the same spot) |
| **Finish order:** | Got it! by when it was last pressed, then forfeits by when they forfeited |
| **Scores:** (reveal), **Final scores:** | Highest score first |
| Host page **Players (n):** | The order people joined, then the wait list |

Score ties go to whoever reached that score first (in a round, points are added in Finish order), then join order. On **Final scores:**, tied players share a place number (1, 1, 3).

### The Host's Headbands Buttons

- **Sound** isn't Headbands' own button: it's the host page's speaker switch (see [The Host Page](#the-host-page)), and the chime plays on every phone when a turn timer runs out.
- **New theme** (purple; Themed Game only, while images are being found) picks a different theme from the suggestions, with the wheel again (leaving out the old theme), and clears any images already uploaded.
- **End round** (orange) jumps to the reveal: anyone who already pressed Got it! keeps their points, and everyone else scores 0. Use it if someone is stuck. Phones show "The host ended this round." on the reveal.

### The Logo

On phones, the HEADBANDS logo (`logo.svg`) is shuffled each time it loads: the seven cards (six colours and the dark ? card) swap places, and each little phone randomly shows Got it!, Forfeit or neither. Each little phone's screen shows two cards side by side, like two players' tiles on the guessing screen, as if both phones were in the same game of six players:
- the six colours are dealt into one imaginary 3 x 2 grid (3 rows of 2), which both phones share;
- each phone is a different player, so one card in the grid is theirs and shows as a dark **?** (their own hidden image); the two phones never have the same one;
- each phone shows one row of the grid, picked at random, so its own **?** only shows when it lands on that row (about 1 time in 3), and when both phones land on the same row they show the same colours, apart from their own **?**s.

That's 50,349,600 different-looking logos. The main design (what's written in `logo.svg`) has the dark **?** card peeking over the top of the word (like the card on your forehead that only you can't see). Its left phone shows a row without its own **?** (purple and green) with neither button selected, and its right phone shows its own **?** and blue with Got it! selected. The letters are drawn as shapes (Inter and Liberation Serif, free fonts under the SIL Open Font License), so the logo looks the same on every device.

---

## How It's Built

### How the Code Is Organised

The code is in two tiers:
- **`platform/`**: everything games share: the web server and rooms, the internet link and QR codes, joining, kicking and leaving, the host page, the chime, and the phone page around each game (top bar, popups, loading screens, building blocks).
- **`games/headbands/`**: only Headbands' own rules and screens.

The platform never mentions Headbands. A game plugs in by implementing the `Game` interface (`platform/Game.java`, which explains each method).

### Tests

Open `platform/PlatformTest.java` or `games/headbands/HeadbandsTest.java`, press Alt+Enter on the red JUnit import, choose *Add JUnit 5 to classpath*, then run it. To run them all, right-click `src` → **Run 'All Tests'**. Run them from the `PartyGames` folder (IntelliJ does this by default), since some read the game's own files. One of them starts the real web server for a moment, to check addresses, rooms, compression and the host key.

### Design Rules

These apply to every game, so they all look like one set.

#### Colours

The six theme colours are the first six player colours: red `#e5484d`, orange `#ff8a1f`, yellow `#ffd60a`, green `#2fbf71`, blue `#3b82f6` and purple `#9b5de5`. Every button and highlight uses one of them, on a dark grey background with white text. Text on top is white on the darker ones (red, blue, purple) and near-black on the lighter ones (orange, yellow, green). They're at the top of `platform/web/index.html`, used by the phones and the host page alike. A game's host buttons name their colour (`HostButton.ORANGE` and so on).

What each colour means (for buttons, toggles and indicators; it has nothing to do with players' icon colours, even where they match):

| Colour | Meaning | Rule of thumb | Examples |
|---|---|---|---|
| Blue | Go / your main action | Tap this to move forward | Join, Submit, Play, Upload image, Continue, Back to lobby, the timer (tap to start) |
| Green | Done / yes / working | This went well, or is on | Got it!, done rows on the host page, a setting that's on (e.g. the Sound speaker), ✓ |
| Red | Stop / remove / end | This ends or takes something away | Forfeit, Leave, kick X, End game, the timer at 0 and "Time's up!", Stop (the timer), errors |
| Yellow | Spotlight / look now | This is about you, right now | You guess first!, You're finding an image for, the countdown, the running timer, the winner |
| Orange | Heads-up / caution | Something changed, or might not work | The timer's last 1/6, Host picked a new theme, The host ended this round, "Ann is in this game", built-in browser warning, End round, the internet link starting or failing (and Try again), offline players, Lost connection |
| Purple | Theme / game flavour | This is about the game's content or mode | Start Themed Game, theme boxes, the theme wheel, New theme |
| Grey | Quiet / back / off | Secondary, cancel, or not active | the Sound speaker when off, Change game, Join as a player, Copy link, Rename, popup ✕, Stay, the gear, the Notes button, any button that can't be pressed yet |

**Solid = tap it, tint = information.** Buttons are solid colour. Coloured blocks that are just information (notices, spotlight banners, coloured boxes and strips, the host page's player rows) are tinted: a faint wash of their colour, a border in the full colour, and white text (or a heading in the colour). The one exception is the yellow countdown, which stays solid because it's the one moment nobody should miss. Use the building blocks (or `--yellow-tint` and the other `--…-tint` colours).

#### Headings

- **One topic per block.** Each block (card or box) is about one thing. It either has **one heading ending in ":"** (e.g. "Players (3):", "Theme:"), or no heading because what's in it explains itself (e.g. the Got it! / Forfeit buttons).
- **Level 1** is a block's main heading, or a popup's title. **Level 2** is a smaller heading inside a block, e.g. "Enter name:" under "Create player profile:".

  | | Level 1 | Level 2 |
  |---|---|---|
  | Phones and the host page | class `h1`: bold, 1.3× text size | class `h2`: bold, normal text size |

- **Not headings** (no colon): full-screen messages (e.g. "Picking a theme…", the countdown), short status lines inside a block (e.g. "Theme sent!"), banners and notices (e.g. "You guess first!", "Ann wins!"), and questions, which keep their "?" (e.g. "Leave the game?").
- A heading can share a line with its content, e.g. "**Theme:** Animals" in the purple strip.
- A heading over something that isn't in a box (like the pictures on the reveal screen) uses `h1 section`.
- Only the first word of a heading is capitalised ("Final scores:", not "Final Scores:").

#### Logos

Every game's logo uses **Inter Black** for its name, like HEADBANDS, drawn as shapes so it looks the same everywhere. To shuffle a logo on phones, mark card faces that swap places with `data-face="card"`, shapes to recolour with `data-shuffle="card"` or `data-shuffle="screen"`, and alternatives (one kept at random) with `data-choose="name"` (see `platform/LogoColors.java`).

### Adding Another Game

1. Make a folder for it in `src/games`, e.g. `src/games/trivia`, with `package games.trivia;` at the top of its Java files.
2. Write a class that `implements Game` (see `platform/Game.java` for what each method does; `HeadbandsGame` is a full example). Give it its own player class that `extends Player` if it needs extra fields.
3. Add `phone.js` to the folder: it sets `GAME = { view(s, me) {...} }` to draw the game's screens (see the comment at the top of `platform/web/index.html`, and Headbands' `phone.js`). Build the screens from the **building blocks** below; add `phone.css` only for styles no other game would use. Optionally add `logo.svg`.
4. Add it to the `GAMES` list in `Main.java`, e.g. `TriviaGame::new`. It then shows on the game picker.

Rooms, joining, rejoining, kicking, leaving, the waiting list, the host page, the QR code, the internet link, the top bar, popups, loading screens and the chime all work for the new game automatically, on the website and the laptop.

### Building Blocks

Every game's phone screens should be made from these shared pieces. They live in `platform/web/index.html` (styles under "BUILDING BLOCKS" in its `<style>`, helpers under "BUILDING BLOCKS" in its script). Headbands' `phone.js` uses all of them, so it's a good example.

**Given to every game automatically:** the top bar (Leave, the timer and Notes if the game turns them on, the gear, your icon), Edit player profile, player icons, loading screens, instructions popups, the chime, the host page, and the "game closed" screen.

**Basics**

| Block | How to use it |
|---|---|
| Card (a dark block) | `card(html)` |
| Headings | `<p class="h1">Players:</p>` (level 1), `<p class="h2">Colour:</p>` (level 2); over pictures: `<p class="h1 section">…</p>` |
| A player's icon and name | `who(s, i, before, after)` (adds "(you)" for you; before/after are optional, e.g. a score after); just the icon: `icon(player)` |
| Players in score order | `ranked(s)` gives `[{ p, i }]`, best first (ties: whoever got there first) |
| Buttons | `<button>` (blue, main action), `class="good"` (green), `class="bad"` (red), `class="alt"` (purple), `class="orange"`, `class="secondary-btn"` (grey); greyed out with `disabled` |
| Orange notice | `<div class="notice">The host picked a new theme.</div>`; yellow good news: `class="notice yellow"` |
| "Are you sure?" popup | `askConfirm({ title, text, yes, yesClass: 'bad', no, tone: 'orange', tag }, onYes, onNo)`. Never the browser's own confirm box, which shows the web address. `closeAsk(tag)` closes it without an answer (e.g. when the game moves on) |
| Shared timer | give `GAME` a `timer(s)` that returns `{ seconds, left, zero, done }` while the timer should show (seconds = full time, left = milliseconds left or -1 when not running, zero = true while it shows "0", done = the line shown below it meanwhile, default "Time's up!"), or null. Tapping it posts `/timer/start` and `/timer/stop`, which the game handles. Headbands' `HeadbandsGame` shows the server side |
| Chime | call `room.chime()` from the game (Java), e.g. when a timer runs out: every phone and the host page chime (if the Sound switch and each phone's Sounds setting are on) |
| Notes button | give `GAME` a `notes(s)` that returns a name (e.g. `'round 3'`) while notes are allowed, or null |
| Instructions | give `GAME` a `help(s, me)` that returns `{ key, title, items: [...] }` for the current screen; title is one short word, shown as "How to play: Lobby" |
| Loading screens | give `GAME` a `transition(o, s)` that returns `{ title }` when the screen should announce a change (old state `o`, new state `s`), or null |

**Coloured blocks** (information, so tinted)

| Block | How to use it |
|---|---|
| Spotlight banner (yellow, pulsing): "it's you, right now" | `<div class="spotlight">You guess first!</div>` |
| Small spotlight: news about someone else | `<div class="spotlight small">${icon(p)}Ben guesses first…</div>` |
| Coloured box: a heading and something big | `<div class="box yellow"><p class="h1">You're finding an image for:</p><div class="box-big">Ben</div></div>` |
| Strip: heading and content on one line | `<div class="strip purple"><span class="h1">Theme:</span> Animals</div>` |

Box and strip colours: `yellow`, `purple`, `orange`, `green`, `blue`, `red`.

**Game pieces**

| Block | How to use it |
|---|---|
| Toggle buttons (outlined, solid once picked) | `<button class="good toggle on">✓ Got it!</button>`, `<button class="bad toggle">Forfeit</button>` |
| Countdown bar (solid yellow, ticks by itself) | `countdownBar(ms, "Everyone's in!<br>Round ends in", 'Tap a button below to change your mind.')` |
| Scores block | `scoresCard(s, note)`; note is an optional small grey note after the heading |
| Players block, "Players (n):" | `playersCard(s, p => p.done, note)` adds a ✓ for anyone done; `playersCard(s, null)` is just names and scores |
| Ordered list (numbered, then red ✕ for anyone out) | `card('<p class="h1">Finish order:</p>' + orderList(s, rankIndexes, outIndexes, 'Nobody yet', right))`; `right(i)` is optional HTML at the far right of each row, e.g. points |
| Picture grid | `<div class="grid">` + `tile(s, p, i, media, tag, shade)` for each player + `</div>`; media is an `<img>` (or `'<div class="hidden">?</div>'`), tag is the small grey line, shade is `'yes'` (green), `'no'` (red) or nothing, and an optional last argument goes after the name (e.g. `' · ' + p.total`). Tapping a picture enlarges it; so does any `<img class="zoomable">` |
| Wheel (a loading screen that lands on a random pick) | return `wheelTransition('Picking a theme…', choices, winner)` from `GAME.transition`; the choices go round in the order given, and the server picks the winner first |
| Final scores screen | `finalScreen(s, '<button onclick="backToLobby()">Back to lobby</button>')`: winner banner, numbered final scores, then your button(s) in their own block |


**Still in Headbands for now:** the lobby (Players list, Each turn / Number of rounds, Start buttons), the rounds limit and the server side of the timer. They'll move to the platform when the second game is built, once it's clear what a shared lobby needs.

---

## Acknowledgements

This project was developed with the assistance of generative AI.

---

## License

MIT License — see [LICENSE](LICENSE) for details.

Copyright (c) 2026 Tyler Bignell

The QR code library in `src/io/nayuki/qrcodegen/` is by Project Nayuki and has its own MIT license (see the notice at the top of those files). The fonts drawn in the logo, Inter and Liberation Serif, are under the SIL Open Font License. Neither is covered by this license.

The downloadable apps also include two programs that aren't part of this project and keep their own licenses: `cloudflared` by Cloudflare (Apache License 2.0, included as `cloudflared-LICENSE.txt`) and a Java runtime from Eclipse Temurin (GPL v2 with the Classpath Exception, notices in its `legal` folder).
