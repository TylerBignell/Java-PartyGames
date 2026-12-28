# Copyright (c) 2026 Tyler Bignell
# Licensed under the MIT License - see LICENSE file for details

# Builds the laptop app for the computer it runs on (Windows, Mac or Linux), with Java and
# cloudflared inside it, so nothing else needs installing. GitHub runs this for every release
# (see .github/workflows/release.yml), but it also works by hand: bash build-app.sh
#
# Settings it reads (all optional):
#   VERSION      the release name, e.g. v1.2.0 (default 1.0.0)
#   CLOUDFLARED  which cloudflared download to bundle (default: picked for this computer)
#   DOWNLOAD     the name of the finished download (default: picked for this computer)
#
# The finished download goes in dist/.

set -euo pipefail
cd "$(dirname "$0")"

# 1. Which computer this is
case "$(uname -s)" in
    MINGW*|MSYS*|CYGWIN*) SYSTEM=windows ;;
    Darwin*)              SYSTEM=mac ;;
    *)                    SYSTEM=linux ;;
esac
if [ "$SYSTEM" = mac ] && [ "$(uname -m)" = arm64 ]; then CHIP=arm64; else CHIP=amd64; fi
case "$SYSTEM" in
    windows) CLOUDFLARED="${CLOUDFLARED:-cloudflared-windows-amd64.exe}"; DOWNLOAD="${DOWNLOAD:-PartyGames-Windows.zip}" ;;
    mac)     CLOUDFLARED="${CLOUDFLARED:-cloudflared-darwin-$CHIP.tgz}";  DOWNLOAD="${DOWNLOAD:-PartyGames-Mac.zip}" ;;
    linux)   CLOUDFLARED="${CLOUDFLARED:-cloudflared-linux-amd64}";       DOWNLOAD="${DOWNLOAD:-PartyGames-Linux.tar.gz}" ;;
esac

# the app's version must be numbers like 1.2.0 (and can't start with 0 on a Mac)
VERSION="${VERSION:-}"
VERSION="${VERSION#v}"
if ! [[ "$VERSION" =~ ^[1-9][0-9]*(\.[0-9]+){0,2}$ ]]; then
    VERSION=1.0.0
fi
echo "Building Party Games $VERSION for $SYSTEM"

rm -rf build dist
mkdir -p build/classes build/input build/app dist

# 2. Compile the game (not the tests), and copy the files phones download next to it
javac --release 21 -encoding UTF-8 -d build/classes $(find src -name "*.java" ! -name "*Test.java")
(cd src && find . -type f ! -name "*.java" | tar -cf - -T -) | (cd build/classes && tar -xf -)
jar --create --file build/input/PartyGames.jar --main-class Main -C build/classes .

# 3. Add cloudflared, its licence and this project's licence
FROM="https://github.com/cloudflare/cloudflared/releases/latest/download/$CLOUDFLARED"
case "$CLOUDFLARED" in
    *.tgz) curl -fsSL "$FROM" | tar -xzf - -C build/input ;;
    *.exe) curl -fsSL -o build/input/cloudflared.exe "$FROM" ;;
    *)     curl -fsSL -o build/input/cloudflared "$FROM" ;;
esac
chmod +x build/input/cloudflared* || true
curl -fsSL -o build/input/cloudflared-LICENSE.txt https://raw.githubusercontent.com/cloudflare/cloudflared/master/LICENSE
cp LICENSE build/input/LICENSE.txt

# 4. Make the app, with only the parts of Java the game uses
EXTRA=()
if [ "$SYSTEM" = windows ]; then
    EXTRA+=(--win-console) # a window that shows the host page link; closing it ends the game
fi
jpackage --type app-image --name PartyGames --dest build/app \
    --input build/input --main-jar PartyGames.jar --main-class Main \
    --app-version "$VERSION" --vendor "Tyler Bignell" \
    --copyright "Copyright (c) 2026 Tyler Bignell" \
    --description "Party games played on phones" \
    --add-modules java.base,java.desktop,java.net.http,jdk.httpserver,jdk.crypto.ec \
    "${EXTRA[@]+"${EXTRA[@]}"}"

# 5. Pack it into one download
case "$SYSTEM" in
    windows) powershell -NoProfile -Command "Compress-Archive -Path build/app/PartyGames -DestinationPath dist/$DOWNLOAD" ;;
    mac)     ditto -c -k --keepParent build/app/PartyGames.app "dist/$DOWNLOAD" ;;
    linux)   tar -czf "dist/$DOWNLOAD" -C build/app PartyGames ;;
esac
echo "Done: dist/$DOWNLOAD"
