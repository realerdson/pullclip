#!/bin/bash
# Fetches what the app embeds into ios/vendor: Python for iOS, yt-dlp and the certificates Python
# needs for https. Then writes PullClip.xcodeproj. Run it once after cloning, on a Mac:
#   brew install xcodegen && ios/scripts/prepare.sh
set -euo pipefail
cd "$(dirname "$0")/.."

PYTHON=3.13-b20
PYTHON_URL="https://github.com/beeware/Python-Apple-support/releases/download/$PYTHON/Python-${PYTHON%-*}-iOS-support.${PYTHON#*-}.tar.gz"
PYTHON_SHA=817b564fc4cc89be39ae1b165c8e1840efcbbfa3dfdd4e66dc2937319ce229a5
# The app updates yt-dlp by itself; this is the one it starts with.
YTDLP=2026.12.12
YTDLP_SHA=64dc23fcd1838b1c085d20b4e60c63add7d8847f93348f58f28dc91ddf9a07cf
CERTIFI_URL=https://files.pythonhosted.org/packages/6d/39/5eec3296860b94ac20bb8ed807725b88f6adfab3f343df592afd975f5f86/certifi-2026.11.20-py3-none-any.whl
CERTIFI_SHA=7422df25243767b9877031a2248cb14d09ddac9beee846f4cef3d5c9191d488f

fetch() { # url sha256 file
    [ -f "$3" ] || curl -fsSL --retry 3 -o "$3" "$1"
    echo "$2  $3" | shasum -a 256 -c - >/dev/null || { echo "Wrong checksum: $3" >&2; rm -f "$3"; exit 1; }
}

mkdir -p vendor/downloads
fetch "$PYTHON_URL" "$PYTHON_SHA" "vendor/downloads/python-$PYTHON.tar.gz"
fetch "https://github.com/yt-dlp/yt-dlp/releases/download/$YTDLP/yt-dlp" "$YTDLP_SHA" "vendor/downloads/yt-dlp-$YTDLP.zip"
fetch "$CERTIFI_URL" "$CERTIFI_SHA" vendor/downloads/certifi.whl

rm -rf vendor/Python.xcframework vendor/PythonApp
tar -xzf "vendor/downloads/python-$PYTHON.tar.gz" -C vendor Python.xcframework
# Parts of Python's library the app never uses: about half of its size.
(cd vendor/Python.xcframework/lib/python3.13 && rm -rf test idlelib tkinter turtledemo ensurepip lib2to3 pydoc_data turtle.py venv config-*)

mkdir -p vendor/PythonApp
cp -R Python/pullclip_bridge.py Python/plugins vendor/PythonApp/
# The TikTok photo plugin is shared with the Android app.
cp ../app/src/main/assets/ytdlp-plugins/pullclip/yt_dlp_plugins/extractor/pullclip_tiktok.py vendor/PythonApp/plugins/pullclip/yt_dlp_plugins/extractor/
# yt-dlp's release is a zip with one line of text before it, which unzip warns about (exit code 1).
unzip -q "vendor/downloads/yt-dlp-$YTDLP.zip" -d vendor/PythonApp/ytdlp || [ $? -eq 1 ]
unzip -q vendor/downloads/certifi.whl 'certifi/*' -d vendor/PythonApp

xcodegen generate --quiet
echo "Ready: open ios/PullClip.xcodeproj"
