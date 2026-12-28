# Party Games

Party games you play on your phone's browser, with nothing to install. One person hosts, and everyone else scans a QR code to join. Right now there's one game, **Headbands**.

**Play now:** [party-games-rv3m.onrender.com](https://party-games-rv3m.onrender.com)

---

## Quick Start

1. **Host:** open [party-games-rv3m.onrender.com](https://party-games-rv3m.onrender.com) on any phone or computer and tap **Host a game**. If nobody has played for a while, it takes about a minute to wake up.
2. **Pick a game:** pick **Headbands** and tap **Play**.
3. **Everyone else:** scan the QR code, or open the website and type the 4-letter code.
4. **Playing too?** If you're hosting from your phone and want to play as well, tap **Join as a player**. The gear on your player screen has **Open host controls** to get back.

You need at least 2 players.

---

## Headbands

Everyone can see your image except you. Ask yes-or-no questions to guess it.

### How a Round Works

1. **Set up:** in the lobby, choose how long each turn is (a number of questions, or a timer) and, if you like, how many rounds to play. Then start a **Themed Game** or a **No Theme Game**.
2. **Theme** (Themed Game only): everyone suggests a theme, and a wheel picks one.
3. **Find an image:** you're told who to find an image for. Tap **Search Google Images**, save an image you like, then tap **Upload image**.
4. **Guess:** everyone's image shows except your own. Take turns asking yes-or-no questions about yours. When you know it, tap **Got it!**, or tap **Forfeit** to give up. Once everyone has picked, the round ends after a 3-second countdown. Tap again during it if you change your mind.
5. **Reveal:** see what everyone had and the new scores, then play another round or end the game.

### Scoring

The first person to get it scores the most points, the next a little less, and so on. The last person to get it, and anyone who forfeits, scores 0.

### Tips

- **Tap a picture** to see it bigger.
- **The timer** (in timed games) is shared: tap it at the start of your turn, and everyone sees the same countdown.
- **The notes button** (the book) is a private notepad for keeping track of your answers. Only you can see it.

---

## Hosting

The host page shows the QR code, everyone who has joined and the host buttons:

| Button | What it does |
|---|---|
| Speaker | Turns the chime on or off for everyone. The chime plays when a turn timer runs out |
| **New theme** | Picks a different theme (Themed Game, while people are finding images) |
| **End round** | Skips to the reveal. Anyone who already tapped Got it! keeps their points |
| **End game** | Shows the final scores, or goes back to the lobby. Always works, even if something gets stuck |
| **Change game** | Goes back to choosing a game (in the lobby) |
| **✕** next to a player | Removes them from the game |

Players who join partway through wait until the next round starts.

---

## Playing on Your Phone

- **Lost your spot?** If you closed the tab or switched browsers, join again with the same name to get your spot and score back. It can take a few seconds before your old spot is free.
- **Upload not working?** Apps like Instagram, Snapchat and TikTok open links in their own browser, which often can't upload photos. Open the game in Chrome or Safari instead. The game offers a button for this.
- **No sound?** Phones on silent stay quiet. Also check that **Sounds** is on in the gear's settings, and that the host's speaker is on.
- **The gear** has **How to play** for the screen you're on, and settings: instruction popups, loading screens, sounds, and keeping your screen on during the game.

---

## If the Website Is Down

You can host from a Windows, Mac or Linux laptop instead. Players join the same way, by scanning the QR code, from any Wi-Fi or mobile data.

1. Download the file for your laptop from the [latest release](https://github.com/TylerBignell/Java-PartyGames/releases/latest):

   | Download | For |
   |---|---|
   | `PartyGames-Windows.zip` | Windows 10 and 11 |
   | `PartyGames-Mac-Apple-Chip.zip` | Macs with M1, M2, M3... (Apple menu → About This Mac says "Chip") |
   | `PartyGames-Mac-Intel.zip` | Older Macs with an Intel processor |
   | `PartyGames-Linux.tar.gz` | Linux |

2. Unzip it and open **PartyGames**. On Windows, it's `PartyGames.exe` in the `PartyGames` folder. On a Mac, drag it into Applications first.
3. The host page opens in your browser. The QR code appears once the internet link is ready, after about 10–30 seconds.
4. When you're done, press **End session** on the host page.

**The first time,** your computer asks whether you trust the app, because it isn't signed:
- **Chrome blocks the download:** press Ctrl + J (Mac: ⌘ + Shift + J), click **⋮** next to the file and choose **Keep**.
- **Windows:** "Windows protected your PC" → **More info** → **Run anyway**.
- **Mac:** click **Done**, then go to **System Settings → Privacy & Security** and click **Open Anyway**. If the QR code never appears, open Terminal, run `xattr -dr com.apple.quarantine /Applications/PartyGames.app`, and open the app again.

The laptop needs to be online and stay open, so plug it in for long games.

---

## Running Your Own Copy

Anyone can run the game from the code. You need Java 21 or newer.

### On a Laptop

1. Download or clone this repository, and open the folder in IntelliJ. If `src` isn't blue, right-click it → **Mark Directory as → Sources Root**.
2. Install `cloudflared`, which makes the link players use:
   - Windows: run `winget install --id Cloudflare.cloudflared`, then restart IntelliJ.
   - Mac: run `brew install cloudflared`.
3. Run `src/Main.java`. The host page opens in your browser.

To test on your own, open the `http://localhost/...` address shown on the host page in 2 or more browser tabs. Each tab is a separate player.

### Your Own Website

Make your own copy of this repository on GitHub (**Fork**), then sign in to [Render](https://render.com) with GitHub. Choose **New → Blueprint**, and pick your copy. Render builds it from the `Dockerfile` using the free plan in `render.yaml`. Every change you push updates the website by itself.

On the free plan:
- **Sleep:** the website sleeps after 15 minutes with no visitors.
- **Data:** it includes about 5 GB of data a month, roughly 200 hours of six-player games.
- **Payment:** if you don't add a payment method, Render pauses the website when the data runs out, instead of charging you.

---

## How It's Built

Java 21 with no libraries, apart from a QR code generator. The phones run a plain web page served by the Java program.

```
├── src/
│   ├── Main.java                  ← Settings and the list of games (run this)
│   ├── games/headbands/           ← Headbands' rules (Java) and screens (phone.js, phone.css, logo.svg)
│   ├── io/nayuki/qrcodegen/       ← QR code library by Project Nayuki
│   └── platform/                  ← What every game shares: the server, rooms, host page and internet link
│       └── web/index.html         ← The page phones and the host see, and its building blocks
├── .github/workflows/release.yml  ← Builds the laptop apps for each release
├── build-app.sh                   ← The steps for building a laptop app, with Java and cloudflared inside
├── Dockerfile, render.yaml        ← How Render builds and runs the website
└── LICENSE
```

- **Two parts:** `platform/` handles everything games have in common (joining, rooms, the host page, popups, the chime), and never mentions Headbands. Each game only has its own rules and screens.
- **Adding a game:** make a folder in `src/games`, write a class that implements `platform/Game.java` (each method is explained there), add a `phone.js` for its screens, and add it to the `GAMES` list in `Main.java`. `HeadbandsGame` is a full example.
- **Tests:** they're in `PlatformTest.java` and `HeadbandsTest.java`, using JUnit 5. To run them all, right-click `src` → **Run 'All Tests'**.
- **Releases:** publishing a release on GitHub builds the four laptop downloads automatically.

---

## Acknowledgements

This project was developed with the assistance of generative AI.

---

## License

MIT License — see [LICENSE](LICENSE) for details.

Copyright (c) 2026 Tyler Bignell

The QR code library in `src/io/nayuki/qrcodegen/` is by Project Nayuki and has its own MIT license. The fonts drawn in the logo, Inter and Liberation Serif, are under the SIL Open Font License. The laptop apps also include `cloudflared` by Cloudflare (Apache License 2.0) and a Java runtime from Eclipse Temurin (GPL v2 with the Classpath Exception), each with its own license notice inside the app.

The QR code library in `src/io/nayuki/qrcodegen/` is by Project Nayuki and has its own MIT license (see the notice at the top of those files). The fonts drawn in the logo, Inter and Liberation Serif, are under the SIL Open Font License. Neither is covered by this license.

The downloadable apps also include two programs that aren't part of this project and keep their own licenses: `cloudflared` by Cloudflare (Apache License 2.0, included as `cloudflared-LICENSE.txt`) and a Java runtime from Eclipse Temurin (GPL v2 with the Classpath Exception, notices in its `legal` folder).
