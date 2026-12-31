# Party Games

Party games you play on your phone's browser, with nothing to install. One person hosts, and everyone else scans a QR code to join. There are two games: **Headbands** and **MAP QUIZ**.

**Play now:** [party-games-rv3m.onrender.com](https://party-games-rv3m.onrender.com)

---

## Quick Start

1. **Host:** open [party-games-rv3m.onrender.com](https://party-games-rv3m.onrender.com) on any phone or computer and tap **Host a game**. If nobody has played for a while, it takes about a minute to wake up.
2. **Everyone else:** scan the QR code, or open the website and type the 4-letter code.
3. **Pick a game:** tap the **Headbands** or **MAP QUIZ** logo.
4. **Playing too?** Tap **Join as a player**. On your player screen, the blue **Host** button (top left) takes you back to the host page.

Headbands needs at least 2 players. MAP QUIZ works with 1 or more. Up to 24 people can play on the website, or 30 on a laptop.

---

## Headbands

Everyone can see your image except you. Ask yes-or-no questions to guess it.

### How a Round Works

1. **Set up:** choose how long each turn is (a number of questions, or a timer) and how many rounds to play. Then start a **No Theme Game** or a **Themed Game**.
2. **Theme** (Themed Game only): everyone suggests a theme, and a wheel picks one.
3. **Find an image:** you're told who to find an image for. Tap **Search Google Images**, save an image, then tap **Upload image**.
4. **Guess:** take turns asking yes-or-no questions about your image. Tap **Got it!** when you know it, or **Forfeit** to give up.
5. **Reveal:** see what everyone had and the new scores, then play another round or end the game.

### Scoring

The first person to get it scores the most points, the next a little less, and so on. The last person to get it, and anyone who forfeits, scores 0.

### Tips

- **Tap a picture** to see it bigger.
- **The notes button** (the book) is a private notepad for keeping track of your answers.

---

## MAP QUIZ

Name countries (or US states) on the map. Each one you get fills in with your colour.

### Setting Up

Choose a timer (1 to 15 minutes), solo or 2 to 6 teams, a region (the world, a continent, the United States, or Random), and scoring (1 point per country, or by land area). Then start a **Classic Game** or a **Clue Game**. In a team game, tap a team to join it, or **Shuffle teams**. At the end of a team game, **Same teams as last game** sets up the next one with the same teams.

### Classic Game

Type any country on the map. The first person to name it colours it in. Capitals, accents and small typos don't matter.

### Clue Game

One country at a time, with up to three clues 10 seconds apart (the last is its flag). The first to name it colours it in. If nobody gets it, or everyone taps **Skip**, it turns black.

### Ending

The game ends when time runs out, every country is found, or everyone taps **Ready to end**. On the final map, tap any country to see its name and who found it.

### Tips

- **Pinch the map** (or use your mouse wheel) to zoom, and drag to move it. **⤢** zooms back out.
- **The countries that count:** the 193 UN members, plus Vatican City, Palestine, Kosovo, Taiwan and Western Sahara (198 in all). The US map has the 50 states.

---

## Hosting

The host page has the QR code to join, the controls, and everyone who has joined. The less obvious buttons:

| Button | What it does |
|---|---|
| Speaker | Turns the timer chime on or off on every phone |
| **End game** | Shows the final scores (then **Back to lobby**). Always works, even if something gets stuck |
| **Pick different game** | Goes back to choosing a game (in the lobby) |
| **TV screen tab** | Opens a page to cast to a TV: the game, the QR code, the timer and the scores, plus the session scores between games |
| **✕** next to a player | Removes them from the game |

Scores across the whole session are under the trophy next to **Players**. If someone leaves, they can join again with the same name to get their scores back.

---

## If the Website Is Down

You can host from a Windows, Mac or Linux laptop instead. Players join the same way, from any Wi-Fi or mobile data.

1. Download the file for your laptop from the [latest release](https://github.com/TylerBignell/Java-PartyGames/releases/latest):

   | Download | For |
   |---|---|
   | `PartyGames-Windows.zip` | Windows 10 and 11 |
   | `PartyGames-Mac-Apple-Chip.zip` | Macs with M1, M2, M3... (Apple menu → About This Mac says "Chip") |
   | `PartyGames-Mac-Intel.zip` | Older Macs with an Intel processor |
   | `PartyGames-Linux.tar.gz` | Linux |

2. Unzip it and open **PartyGames**. On Windows, it's `PartyGames.exe` in the `PartyGames` folder. On a Mac, drag it into Applications first.
3. The host page opens in your browser. The QR code appears after about 10–30 seconds.
4. When you're done, press **End session for everyone** on the host page.

**The first time,** your computer asks whether you trust the app, because it isn't signed:
- **Chrome blocks the download:** press Ctrl + J (Mac: ⌘ + Shift + J), click **⋮** next to the file and choose **Keep**.
- **Windows:** "Windows protected your PC" → **More info** → **Run anyway**.
- **Mac:** click **Done**, then go to **System Settings → Privacy & Security** and click **Open Anyway**. If the QR code never appears, open Terminal, run `xattr -dr com.apple.quarantine /Applications/PartyGames.app`, and open the app again.

---

## Running Your Own Copy

You need Java 21 or newer.

1. Download or clone this repository, and open the folder in IntelliJ. If `src` isn't blue, right-click it → **Mark Directory as → Sources Root**.
2. Install `cloudflared`, which makes the link players use: on Windows, `winget install --id Cloudflare.cloudflared`; on a Mac, `brew install cloudflared`.
3. Run `src/Main.java`. The host page opens in your browser.

To test on your own, open the `http://localhost/...` address printed in the Run window in 2 or more browser tabs.

---

## How It's Built

Java 21 with no libraries, apart from a QR code generator. The phones run a plain web page served by the Java program.

```
├── src/
│   ├── Main.java                  ← Starts the program, with the list of games (run this)
│   ├── games/headbands/           ← Headbands' rules (Java) and screens (phone.js, phone.css, logo.svg, screen.svg)
│   ├── games/mapquiz/             ← MAP QUIZ: rules, maps, countries, clues and flags
│   ├── io/nayuki/qrcodegen/       ← QR code library by Project Nayuki
│   └── platform/                  ← What every game shares: the server, rooms, host page, scores and internet link
│       └── web/index.html         ← The page phones, the host and the TV see, and its building blocks
├── .github/workflows/release.yml  ← Builds the laptop apps for each release
├── build-app.sh                   ← The steps for building a laptop app
├── Dockerfile, render.yaml        ← How Render builds and runs the website
└── LICENSE
```

- **Adding a game:** make a folder in `src/games`, write a class that implements `platform/Game.java` (each method is explained there), add a `phone.js` for its screens, and add it to the `GAMES` list in `Main.java`. `HeadbandsGame` is a full example.
- **Tests:** `PlatformTest.java`, `HeadbandsTest.java` and `MapQuizTest.java`, using JUnit 5. Right-click `src` → **Run 'All Tests'**.
- **Releases:** publishing a release on GitHub builds the four laptop downloads automatically.

---

## Acknowledgements

This project was developed with the assistance of generative AI.

---

## License

MIT License — see [LICENSE](LICENSE) for details.

Copyright (c) 2026 Tyler Bignell

The QR code library in `src/io/nayuki/qrcodegen/` is by Project Nayuki and has its own MIT license. The fonts drawn in the logos, Inter and Liberation Serif, are under the SIL Open Font License. MAP QUIZ's maps come from Natural Earth (public domain) and us-atlas by Michael Bostock (ISC License), and its flags from flag-icons (MIT License) and us-state-flags by Foxsense Innovations (ISC License); see `src/games/mapquiz/flags/NOTICE.txt`. The laptop apps also include `cloudflared` by Cloudflare (Apache License 2.0) and a Java runtime from Eclipse Temurin (GPL v2 with the Classpath Exception), each with its own license notice inside the app.
