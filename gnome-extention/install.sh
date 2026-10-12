#!/bin/bash
set -e

UUID="realme-t300-control@jyotiska222.github.com"
DEST_DIR="$HOME/.local/share/gnome-shell/extensions/$UUID"
SRC_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

echo "==> Installing Realme Buds T300 GNOME Shell Extension..."
mkdir -p "$DEST_DIR/core"

cp "$SRC_DIR/metadata.json" "$DEST_DIR/"
cp "$SRC_DIR/stylesheet.css" "$DEST_DIR/"
cp "$SRC_DIR/extension.js" "$DEST_DIR/"
cp "$SRC_DIR/core/realme_t300_controller.py" "$DEST_DIR/core/"
chmod +x "$DEST_DIR/core/realme_t300_controller.py"

echo "==> Extension copied to: $DEST_DIR"

# Enable extension
if command -v gnome-extensions &>/dev/null; then
    echo "==> Enabling extension with gnome-extensions..."
    gnome-extensions enable "$UUID" || true
    echo "==> Done! If on X11, press Alt+F2, type 'r', and Enter to reload."
    echo "==> If on Wayland, log out and log back in, or manage with Extensions app."
else
    echo "==> Extension installed. Enable it using 'Extensions' application."
fi
