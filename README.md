# Realme Buds T300 Linux Controller & Monitor

Reverse-engineered Bluetooth controller and telemetry monitor for **Realme Buds T300** earbuds on Linux, decoded from the Realme Link Android application.

Communicate directly with the earbuds over Bluetooth RFCOMM without requiring an Android phone or proprietary app.

---

## Features

- 📊 **Continuous Live Status Dashboard**:
  - Live left, right, and case battery percentages and charging indicators.
  - Smart case battery tracking: displays live percentage when the case is open, and automatically retains the last monitored percentage with an asterisk (`*`) when closed.
  - Firmware versions for left bud, right bud, and charging case.
  - Active Noise Cancellation mode.
  - Sound effect / Equalizer preset.
  - Game Mode (Low Latency) status.
- 🎧 **Noise Cancellation Control**:
  - Switch between **ANC** (Noise Cancellation), **Transparency**, and **Normal** (Off).
- 🎵 **Equalizer Presets**:
  - Pure Bass, Bass Boost+, Balanced (Dynamic), and Clear Vocals (Bright).
- ⚡ **Game Mode**:
  - Low latency toggle on/off.
- 🌐 **3D Spatial Audio & Volume Boost**:
  - Spatial audio and high volume boost controls.
- 🔔 **Find My Earbuds**:
  - Ring earbuds on demand.
- 📡 **Live Event Monitor**:
  - Stream real-time telemetry events and stem touch gesture trigger notifications.

---

## Requirements

- **Linux** with `bluez` installed (`bluetoothctl`).
- **Python 3.8+** (standard library only; no third-party packages required).
- Earbuds paired and connected to your Linux machine.

---

## Quick Start

### 1. Ensure Earbuds Are Paired & Connected
```bash
bluetoothctl connect <EARBUDS_MAC_ADDRESS>
```
*(The script will also automatically discover paired Realme Buds T300 MAC address if omitted)*

### 2. Run Live Status Monitor
```bash
python3 core/realme_t300_controller.py
```
*(Runs continuously and refreshes in real-time. Press `Ctrl+C` to stop)*

To print a single snapshot and exit immediately:
```bash
python3 core/realme_t300_controller.py --once
```

---

## GNOME Shell Extension

A minimal, modern GNOME Shell extension GUI is included in `gnome-extention/`:

- **Top Bar Indicator**: Live battery indicator and status badge with customizable placement (Right, Center, Left) and display modes.
- **Theme & Accent Color Sync**: Automatically adapts to system light/dark theme and GNOME accent colors (Green, Blue, Teal, etc.) live.
- **Battery Dashboard**: Clean cards for Left, Right, and Case (with live open reporting & `*` last-monitored indicator).
- **Case Battery Calibration**: Quick presets (100%, 80%, 50%, 20%) and preferences dialog for calibrating case battery.
- **Noise Control**: One-click segmented pills for ANC, Transparency, and Normal.
- **Equalizer Presets**: Pure Bass, Bass Boost+, Balanced, and Clear Vocals.
- **Toggles**: Game Mode, 3D Spatial Audio, Volume Boost.
- **Action**: Find / Ring Earbuds.
- **Extension Settings**: Preferences window (Libadwaita) to configure placement, formats, and polling intervals.
- **Firmware & Diagnostics**: Version inspection and connection telemetry.

### Installation
```bash
./gnome-extention/install.sh
```
*(Reload GNOME Shell or log out/in on Wayland to activate)*

---

### Noise Cancellation
```bash
# Enable Active Noise Cancellation
python3 core/realme_t300_controller.py --anc anc

# Enable Transparency Mode
python3 core/realme_t300_controller.py --anc transparency

# Disable Noise Control (Normal Mode)
python3 core/realme_t300_controller.py --anc normal
```

### Game Mode (Low Latency)
```bash
python3 core/realme_t300_controller.py --gamemode on
python3 core/realme_t300_controller.py --gamemode off
```

### Equalizer Presets
```bash
python3 core/realme_t300_controller.py --eq pure       # Pure Bass
python3 core/realme_t300_controller.py --eq bass       # Bass Boost+
python3 core/realme_t300_controller.py --eq balanced   # Balanced (Dynamic)
python3 core/realme_t300_controller.py --eq clear      # Clear Vocals
```

### Spatial Audio & Volume Boost
```bash
# 3D Spatial Audio
python3 core/realme_t300_controller.py --spatial on
python3 core/realme_t300_controller.py --spatial off

# Volume Boost
python3 core/realme_t300_controller.py --boost on
python3 core/realme_t300_controller.py --boost off
```

### Ring Earbuds
```bash
python3 core/realme_t300_controller.py --find on
python3 core/realme_t300_controller.py --find off
```

### Live Event Stream
```bash
python3 core/realme_t300_controller.py --monitor 30
```

---

## CLI Reference

```text
usage: realme_t300_controller.py [-h] [--mac MAC] [--status]
                                 [--interval INTERVAL] [--once] [--no-clear]
                                 [--anc {anc,transparency,normal}]
                                 [--gamemode {on,off}]
                                 [--eq {bass,balanced,clear,pure}]
                                 [--spatial {on,off}] [--boost {on,off}]
                                 [--find {on,off}] [--monitor [MONITOR]]

options:
  --mac MAC             Earbuds Bluetooth MAC address
  --status              Continuously monitor and display device status
  --interval INTERVAL   Refresh interval in seconds for continuous status (default: 2.0)
  --once                Print status once and exit (single snapshot)
  --no-clear            Do not clear screen between updates in continuous status
  --anc {anc,transparency,normal}
                        Set Noise Cancellation mode
  --gamemode {on,off}   Enable/disable Game Mode
  --eq {bass,balanced,clear,pure}
                        Set Equalizer preset
  --spatial {on,off}    Set 3D Spatial Audio
  --boost {on,off}      Set Volume Boost
  --find {on,off}       Ring earbuds to find them
  --set-case-battery N  Manually calibrate recorded case battery (0-100)
  --monitor [MONITOR]   Monitor live events for N seconds (default 15)
```

---

## Protocol Overview

- **Transport**: Bluetooth Classic RFCOMM Channel `10` (SPP UUID `00001101-0000-1000-8000-00805F9B34FB`).
- **Framing**: OPPO v1 framing:
  - Header byte: `0xAA`
  - Protobuf-style Varint length
  - Frame control: `0x00` (bit 3: encryption, bit 2: ack)
  - Reserved: `0x00`
- **Inner Packet** (Little-Endian `<HBH`):
  - Command ID (2 bytes)
  - Sequence number (1 byte)
  - Payload length (2 bytes)
  - Payload bytes
- **Response**: Earbuds set MSB on Command ID (`CmdID | 0x8000`). Status code `0x00` indicates success.
