#!/usr/bin/env python3
"""
Realme Buds T300 Bluetooth Controller & Monitor
Reverse-engineered from Realme Link Android Application.
"""

import argparse
import json
from pathlib import Path
import socket
import struct
import subprocess
import sys
import time
import threading

STATE_FILE = Path.home() / ".realme_t300_state.json"
DEFAULT_MAC = "B0:A3:F2:6D:21:DE"
DEFAULT_RFCOMM_CH = 10

# Command IDs (Protocol Constants)
CMD_GET_CAPABILITIES  = 256   # 0x0100
CMD_GET_MTU           = 257   # 0x0101
CMD_GET_VENDOR_ID     = 258   # 0x0102
CMD_GET_PRODUCT_ID    = 259   # 0x0103
CMD_GET_PROTO_VER     = 260   # 0x0104
CMD_GET_FW_VER        = 261   # 0x0105
CMD_GET_BATTERY       = 262   # 0x0106
CMD_GET_KEY_FUNCTIONS = 264   # 0x0108
CMD_GET_WEAR_STATUS   = 265   # 0x0109
CMD_GET_NOISE_LEVEL   = 268   # 0x010C
CMD_GET_SWITCH_STATUS = 269   # 0x010D
CMD_GET_EQ_STATUS     = 271   # 0x010F
CMD_GET_VOLUME        = 272   # 0x0110

CMD_SET_FIND_MODE     = 1024  # 0x0400
CMD_SET_KEY_FUNCTION  = 1025  # 0x0401
CMD_SET_SWITCH_FEATURE= 1027  # 0x0403
CMD_SET_NOISE_MODE    = 1028  # 0x0404
CMD_SET_EQ_STATUS     = 1030  # 0x0406
CMD_SET_VOLUME_BOOST  = 1031  # 0x0407
CMD_SET_SPATIAL_AUDIO = 1054  # 0x041E

# Switch Feature IDs
FEATURE_GAME_MODE     = 8     # 0x08
FEATURE_WEAR_DETECT   = 5     # 0x05
FEATURE_SPATIAL_3D    = 27    # 0x1B
FEATURE_DUAL_CONNECT  = 17    # 0x11
FEATURE_DYNAMIC_BASS  = 29    # 0x1D

# Noise Modes
NOISE_MODE_NORMAL       = 0x01
NOISE_MODE_TRANSPARENCY = 0x02
NOISE_MODE_ANC          = 0x08

# EQ Presets (Wire Protocol: 0x00=Balanced, 0x01=Bass Boost+, 0x02=Clear, 0x03=Pure Bass)
EQ_BALANCED   = 0x00
EQ_BASS_BOOST = 0x01
EQ_CLEAR      = 0x02
EQ_PURE_BASS  = 0x03

EQ_NAMES = {
    EQ_BALANCED:   "Balanced",
    EQ_BASS_BOOST: "Bass Boost+",
    EQ_CLEAR:      "Clear",
    EQ_PURE_BASS:  "Pure Bass"
}


def is_device_connected(mac):
    try:
        out = subprocess.check_output(["bluetoothctl", "info", mac], text=True, stderr=subprocess.DEVNULL)
        return "Connected: yes" in out
    except Exception:
        return True


def find_device_mac():
    try:
        out = subprocess.check_output(["bluetoothctl", "devices"], text=True)
        for line in out.strip().splitlines():
            if "realme Buds T300" in line:
                parts = line.split()
                if len(parts) >= 2:
                    return parts[1]
    except Exception:
        pass
    return DEFAULT_MAC


class RealmeT300:
    def __init__(self, mac=None, channel=DEFAULT_RFCOMM_CH):
        self.mac = mac or find_device_mac()
        self.channel = channel
        self.sock = None
        self.seq = 1
        self.lock = threading.Lock()
        self.last_case_battery = None
        self.last_case_charging = False
        self.last_case_time = None
        self._load_state()

    def _load_state(self):
        try:
            if STATE_FILE.exists():
                with open(STATE_FILE, "r") as f:
                    data = json.load(f)
                    self.last_case_battery = data.get("last_case_battery")
                    self.last_case_charging = data.get("last_case_charging", False)
                    self.last_case_time = data.get("last_case_time")
        except Exception:
            pass

    def _save_state(self):
        try:
            data = {
                "last_case_battery": self.last_case_battery,
                "last_case_charging": self.last_case_charging,
                "last_case_time": self.last_case_time
            }
            with open(STATE_FILE, "w") as f:
                json.dump(data, f)
        except Exception:
            pass

    def set_case_battery(self, level, is_charging=False):
        level = max(0, min(100, int(level)))
        self.last_case_battery = level
        self.last_case_charging = is_charging
        self.last_case_time = time.strftime("%Y-%m-%d %H:%M:%S")
        self._save_state()
        return True

    def connect(self, retries=3):
        if self.sock:
            return
        if not is_device_connected(self.mac):
            raise ConnectionError(f"Device {self.mac} is not connected via Bluetooth")
        last_err = None
        for attempt in range(retries):
            try:
                self.sock = socket.socket(socket.AF_BLUETOOTH, socket.SOCK_STREAM, socket.BTPROTO_RFCOMM)
                self.sock.settimeout(1.2)
                self.sock.connect((self.mac, self.channel))
                return
            except Exception as e:
                last_err = e
                self.close()
                if attempt < retries - 1:
                    time.sleep(0.18)
        if last_err:
            raise last_err

    def close(self):
        if self.sock:
            try:
                self.sock.close()
            except Exception:
                pass
            self.sock = None

    def _next_seq(self):
        s = self.seq
        self.seq = (self.seq + 1) & 0xFF
        if self.seq == 0:
            self.seq = 1
        return s

    def build_frame(self, cmd_id, payload=b'', is_enc=False, is_ack=False):
        seq = self._next_seq()
        # Inner command packet: little endian
        inner = struct.pack('<HBH', cmd_id, seq, len(payload)) + payload
        total_len = len(inner) + 2
        # OPPO v1 Varint length field
        if total_len > 127:
            length_bytes = bytes([(total_len & 0x7F) | 0x80, total_len >> 7])
        else:
            length_bytes = bytes([total_len])
        fc = (8 if is_enc else 0) | (4 if is_ack else 0)
        return bytes([0xAA]) + length_bytes + bytes([fc, 0x00]) + inner

    def parse_frame(self, data):
        if len(data) < 9 or data[0] != 0xAA:
            return None
        # Varint decode
        idx = 1
        val = 0
        shift = 0
        while idx < len(data):
            b = data[idx]
            val |= (b & 0x7F) << shift
            idx += 1
            if (b & 0x80) == 0:
                break
            shift += 7
        # Skip frame control byte and reserved byte
        idx += 2
        inner = data[idx:]
        if len(inner) < 5:
            return None
        cmd_id, seq, payload_len = struct.unpack('<HBH', inner[:5])
        payload = inner[5:5 + payload_len]
        return cmd_id, seq, payload

    def send_command(self, cmd_id, payload=b'', timeout=1.2):
        with self.lock:
            try:
                self.connect()
                pkt = self.build_frame(cmd_id, payload)
                self.sock.send(pkt)
                self.sock.settimeout(timeout)
                resp = self.sock.recv(1024)
                parsed = self.parse_frame(resp)
                if parsed:
                    rcmd, rseq, rpayload = parsed
                    # rpayload[0] is typically status code (0x00 = success)
                    return rcmd, rpayload
                return None, resp
            except socket.timeout:
                return None, None
            except (socket.error, BrokenPipeError, ConnectionResetError, OSError):
                self.close()
                return None, None

    # --- Query APIs ---
    def get_battery(self):
        self._load_state()
        rcmd, payload = self.send_command(CMD_GET_BATTERY)
        if not payload or len(payload) < 2 or payload[0] != 0:
            return None
        count = payload[1]
        results = {}
        idx = 2
        for _ in range(count):
            if idx + 2 > len(payload):
                break
            dev_type = payload[idx]
            b_val = payload[idx + 1]
            level = b_val & 0x7F
            charging = (b_val & 0x80) != 0
            dev_name = {1: "left", 2: "right", 3: "case"}.get(dev_type, f"dev_{dev_type}")
            results[dev_name] = {"level": level, "charging": charging}
            idx += 2

        if "case" in results:
            c_level = results["case"]["level"]
            c_charging = results["case"]["charging"]
            if c_level > 0:
                # Case is open and reporting live battery
                self.last_case_battery = c_level
                self.last_case_charging = c_charging
                self.last_case_time = time.strftime("%Y-%m-%d %H:%M:%S")
                self._save_state()
                results["case"]["is_live"] = True
            else:
                # Case is closed
                results["case"]["is_live"] = False
                results["case"]["last_known_level"] = self.last_case_battery
                results["case"]["last_known_charging"] = self.last_case_charging
                results["case"]["last_known_time"] = self.last_case_time

        return results

    def get_firmware_version(self):
        if hasattr(self, '_cached_fw') and self._cached_fw:
            return self._cached_fw
        rcmd, payload = self.send_command(CMD_GET_FW_VER)
        if not payload or len(payload) < 2 or payload[0] != 0:
            return None
        raw_str = payload[2:].decode('utf-8', errors='ignore')
        # Format: e.g. 1,2,1.1.0.062,2,2,1.1.0.062,3,2,042
        parts = raw_str.split(',')
        res = {"raw": raw_str}
        try:
            res["left_fw"] = parts[2]
            res["right_fw"] = parts[5]
            res["case_fw"] = parts[8]
        except Exception:
            pass
        self._cached_fw = res
        return res

    def get_noise_reduction(self):
        # Action 1 = current mode, Type 1 = noise reduction mode
        rcmd, payload = self.send_command(CMD_GET_NOISE_LEVEL, bytes([0x01, 0x01]))
        if not payload or len(payload) < 4 or payload[0] != 0:
            return None
        mode = payload[3]
        mode_str = {
            NOISE_MODE_ANC: "ANC (Noise Cancellation)",
            NOISE_MODE_TRANSPARENCY: "Transparency",
            NOISE_MODE_NORMAL: "Normal (Off)"
        }.get(mode, f"Unknown ({hex(mode)})")
        return {"code": mode, "name": mode_str}

    def get_game_mode(self):
        rcmd, payload = self.send_command(CMD_GET_SWITCH_STATUS, bytes([0x01, FEATURE_GAME_MODE]))
        if not payload or len(payload) < 4 or payload[0] != 0:
            return None
        # payload format: [status, count, feature_id, is_enabled]
        return payload[3] == 1

    def get_eq_status(self):
        rcmd, payload = self.send_command(CMD_GET_EQ_STATUS)
        if not payload or len(payload) < 2 or payload[0] != 0:
            return None
        eq_id = payload[1]
        return {"id": eq_id, "name": EQ_NAMES.get(eq_id, f"Custom / Unknown ({eq_id})")}

    def get_spatial_audio(self):
        rcmd, payload = self.send_command(CMD_GET_SWITCH_STATUS, bytes([0x01, FEATURE_SPATIAL_3D]))
        if not payload or len(payload) < 4 or payload[0] != 0:
            return None
        return payload[3] == 1

    # --- Control APIs ---
    def set_noise_mode(self, mode):
        # cmd 1028 (0x0404): [0x01, 0x01, mode]
        rcmd, payload = self.send_command(CMD_SET_NOISE_MODE, bytes([0x01, 0x01, mode]))
        return payload is not None and len(payload) > 0 and payload[0] == 0

    def set_game_mode(self, enabled):
        # cmd 1027 (0x0403): [FEATURE_GAME_MODE, 0x01/0x00]
        rcmd, payload = self.send_command(CMD_SET_SWITCH_FEATURE, bytes([FEATURE_GAME_MODE, 1 if enabled else 0]))
        return payload is not None and len(payload) > 0 and payload[0] == 0

    def set_eq_preset(self, preset_id):
        # cmd 1030 (0x0406): [preset_id]
        rcmd, payload = self.send_command(CMD_SET_EQ_STATUS, bytes([preset_id]))
        return payload is not None and len(payload) > 0 and payload[0] == 0

    def set_spatial_audio(self, enabled):
        # cmd 1027 (0x0403): [FEATURE_SPATIAL_3D, 0x01/0x00]
        rcmd, payload = self.send_command(CMD_SET_SWITCH_FEATURE, bytes([FEATURE_SPATIAL_3D, 1 if enabled else 0]))
        return payload is not None and len(payload) > 0 and payload[0] == 0

    def set_volume_boost(self, enabled):
        # cmd 1031 (0x0407): [0x01/0x00]
        rcmd, payload = self.send_command(CMD_SET_VOLUME_BOOST, bytes([1 if enabled else 0]))
        return payload is not None and len(payload) > 0 and payload[0] == 0

    def set_find_mode(self, ring):
        # cmd 1024 (0x0400): [0x01/0x00]
        rcmd, payload = self.send_command(CMD_SET_FIND_MODE, bytes([1 if ring else 0]))
        return payload is not None and len(payload) > 0 and payload[0] == 0

    # --- Live Monitor Mode ---
    def monitor(self, duration=30):
        self.connect()
        print(f"[*] Starting live event monitor on {self.mac} (duration: {duration}s)...")
        print("[*] Performing event registrations (battery, wear, touch gestures)...")
        
        # Register for notifications (Command 514 / 0x0202)
        # Event 1 (Battery), Event 2 (Wear), Event 3 (Noise)
        for ev in [1, 2, 3]:
            pkt = self.build_frame(514, bytes([ev]))
            self.sock.send(pkt)
            time.sleep(0.05)

        start_time = time.time()
        self.sock.settimeout(1.0)
        while time.time() - start_time < duration:
            try:
                data = self.sock.recv(512)
                parsed = self.parse_frame(data)
                now_str = time.strftime("%H:%M:%S")
                if parsed:
                    cmd_id, seq, payload = parsed
                    if cmd_id == 0x8202 or cmd_id == 514:
                        print(f"[{now_str}] [EVT_PUSH 0x{cmd_id:04x}] {payload.hex()}")
                    elif cmd_id == 1282:  # Operation request (e.g. camera shutter tap)
                        action = payload[0] if len(payload) > 0 else 0
                        print(f"[{now_str}] [STEM_TOUCH_TRIGGER] Earbud stem gesture clicked! Action: {action}")
                    else:
                        print(f"[{now_str}] [MSG 0x{cmd_id:04x} Seq {seq}] {payload.hex()}")
                else:
                    print(f"[{now_str}] [RAW] {data.hex()}")
            except socket.timeout:
                pass
            except Exception as e:
                print(f"[-] Monitor error: {e}")
                break


def format_status_block(controller, cached_fw=None, continuous=False):
    lines = []
    lines.append("================= DEVICE STATUS =================")
    bat = controller.get_battery()
    case_is_live = False
    if bat:
        l = bat.get("left", {})
        r = bat.get("right", {})
        c = bat.get("case", {})
        lines.append(f"  • Battery Left  : {l.get('level', '?')}% {'(Charging)' if l.get('charging') else ''}")
        lines.append(f"  • Battery Right : {r.get('level', '?')}% {'(Charging)' if r.get('charging') else ''}")
        
        is_live = c.get("is_live", False)
        case_is_live = is_live
        if is_live:
            charge_str = " (Charging)" if c.get("charging") else ""
            lines.append(f"  • Battery Case  : {c.get('level', '?')}%{charge_str}")
        else:
            last_known = c.get("last_known_level")
            last_charging = c.get("last_known_charging", False)
            charge_str = " (Charging)" if last_charging else ""
            if last_known is not None:
                lines.append(f"  • Battery Case  : {last_known}%*{charge_str}")
            else:
                lines.append(f"  • Battery Case  : 0%*{charge_str}")

    fw = cached_fw
    if not fw:
        fw = controller.get_firmware_version()
    if fw:
        lines.append(f"  • Firmware Left : {fw.get('left_fw', 'Unknown')}")
        lines.append(f"  • Firmware Right: {fw.get('right_fw', 'Unknown')}")
        lines.append(f"  • Case Version  : {fw.get('case_fw', 'Unknown')}")

    anc = controller.get_noise_reduction()
    if anc:
        lines.append(f"  • Noise Control : {anc['name']}")

    eq = controller.get_eq_status()
    if eq:
        lines.append(f"  • Sound Effect  : {eq['name']}")

    gm = controller.get_game_mode()
    if gm is not None:
        lines.append(f"  • Game Mode     : {'Enabled' if gm else 'Disabled'}")

    lines.append("-------------------------------------------------")
    if not case_is_live:
        lines.append("  * Last monitored case battery (case is closed)")
    else:
        lines.append("  [Case open: live battery reporting active]")

    if continuous:
        now_str = time.strftime("%H:%M:%S")
        lines.append(f"  Updated: {now_str} (Press Ctrl+C to stop)")
    lines.append("=================================================")
    return "\n".join(lines), fw


def get_full_status_dict(controller):
    bat = controller.get_battery()
    fw = controller.get_firmware_version()
    anc = controller.get_noise_reduction()
    eq = controller.get_eq_status()
    gm = controller.get_game_mode()

    anc_mode_code = anc.get("code") if anc else None
    anc_mode_name = "unknown"
    if anc_mode_code == NOISE_MODE_ANC:
        anc_mode_name = "anc"
    elif anc_mode_code == NOISE_MODE_TRANSPARENCY:
        anc_mode_name = "transparency"
    elif anc_mode_code == NOISE_MODE_NORMAL:
        anc_mode_name = "normal"

    eq_id = eq.get("id") if eq else None
    eq_preset_name = "unknown"
    if eq_id == EQ_PURE_BASS:
        eq_preset_name = "pure"
    elif eq_id == EQ_BASS_BOOST:
        eq_preset_name = "bass"
    elif eq_id == EQ_BALANCED:
        eq_preset_name = "balanced"
    elif eq_id == EQ_CLEAR:
        eq_preset_name = "clear"

    return {
        "connected": True,
        "mac": controller.mac,
        "battery": bat or {},
        "firmware": fw or {},
        "noise_control": {
            "code": anc_mode_code,
            "mode": anc_mode_name,
            "display": anc.get("name") if anc else "Unknown"
        },
        "sound_effect": {
            "id": eq_id,
            "preset": eq_preset_name,
            "display": eq.get("name") if eq else "Unknown"
        },
        "game_mode": gm,
        "spatial_audio": controller.get_spatial_audio(),
        "updated_at": time.strftime("%H:%M:%S")
    }


def main():
    parser = argparse.ArgumentParser(description="Realme Buds T300 Controller & Monitor")
    parser.add_argument("--mac", default=DEFAULT_MAC, help="Earbuds Bluetooth MAC address")
    parser.add_argument("--status", action="store_true", help="Continuously monitor and display device status")
    parser.add_argument("--interval", type=float, default=2.0, help="Refresh interval in seconds for continuous status (default: 2.0)")
    parser.add_argument("--once", action="store_true", help="Print status once and exit (single snapshot)")
    parser.add_argument("--no-clear", action="store_true", help="Do not clear screen between updates in continuous status")
    parser.add_argument("--json", action="store_true", help="Output status in JSON format")
    parser.add_argument("--anc", choices=["anc", "transparency", "normal"], help="Set Noise Cancellation mode")
    parser.add_argument("--gamemode", choices=["on", "off"], help="Enable/disable Game Mode")
    parser.add_argument("--eq", choices=["bass", "balanced", "clear", "pure"], help="Set Equalizer preset")
    parser.add_argument("--spatial", choices=["on", "off"], help="Set 3D Spatial Audio")
    parser.add_argument("--boost", choices=["on", "off"], help="Set Volume Boost")
    parser.add_argument("--find", choices=["on", "off"], help="Ring earbuds to find them")
    parser.add_argument("--set-case-battery", type=int, help="Manually calibrate recorded case battery (0-100)")
    parser.add_argument("--monitor", type=int, nargs="?", const=15, help="Monitor live events for N seconds (default 15)")
    args = parser.parse_args()

    controller = RealmeT300(mac=args.mac)

    if args.set_case_battery is not None:
        controller.set_case_battery(args.set_case_battery)
        if args.json:
            print(json.dumps({"success": True, "case_battery": args.set_case_battery}))
            sys.exit(0)
        print(f"[*] Recorded case battery calibrated to {args.set_case_battery}%")
        action_args = [args.anc, args.gamemode, args.eq, args.spatial, args.boost, args.find, args.monitor, args.status]
        if not any(action_args):
            sys.exit(0)

    if not is_device_connected(args.mac):
        if args.json:
            print(json.dumps({"connected": False, "mac": args.mac, "error": "Device is not connected via Bluetooth"}))
            sys.exit(0)
        print(f"[!] Earbuds [{args.mac}] are not connected via Bluetooth.")
        sys.exit(1)

    try:
        controller.connect()
    except Exception as e:
        if args.json:
            print(json.dumps({"connected": False, "mac": args.mac, "error": str(e)}))
            sys.exit(0)
        print(f"[!] Error connecting to {args.mac}: {e}")
        sys.exit(1)

    if not args.json:
        print(f"Connected to Realme Buds T300 [{controller.mac}] on RFCOMM Channel {controller.channel}")

    if args.anc:
        mode_map = {"anc": NOISE_MODE_ANC, "transparency": NOISE_MODE_TRANSPARENCY, "normal": NOISE_MODE_NORMAL}
        m = mode_map[args.anc]
        ok = controller.set_noise_mode(m)
        if not args.json:
            print(f"[*] Set ANC Mode to {args.anc.upper()}: {'SUCCESS' if ok else 'FAILED'}")

    if args.gamemode:
        en = args.gamemode == "on"
        ok = controller.set_game_mode(en)
        if not args.json:
            print(f"[*] Set Game Mode {args.gamemode.upper()}: {'SUCCESS' if ok else 'FAILED'}")

    if args.eq:
        eq_map = {"bass": EQ_BASS_BOOST, "balanced": EQ_BALANCED, "clear": EQ_CLEAR, "pure": EQ_PURE_BASS}
        ok = controller.set_eq_preset(eq_map[args.eq])
        if not args.json:
            print(f"[*] Set EQ to {EQ_NAMES[eq_map[args.eq]]}: {'SUCCESS' if ok else 'FAILED'}")

    if args.spatial:
        en = args.spatial == "on"
        ok = controller.set_spatial_audio(en)
        if not args.json:
            print(f"[*] Set 3D Spatial Audio {args.spatial.upper()}: {'SUCCESS' if ok else 'FAILED'}")

    if args.boost:
        en = args.boost == "on"
        ok = controller.set_volume_boost(en)
        if not args.json:
            print(f"[*] Set Volume Boost {args.boost.upper()}: {'SUCCESS' if ok else 'FAILED'}")

    if args.find:
        en = args.find == "on"
        ok = controller.set_find_mode(en)
        if not args.json:
            print(f"[*] Ring Earbuds {args.find.upper()}: {'SUCCESS' if ok else 'FAILED'}")

    if args.json:
        status_data = get_full_status_dict(controller)
        print(json.dumps(status_data))
        controller.close()
        return

    action_args = [args.anc, args.gamemode, args.eq, args.spatial, args.boost, args.find, args.monitor]
    should_run_status = args.status or not any(action_args)

    if should_run_status:
        if args.once:
            block, _ = format_status_block(controller, continuous=False)
            print(f"\n{block}\n")
        else:
            cached_fw = None
            try:
                while True:
                    try:
                        block, cached_fw = format_status_block(controller, cached_fw=cached_fw, continuous=True)
                        if not args.no_clear and sys.stdout.isatty():
                            sys.stdout.write("\033[H\033[J")
                            sys.stdout.flush()
                        print(block)
                    except Exception as err:
                        print(f"[!] Warning reading status: {err}. Retrying in {args.interval}s...")
                    time.sleep(args.interval)
            except KeyboardInterrupt:
                print("\n[!] Stopped status monitoring.")

    if args.monitor:
        controller.monitor(duration=args.monitor)

    controller.close()


if __name__ == "__main__":
    main()
