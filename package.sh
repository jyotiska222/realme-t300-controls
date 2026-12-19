#!/bin/bash
set -e

UUID="realme-t300-control@jyotiska222.github.com"
ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
EXT_DIR="$ROOT_DIR/gnome-extention"
ZIP_FILE="$ROOT_DIR/$UUID.shell-extension.zip"

echo "==> Packaging extension for GNOME Extensions store..."
rm -f "$ZIP_FILE"
(cd "$EXT_DIR" && zip -r "$ZIP_FILE" metadata.json stylesheet.css extension.js prefs.js assets/* schemas/*.xml core/*.py)

echo "==> Packaged extension: $ZIP_FILE"
