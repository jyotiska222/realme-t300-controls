#!/bin/bash
set -e

UUID="realme-t300-control@jyotiska222.github.com"
DEST_DIR="$HOME/.local/share/gnome-shell/extensions/$UUID"
ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
EXT_DIR="$ROOT_DIR/gnome-extention"

echo "==> Installing Realme Buds T300 GNOME Shell Extension..."
mkdir -p "$DEST_DIR/core"
mkdir -p "$DEST_DIR/schemas"
mkdir -p "$DEST_DIR/assets"

# Copy code and assets
cp "$EXT_DIR/metadata.json" "$DEST_DIR/"
cp "$EXT_DIR/stylesheet.css" "$DEST_DIR/"
cp "$EXT_DIR/extension.js" "$DEST_DIR/"
cp "$EXT_DIR/prefs.js" "$DEST_DIR/"
cp "$EXT_DIR/assets/"* "$DEST_DIR/assets/"
cp "$EXT_DIR/schemas/"*.xml "$DEST_DIR/schemas/"
cp "$EXT_DIR/core/realme_t300_controller.py" "$DEST_DIR/core/"
chmod 644 "$DEST_DIR/core/realme_t300_controller.py"

# Compile schemas in destination
echo "==> Compiling GSettings schema..."
glib-compile-schemas "$DEST_DIR/schemas"

echo "==> Extension copied to: $DEST_DIR"

# Reload extension
if command -v gnome-extensions &>/dev/null; then
    echo "==> Reloading extension with gnome-extensions..."
    gnome-extensions disable "$UUID" 2>/dev/null || true
    sleep 0.5
    gnome-extensions enable "$UUID" || true
    echo "==> Extension reloaded successfully!"
else
    echo "==> Extension installed. Enable it using 'Extensions' application."
fi
