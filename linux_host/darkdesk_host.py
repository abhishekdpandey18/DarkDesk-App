#!/usr/bin/env python3
"""
DarkDesk Host (Soft) v1.6 — Linux Ecosystem Daemon (Protocol v1.6)

Ports:
  - TCP/TLS 5900: Video Channel ([4-byte big-endian length][Annex-B H.264/H.265 NAL])
  - TCP/TLS 5901: Control Channel ([1-byte type][2-byte length][payload] 0x01–0x1D)
  - TCP 5902: Audio Channel ([4-byte big-endian length][PCM 48kHz s16le stereo])
  - HTTP 127.0.0.1:5903: One UI Dark + Cyan Web Control Panel, QR Pairing JSON & File Drop Zone
  - TLS 5904: Phone SAF File Bridge client target (ephemeral token via 0x18)
"""

from __future__ import annotations

import argparse
import base64
import hashlib
import json
import os
import platform
import random
import re
import shutil
import signal
import socket
import ssl
import struct
import subprocess
import threading
import time
import webbrowser
from dataclasses import asdict, dataclass, field
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from typing import Dict, List, Optional, Tuple

APP_VERSION = "v1.7"
PROTOCOL_VERSION = "1.7"

DEFAULT_VIDEO_PORT = 5900
DEFAULT_CONTROL_PORT = 5901
DEFAULT_AUDIO_PORT = 5902
DEFAULT_WEB_PORT = 5905
DEFAULT_SFTP_PORT = 5904
DEFAULT_WEBCAM_PORT = 5903

TYPE_POINTER = 0x01
TYPE_STYLUS = 0x02
TYPE_KEY = 0x03
TYPE_CLIPBOARD = 0x04
TYPE_PING_PONG = 0x05
TYPE_STREAM_CONFIG = 0x06
TYPE_FILE_CHUNK = 0x07

# Companion Mode v1.4–v1.5 packets
TYPE_SYSTEM_STATS = 0x08
TYPE_BATTERY = 0x09
TYPE_MEDIA_STATE = 0x0A
TYPE_MEDIA_COMMAND = 0x0B
TYPE_ACTION_TRIGGER = 0x0C
TYPE_ACTION_RESULT = 0x0D
TYPE_HEARTBEAT = 0x0E
TYPE_POWER_PROFILE_SET = 0x0F

# Full Ecosystem Suite v1.6 packets
TYPE_HANDSHAKE = 0x10
TYPE_NOTIFICATION_POST = 0x11
TYPE_NOTIFICATION_DISMISS = 0x12
TYPE_NOTIFICATION_ACTION = 0x13
TYPE_SHARE_CONTENT = 0x14
TYPE_PRESENTER_EVENT = 0x15
TYPE_FIND_PHONE = 0x16
TYPE_PING = 0x17
TYPE_SFTP_INFO = 0x18
TYPE_REMOTE_FS = 0x19
TYPE_SMS_SYNC = 0x1A
TYPE_SMS_SEND = 0x1B
TYPE_CALL_EVENT = 0x1C
TYPE_DESKTOP_LOCK = 0x1D

# Ultimate Suite v1.7 packets (0x20–0x4C)
TYPE_WINDOW_SELECT = 0x20
TYPE_HOST_RECORD = 0x21
TYPE_HOST_SCREENSHOT = 0x22
TYPE_CURSOR_HIGHLIGHT = 0x23
TYPE_KBD_LAYOUT = 0x24
TYPE_TEXT_INJECT = 0x25
TYPE_WINDOW_SNAP = 0x26
TYPE_WEBCAM_CONFIG = 0x27
TYPE_MIC_CONFIG = 0x28
TYPE_CALL_AUDIO_ROUTE = 0x29
TYPE_DOC_SCAN = 0x2A
TYPE_OCR_PUSH = 0x2B
TYPE_AMBIENT_LUX = 0x2C
TYPE_PTY_TERMINAL = 0x2D
TYPE_SSH_KEY = 0x2E
TYPE_BUILD_ALERT = 0x2F
TYPE_GIT_STATUS = 0x30
TYPE_DOCKER_CONTROL = 0x31
TYPE_SYSTEMD_CONTROL = 0x32
TYPE_LOG_STREAM = 0x33
TYPE_PORT_FORWARD = 0x34
TYPE_PROCESS_CONTROL = 0x35
TYPE_HEALTH_ALERT = 0x36
TYPE_HOST_PING_GRAPH = 0x37
TYPE_UPTIME_HISTORY = 0x38
TYPE_WEEKLY_REPORT = 0x39
TYPE_HOME_ASSISTANT = 0x3A
TYPE_WOL_REQUEST = 0x3B
TYPE_CALENDAR_AGENDA = 0x3C
TYPE_REMINDER_PUSH = 0x3D
TYPE_FOLDER_SYNC = 0x3E
TYPE_PHOTO_BACKUP = 0x3F
TYPE_FILE_SEARCH = 0x40
TYPE_TRANSFER_RESUME = 0x41
TYPE_GUEST_DROP_URL = 0x42
TYPE_AUDIT_LOG = 0x43
TYPE_ACCESS_PROFILE = 0x44
TYPE_KEY_POLICY = 0x45
TYPE_PANIC_LOCK = 0x46
TYPE_POMODORO_SYNC = 0x47
TYPE_FOCUS_MODE = 0x48
TYPE_TASK_NOTE_SYNC = 0x49
TYPE_DND_SYNC = 0x4A
TYPE_APP_TIME_STATS = 0x4B
TYPE_MEETING_MODE = 0x4C

SAFE_UNIT_RE = re.compile(r"^[A-Za-z0-9_.@-]{1,96}$")
SAFE_CONTAINER_RE = re.compile(r"^[A-Za-z0-9_.-]{1,64}$")
SAFE_LAYOUT_RE = re.compile(r"^[a-z]{2,3}(_[A-Z]{2})?$")
SAFE_MAC_RE = re.compile(r"^([0-9A-Fa-f]{2}[:-]){5}([0-9A-Fa-f]{2})$")
VALID_ROLES = {"admin", "standard", "viewer", "guest"}

MEDIA_CMD_PLAY_PAUSE = 0x00
MEDIA_CMD_NEXT = 0x01
MEDIA_CMD_PREV = 0x02
MEDIA_CMD_VOLUME_SET = 0x03
MEDIA_CMD_MUTE_TOGGLE = 0x04
MEDIA_CMD_SEEK_TO = 0x05
MEDIA_CMD_SELECT_PLAYER = 0x06

DESTRUCTIVE_ACTIONS = {"SLEEP", "SHUTDOWN"}
VALID_POWER_PROFILES = {"performance", "balanced", "power-saver"}

MOD_CTRL = 0x01
MOD_SHIFT = 0x02
MOD_ALT = 0x04
MOD_SUPER = 0x08

MAX_CONTROL_PAYLOAD = 65_535
FILE_CHUNK_SIZE = 32_768  # Safely fits inside uint16 control packet length

try:
    from zeroconf import ServiceInfo, Zeroconf  # type: ignore
except ImportError:
    ServiceInfo = None
    Zeroconf = None

try:
    import evdev  # type: ignore
    from evdev import UInput, ecodes  # type: ignore
except ImportError:
    evdev = None
    UInput = None
    ecodes = None


@dataclass
class HostConfig:
    hostname: str = field(default_factory=socket.gethostname)
    width: int = 1920
    height: int = 1080
    fps: int = 60
    bitrate_mbps: int = 16
    encoder: str = "auto"
    video_port: int = DEFAULT_VIDEO_PORT
    control_port: int = DEFAULT_CONTROL_PORT
    audio_port: int = DEFAULT_AUDIO_PORT
    web_port: int = DEFAULT_WEB_PORT
    pin: str = field(default_factory=lambda: f"{random.randint(0, 9999):04d}")
    display_output: str = "VIRTUAL1"
    shared_root: str = field(default_factory=lambda: os.path.expanduser("~"))
    tls_enabled: bool = True


@dataclass
class HostStats:
    version: str = APP_VERSION
    protocol: str = PROTOCOL_VERSION
    status: str = "Listening"
    session_type: str = field(default_factory=lambda: os.environ.get("XDG_SESSION_TYPE", "x11").lower())
    active_encoder: str = "detecting"
    available_encoders: List[str] = field(default_factory=list)
    connected_video_clients: int = 0
    connected_control_clients: int = 0
    connected_audio_clients: int = 0
    frames_sent: int = 0
    bytes_sent: int = 0
    abr_target_mbps: int = 16
    abr_rtt_ms: int = 0
    abr_jitter_ms: int = 0
    abr_dropped: int = 0
    last_input_event: str = "None yet"
    last_file_sent: str = "None"
    mdns_active: bool = False
    uinput_active: bool = False
    audio_capture_available: bool = False
    tls_active: bool = False
    sha256_pin: str = ""
    local_ip: str = "127.0.0.1"
    recent_logs: List[str] = field(default_factory=list)


def sanitize_filename(raw: str) -> str:
    base = raw.replace("\\", "/").split("/")[-1].strip()
    cleaned = re.sub(r"[^A-Za-z0-9._\- ]", "_", base).lstrip(".")
    return cleaned[:120] or f"darkdesk_{int(time.time())}.bin"


def sanitize_remote_path(raw: str) -> Optional[str]:
    if "\x00" in raw:
        return None
    norm = raw.replace("\\", "/").strip()
    if not norm:
        return "/"
    parts: List[str] = []
    for seg in norm.split("/"):
        if not seg or seg == ".":
            continue
        if seg == "..":
            return None
        parts.append(seg)
    return "/" if not parts else "/" + "/".join(parts)


def is_allowed_web_url(raw: str) -> bool:
    lower = raw.strip().lower()
    return (lower.startswith("http://") or lower.startswith("https://")) and 10 <= len(lower) <= 2048


def ensure_tls_context(log_fn) -> Tuple[Optional[ssl.SSLContext], str]:
    cert_dir = os.path.join(os.path.expanduser("~"), ".config", "darkdesk")
    cert_path = os.path.join(cert_dir, "tls_v16.crt")
    key_path = os.path.join(cert_dir, "tls_v16.key")
    try:
        os.makedirs(cert_dir, mode=0o700, exist_ok=True)
        if not (os.path.exists(cert_path) and os.path.exists(key_path)):
            if not shutil.which("openssl"):
                log_fn("openssl missing; TLS disabled (plaintext fallback active).")
                return None, ""
            subprocess.check_call(
                [
                    "openssl", "req", "-x509", "-newkey", "ec",
                    "-pkeyopt", "ec_paramgen_curve:prime256v1",
                    "-keyout", key_path, "-out", cert_path,
                    "-days", "3650", "-nodes",
                    "-subj", "/CN=DarkDesk-Linux-Host",
                ],
                stdout=subprocess.DEVNULL,
                stderr=subprocess.DEVNULL,
                timeout=10,
            )
            os.chmod(key_path, 0o600)
        der_bytes = ssl.PEM_cert_to_DER_cert(open(cert_path, "r", encoding="utf-8").read())
        fp_hex = hashlib.sha256(der_bytes).hexdigest()
        ctx = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
        ctx.minimum_version = ssl.TLSVersion.TLSv1_2
        ctx.load_cert_chain(certfile=cert_path, keyfile=key_path)
        return ctx, fp_hex
    except Exception as exc:
        log_fn(f"TLS init skipped: {exc}")
        return None, ""


def detect_local_ip() -> str:
    try:
        with socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as s:
            s.connect(("8.8.8.8", 80))
            return s.getsockname()[0]
    except OSError:
        return "127.0.0.1"


def detect_distro() -> str:
    try:
        with open("/etc/os-release", "r", encoding="utf-8") as fh:
            for line in fh:
                if line.startswith("NAME="):
                    return line.split("=", 1)[1].strip().strip('"')
    except OSError:
        pass
    return platform.system()


def probe_ffmpeg_encoders() -> List[str]:
    if not shutil.which("ffmpeg"):
        return []
    found: List[str] = []
    try:
        out = subprocess.check_output(
            ["ffmpeg", "-hide_banner", "-encoders"],
            stderr=subprocess.DEVNULL,
            text=True,
            timeout=5,
        )
        if "h264_vaapi" in out and os.path.exists("/dev/dri/renderD128"):
            found.append("vaapi")
        if "h264_nvenc" in out and shutil.which("nvidia-smi"):
            found.append("nvenc")
        if "libx264" in out:
            found.append("x264")
    except (subprocess.SubprocessError, OSError):
        pass
    return found


def select_encoder(requested: str, available: List[str]) -> str:
    if requested != "auto" and requested in available:
        return requested
    for candidate in ("vaapi", "nvenc", "x264"):
        if candidate in available:
            return candidate
    return "x264"


def build_ffmpeg_command(cfg: HostConfig, encoder: str, bitrate_mbps: int) -> List[str]:
    display = os.environ.get("DISPLAY", ":0.0")
    size = f"{cfg.width}x{cfg.height}"
    bitrate = f"{max(4, min(40, bitrate_mbps))}M"
    base = [
        "ffmpeg", "-hide_banner", "-loglevel", "error",
        "-f", "x11grab", "-framerate", str(cfg.fps),
        "-video_size", size, "-i", f"{display}+0,0",
    ]
    if encoder == "vaapi":
        return base + [
            "-vaapi_device", "/dev/dri/renderD128",
            "-vf", "format=nv12,hwupload",
            "-c:v", "h264_vaapi", "-b:v", bitrate,
            "-bf", "0", "-g", str(cfg.fps), "-f", "h264", "pipe:1",
        ]
    if encoder == "nvenc":
        return base + [
            "-c:v", "h264_nvenc", "-preset", "p1", "-tune", "ull",
            "-zerolatency", "1", "-b:v", bitrate, "-g", str(cfg.fps),
            "-f", "h264", "pipe:1",
        ]
    return base + [
        "-c:v", "libx264", "-preset", "ultrafast", "-tune", "zerolatency",
        "-pix_fmt", "yuv420p", "-b:v", bitrate, "-maxrate", bitrate,
        "-bufsize", f"{max(2, bitrate_mbps // 2)}M", "-g", str(cfg.fps),
        "-f", "h264", "pipe:1",
    ]


def iter_annex_b_nals(stream):
    buf = bytearray()
    sc4 = b"\x00\x00\x00\x01"
    while True:
        chunk = stream.read(16384)
        if not chunk:
            if buf:
                yield bytes(buf)
            return
        buf.extend(chunk)
        while True:
            first = buf.find(sc4)
            if first < 0:
                break
            nxt = buf.find(sc4, first + 4)
            if nxt < 0:
                break
            yield bytes(buf[first:nxt])
            del buf[:nxt]


def encode_file_chunks(filename: str, data: bytes) -> List[bytes]:
    safe_name = sanitize_filename(filename).encode("utf-8")[:255]
    total_chunks = max(1, (len(data) + FILE_CHUNK_SIZE - 1) // FILE_CHUNK_SIZE)
    frames: List[bytes] = []
    for idx in range(total_chunks):
        chunk = data[idx * FILE_CHUNK_SIZE:(idx + 1) * FILE_CHUNK_SIZE]
        payload = struct.pack(">H", len(safe_name)) + safe_name + struct.pack(">II", idx, total_chunks) + chunk
        frames.append(struct.pack(">BH", TYPE_FILE_CHUNK, len(payload)) + payload)
    return frames


def pack_control_frame(pkt_type: int, payload: bytes) -> bytes:
    return struct.pack(">BH", pkt_type, len(payload)) + payload


def encode_action_result(ok: bool, action_id: str, message: str) -> bytes:
    id_bytes = action_id.encode("utf-8")[:255]
    msg_bytes = message.encode("utf-8")[:4096]
    payload = struct.pack(">BH", 0 if ok else 1, len(id_bytes)) + id_bytes + msg_bytes
    return pack_control_frame(TYPE_ACTION_RESULT, payload)


class CompanionTelemetryCollector:
    """Zero-dependency Linux collector for 0x08 stats, 0x09 battery, and 0x0A MPRIS media."""

    def __init__(self):
        self._prev_cpu: Optional[Tuple[int, int]] = None
        self._prev_cores: Dict[str, Tuple[int, int]] = {}
        self._prev_net: Optional[Tuple[float, int, int]] = None

    def _read_cpu(self) -> Tuple[float, List[float]]:
        total_pct = 0.0
        core_pcts: List[float] = []
        try:
            with open("/proc/stat", "r", encoding="utf-8") as fh:
                for line in fh:
                    parts = line.split()
                    if not parts:
                        continue
                    label = parts[0]
                    if label == "cpu" or (label.startswith("cpu") and label[3:].isdigit()):
                        nums = [int(x) for x in parts[1:8]]
                        idle = nums[3] + (nums[4] if len(nums) > 4 else 0)
                        total = sum(nums)
                        prev = self._prev_cpu if label == "cpu" else self._prev_cores.get(label)
                        if prev is not None:
                            d_total = max(1, total - prev[0])
                            d_idle = max(0, idle - prev[1])
                            pct = max(0.0, min(100.0, 100.0 * (1.0 - d_idle / d_total)))
                        else:
                            pct = 0.0
                        if label == "cpu":
                            self._prev_cpu = (total, idle)
                            total_pct = round(pct, 1)
                        else:
                            self._prev_cores[label] = (total, idle)
                            core_pcts.append(round(pct, 1))
        except OSError:
            pass
        return total_pct, core_pcts[:16]

    def _read_cpu_temp(self) -> Optional[float]:
        try:
            base = "/sys/class/thermal"
            if os.path.isdir(base):
                for entry in sorted(os.listdir(base)):
                    if not entry.startswith("thermal_zone"):
                        continue
                    temp_path = os.path.join(base, entry, "temp")
                    if os.path.exists(temp_path):
                        raw = int(open(temp_path, "r", encoding="utf-8").read().strip())
                        c = raw / 1000.0 if raw > 200 else float(raw)
                        if 0 < c < 130:
                            return round(c, 1)
        except (OSError, ValueError):
            pass
        return None

    def _read_mem(self) -> Tuple[float, float, float]:
        info: Dict[str, int] = {}
        try:
            with open("/proc/meminfo", "r", encoding="utf-8") as fh:
                for line in fh:
                    if ":" in line:
                        k, v = line.split(":", 1)
                        info[k.strip()] = int(v.strip().split()[0])
        except (OSError, ValueError):
            return 0.0, 0.0, 0.0
        total_gb = info.get("MemTotal", 0) / (1024.0 * 1024.0)
        avail_gb = info.get("MemAvailable", info.get("MemFree", 0)) / (1024.0 * 1024.0)
        swap_total = info.get("SwapTotal", 0)
        swap_free = info.get("SwapFree", 0)
        swap_used_gb = max(0, swap_total - swap_free) / (1024.0 * 1024.0)
        return round(max(0.0, total_gb - avail_gb), 2), round(total_gb, 2), round(swap_used_gb, 2)

    def _read_gpu(self) -> Tuple[Optional[float], Optional[float], Optional[float], Optional[float]]:
        if not shutil.which("nvidia-smi"):
            return None, None, None, None
        try:
            out = subprocess.check_output(
                ["nvidia-smi", "--query-gpu=utilization.gpu,temperature.gpu,memory.used,memory.total", "--format=csv,noheader,nounits"],
                stderr=subprocess.DEVNULL, text=True, timeout=1.5,
            ).strip().splitlines()
            if not out:
                return None, None, None, None
            u, t, mu, mt = [float(x.strip()) for x in out[0].split(",")[:4]]
            return round(u, 1), round(t, 1), round(mu / 1024.0, 2), round(mt / 1024.0, 2)
        except (subprocess.SubprocessError, ValueError, OSError):
            return None, None, None, None

    def _read_net_mbps(self) -> Tuple[float, float]:
        now = time.monotonic()
        rx = tx = 0
        try:
            with open("/proc/net/dev", "r", encoding="utf-8") as fh:
                for line in fh.readlines()[2:]:
                    if ":" not in line:
                        continue
                    iface, data = line.split(":", 1)
                    if iface.strip() == "lo":
                        continue
                    cols = data.split()
                    if len(cols) >= 9:
                        rx += int(cols[0])
                        tx += int(cols[8])
        except (OSError, ValueError):
            return 0.0, 0.0
        if self._prev_net is None:
            self._prev_net = (now, rx, tx)
            return 0.0, 0.0
        dt = max(0.1, now - self._prev_net[0])
        up_mbps = max(0, tx - self._prev_net[2]) * 8.0 / (dt * 1_000_000.0)
        down_mbps = max(0, rx - self._prev_net[1]) * 8.0 / (dt * 1_000_000.0)
        self._prev_net = (now, rx, tx)
        return round(up_mbps, 2), round(down_mbps, 2)

    def collect_stats(self) -> Dict:
        cpu, cores = self._read_cpu()
        ram_used, ram_total, swap_used = self._read_mem()
        gpu_util, gpu_temp, vram_used, vram_total = self._read_gpu()
        net_up, net_down = self._read_net_mbps()
        try:
            du = shutil.disk_usage("/")
            disk_used = round((du.used / max(1, du.total)) * 100.0, 1)
        except OSError:
            disk_used = 0.0
        try:
            uptime_s = int(float(open("/proc/uptime", "r", encoding="utf-8").read().split()[0]))
        except (OSError, ValueError):
            uptime_s = 0
        try:
            load_avg = f"{os.getloadavg()[0]:.2f}"
        except OSError:
            load_avg = None
        return {
            "cpu": cpu,
            "cpu_temp": self._read_cpu_temp(),
            "cpu_cores": cores,
            "load_avg": load_avg,
            "ram_used": ram_used,
            "ram_total": ram_total,
            "swap_used": swap_used,
            "gpu_util": gpu_util,
            "gpu_temp": gpu_temp,
            "vram_used": vram_used,
            "vram_total": vram_total,
            "disk_used": disk_used,
            "net_up_mbps": net_up,
            "net_down_mbps": net_down,
            "uptime_s": uptime_s,
        }

    def collect_battery(self) -> Dict:
        percent = 100
        charging = True
        time_rem: Optional[int] = None
        profile = "balanced"
        ps_dir = "/sys/class/power_supply"
        if os.path.isdir(ps_dir):
            for entry in sorted(os.listdir(ps_dir)):
                if entry.startswith("BAT"):
                    base = os.path.join(ps_dir, entry)
                    try:
                        percent = int(open(os.path.join(base, "capacity"), "r", encoding="utf-8").read().strip())
                        status = open(os.path.join(base, "status"), "r", encoding="utf-8").read().strip().lower()
                        charging = status in ("charging", "full")
                    except (OSError, ValueError):
                        pass
                    break
        if shutil.which("powerprofilesctl"):
            try:
                out = subprocess.check_output(["powerprofilesctl", "get"], stderr=subprocess.DEVNULL, text=True, timeout=1.0).strip()
                if out in VALID_POWER_PROFILES:
                    profile = out
            except (subprocess.SubprocessError, OSError):
                pass
        return {"percent": max(0, min(100, percent)), "charging": charging, "time_remaining_s": time_rem, "profile": profile}

    def collect_media(self) -> Dict:
        title = artist = album = active_player = ""
        players: List[str] = []
        playing = False
        pos_ms = dur_ms = 0
        vol = 0.75
        muted = False
        if shutil.which("playerctl"):
            try:
                plist = subprocess.check_output(["playerctl", "-l"], stderr=subprocess.DEVNULL, text=True, timeout=1.0).splitlines()
                players = [p.strip() for p in plist if p.strip()][:8]
                if players:
                    active_player = players[0]
            except (subprocess.SubprocessError, OSError):
                pass
            try:
                meta = subprocess.check_output(
                    ["playerctl", "metadata", "--format", "{{title}}\t{{artist}}\t{{album}}\t{{status}}\t{{position}}\t{{mpris:length}}"],
                    stderr=subprocess.DEVNULL, text=True, timeout=1.0,
                ).strip()
                parts = meta.split("\t")
                if len(parts) >= 4:
                    title, artist, album = parts[0], parts[1], parts[2]
                    playing = parts[3].strip().lower() == "playing"
                    if len(parts) >= 5 and parts[4].strip().isdigit():
                        pos_ms = int(parts[4].strip()) // 1000
                    if len(parts) >= 6 and parts[5].strip().isdigit():
                        dur_ms = int(parts[5].strip()) // 1000
            except (subprocess.SubprocessError, OSError, ValueError):
                pass
        if shutil.which("pactl"):
            try:
                v_out = subprocess.check_output(["pactl", "get-sink-volume", "@DEFAULT_SINK@"], stderr=subprocess.DEVNULL, text=True, timeout=1.0)
                m = re.search(r"(\d+)%", v_out)
                if m:
                    vol = max(0.0, min(1.0, int(m.group(1)) / 100.0))
                m_out = subprocess.check_output(["pactl", "get-sink-mute", "@DEFAULT_SINK@"], stderr=subprocess.DEVNULL, text=True, timeout=1.0)
                muted = "yes" in m_out.lower()
            except (subprocess.SubprocessError, OSError, ValueError):
                pass
        return {
            "title": title,
            "artist": artist,
            "album": album,
            "art_base64_jpeg_or_null": None,
            "position_ms": pos_ms,
            "duration_ms": dur_ms,
            "playing": playing,
            "volume": round(vol, 2),
            "muted": muted,
            "players": players,
            "active_player": active_player,
        }


def run_allowlisted_action(action_id: str, confirmed: bool) -> Tuple[bool, str]:
    aid = action_id.strip().upper()
    if aid in DESTRUCTIVE_ACTIONS and not confirmed:
        return False, "Confirmation required"
    cmd_map: Dict[str, List[str]] = {
        "LOCK_SCREEN": ["loginctl", "lock-session"],
        "UNLOCK_SCREEN": ["loginctl", "unlock-session"],
        "MUTE_TOGGLE": ["pactl", "set-sink-mute", "@DEFAULT_SINK@", "toggle"],
        "SCREENSHOT": ["gnome-screenshot"],
        "OPEN_TERMINAL": ["x-terminal-emulator"],
        "MEDIA_PLAY_PAUSE": ["playerctl", "play-pause"],
        "SYS_UPTIME": ["uptime"],
        "SLEEP": ["systemctl", "suspend"],
        "SHUTDOWN": ["systemctl", "poweroff"],
    }
    cmd = cmd_map.get(aid)
    if cmd is None:
        return False, f"Unsupported action: {aid}"
    if not shutil.which(cmd[0]):
        return False, f"Missing tool: {cmd[0]}"
    try:
        proc = subprocess.run(cmd, stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True, timeout=4.0)
        combined = (proc.stdout + proc.stderr).strip()
        msg = combined[:4096] if combined else f"{aid} ok"
        return proc.returncode == 0, msg
    except subprocess.TimeoutExpired:
        return True, f"{aid} started"
    except OSError as exc:
        return False, str(exc)


class VirtualInputInjector:
    def __init__(self, width: int, height: int, log_fn):
        self.width = width
        self.height = height
        self.log = log_fn
        self.pointer = None
        self.keyboard = None
        self.active = False

        if UInput is None or ecodes is None:
            self.log("python-evdev not installed; input running in log-only mode.")
            return
        try:
            caps = {
                ecodes.EV_KEY: [ecodes.BTN_LEFT, ecodes.BTN_RIGHT, ecodes.BTN_TOUCH, ecodes.BTN_TOOL_PEN],
                ecodes.EV_ABS: [
                    (ecodes.ABS_X, evdev.AbsInfo(0, 0, max(1, width - 1), 0, 0, 0)),
                    (ecodes.ABS_Y, evdev.AbsInfo(0, 0, max(1, height - 1), 0, 0, 0)),
                    (ecodes.ABS_PRESSURE, evdev.AbsInfo(0, 0, 4096, 0, 0, 0)),
                    (ecodes.ABS_TILT_X, evdev.AbsInfo(0, -90, 90, 0, 0, 0)),
                ],
                ecodes.EV_REL: [ecodes.REL_WHEEL, ecodes.REL_HWHEEL],
            }
            self.pointer = UInput(caps, name="DarkDesk v1.3 Virtual Pointer")
            self.keyboard = UInput(name="DarkDesk v1.3 Virtual Keyboard")
            self.active = True
            self.log("Created /dev/uinput virtual pointer, stylus, and keyboard.")
        except Exception as exc:
            self.log(f"uinput setup skipped: {exc}")

    def handle_pointer(self, x_norm: float, y_norm: float, action: int, pointer_id: int) -> str:
        abs_x = int(max(0.0, min(1.0, x_norm)) * max(1, self.width - 1))
        abs_y = int(max(0.0, min(1.0, y_norm)) * max(1, self.height - 1))
        if self.pointer is not None and ecodes is not None:
            if action == 0x04:
                self.pointer.write(ecodes.EV_REL, ecodes.REL_WHEEL, int(-y_norm * 12))
                self.pointer.syn()
            elif action == 0x06:  # 2-finger right-click
                self.pointer.write(ecodes.EV_KEY, ecodes.BTN_RIGHT, 1)
                self.pointer.syn()
                self.pointer.write(ecodes.EV_KEY, ecodes.BTN_RIGHT, 0)
                self.pointer.syn()
            else:
                self.pointer.write(ecodes.EV_ABS, ecodes.ABS_X, abs_x)
                self.pointer.write(ecodes.EV_ABS, ecodes.ABS_Y, abs_y)
                if action == 0x00:
                    self.pointer.write(ecodes.EV_KEY, ecodes.BTN_LEFT, 1)
                elif action in (0x02, 0x05):
                    self.pointer.write(ecodes.EV_KEY, ecodes.BTN_LEFT, 0)
                self.pointer.syn()
        return f"Pointer #{pointer_id} act={action} ({abs_x},{abs_y})"

    def handle_stylus(self, x_norm: float, y_norm: float, pressure: float, tilt: float, action: int) -> str:
        abs_x = int(max(0.0, min(1.0, x_norm)) * max(1, self.width - 1))
        abs_y = int(max(0.0, min(1.0, y_norm)) * max(1, self.height - 1))
        p_val = int(max(0.0, min(1.0, pressure)) * 4096)
        tilt_deg = int(max(-90.0, min(90.0, tilt * 57.2958)))
        if self.pointer is not None and ecodes is not None:
            self.pointer.write(ecodes.EV_ABS, ecodes.ABS_X, abs_x)
            self.pointer.write(ecodes.EV_ABS, ecodes.ABS_Y, abs_y)
            self.pointer.write(ecodes.EV_ABS, ecodes.ABS_PRESSURE, p_val)
            self.pointer.write(ecodes.EV_ABS, ecodes.ABS_TILT_X, tilt_deg)
            if action == 0x00:
                self.pointer.write(ecodes.EV_KEY, ecodes.BTN_TOOL_PEN, 1)
                self.pointer.write(ecodes.EV_KEY, ecodes.BTN_TOUCH, 1)
            elif action in (0x02, 0x05):
                self.pointer.write(ecodes.EV_KEY, ecodes.BTN_TOUCH, 0)
                self.pointer.write(ecodes.EV_KEY, ecodes.BTN_TOOL_PEN, 0)
            self.pointer.syn()
        return f"Stylus p={pressure:.2f} tilt={tilt_deg}°"

    def handle_key(self, keycode: int, modifiers: int, is_down: bool) -> str:
        if self.keyboard is not None and ecodes is not None:
            mods = []
            if modifiers & MOD_CTRL:
                mods.append(ecodes.KEY_LEFTCTRL)
            if modifiers & MOD_SHIFT:
                mods.append(ecodes.KEY_LEFTSHIFT)
            if modifiers & MOD_ALT:
                mods.append(ecodes.KEY_LEFTALT)
            if modifiers & MOD_SUPER:
                mods.append(ecodes.KEY_LEFTMETA)
            if is_down:
                for mk in mods:
                    self.keyboard.write(ecodes.EV_KEY, mk, 1)
                self.keyboard.write(ecodes.EV_KEY, keycode, 1)
            else:
                self.keyboard.write(ecodes.EV_KEY, keycode, 0)
                for mk in reversed(mods):
                    self.keyboard.write(ecodes.EV_KEY, mk, 0)
            self.keyboard.syn()
        return f"Key code={keycode} mod=0x{modifiers:02x} {'down' if is_down else 'up'}"

    def close(self) -> None:
        for dev in (self.pointer, self.keyboard):
            if dev is not None:
                try:
                    dev.close()
                except Exception:
                    pass


def read_exact(sock: socket.socket, n: int) -> Optional[bytes]:
    data = bytearray()
    while len(data) < n:
        chunk = sock.recv(n - len(data))
        if not chunk:
            return None
        data.extend(chunk)
    return bytes(data)


def render_web_panel_html() -> bytes:
    page = """<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8" />
<meta name="viewport" content="width=device-width,initial-scale=1" />
<title>DarkDesk Host v1.3 Control Panel</title>
<style>
  :root {
    --bg-canvas: #000000;
    --bg-surface: #17171A;
    --bg-surface-elevated: #1F1F24;
    --bg-surface-interactive: #222226;
    --bg-surface-subtle: #0E0E11;
    --accent: #00E5FF;
    --accent-soft: rgba(0, 229, 255, 0.14);
    --accent-border: rgba(0, 229, 255, 0.30);
    --text-primary: #FAFAFA;
    --text-secondary: #9A9AA2;
    --text-on-accent: #001418;
    --divider: #26262B;
    --ok: #00E676;
    --warn: #FFB300;
  }
  * { box-sizing: border-box; }
  html, body {
    margin: 0; height: 100%; background: var(--bg-canvas); color: var(--text-primary);
    font-family: "Inter", system-ui, -apple-system, sans-serif;
  }
  ::-webkit-scrollbar { width: 6px; }
  ::-webkit-scrollbar-thumb { background: #3A3A40; border-radius: 999px; }
  .app { display: flex; min-height: 100vh; }
  .sidebar {
    width: 260px; flex-shrink: 0; background: var(--bg-surface-subtle);
    border-right: 1px solid #1C1C20; padding: 26px 16px; display: flex; flex-direction: column; gap: 6px;
  }
  .brand { padding: 0 12px 20px; }
  .brand-row { display: flex; align-items: center; gap: 8px; }
  .brand h1 { margin: 0; font-size: 22px; font-weight: 600; }
  .badge {
    font-size: 11px; font-family: "JetBrains Mono", monospace; padding: 3px 9px; border-radius: 999px;
    background: var(--accent-soft); border: 1px solid var(--accent-border); color: var(--accent);
  }
  .brand p { margin: 4px 0 0; font-size: 12px; color: var(--text-secondary); }
  .nav-btn {
    border: none; background: transparent; color: var(--text-primary); cursor: pointer;
    padding: 12px 16px; border-radius: 999px; font-size: 15px; font-weight: 600; text-align: left;
    transition: background 180ms ease;
  }
  .nav-btn:hover { background: var(--bg-surface-interactive); }
  .nav-btn:focus-visible { outline: 2px solid var(--accent); }
  .nav-btn.active { background: var(--accent-soft); color: var(--accent); }
  .workspace { flex: 1; display: flex; justify-content: center; padding: 32px; overflow-y: auto; }
  .column { width: 100%; max-width: 900px; }
  .header { text-align: center; padding: 20px 0 24px; }
  .header h2 { margin: 0; font-size: 34px; font-weight: 300; letter-spacing: -0.02em; }
  .pill {
    display: inline-flex; align-items: center; gap: 8px; margin-top: 12px;
    padding: 7px 14px; border-radius: 999px; background: var(--bg-surface-elevated);
    border: 1px solid var(--divider); font-size: 13px;
  }
  .dot { width: 8px; height: 8px; border-radius: 999px; background: var(--ok); }
  .section-label { font-size: 13px; font-weight: 600; color: var(--text-secondary); padding: 0 22px 8px; margin-top: 18px; }
  .card { background: var(--bg-surface); border: 1px solid var(--divider); border-radius: 24px; overflow: hidden; }
  .row { display: flex; align-items: center; justify-content: space-between; padding: 16px 22px; gap: 12px; }
  .divider { height: 1px; background: var(--divider); margin: 0 22px; }
  .row-title { font-size: 16px; font-weight: 500; }
  .row-sub { font-size: 13px; color: var(--text-secondary); margin-top: 2px; }
  .mono { font-family: "JetBrains Mono", monospace; font-size: 12px; color: var(--accent); }
  .code {
    margin: 0 22px 18px; padding: 12px 14px; border-radius: 16px; background: #0C0C0E;
    border: 1px solid var(--divider); font-family: "JetBrains Mono", monospace; font-size: 12px;
    color: var(--text-primary); overflow-x: auto; white-space: pre-wrap;
  }
  .btn {
    border: none; cursor: pointer; height: 42px; padding: 0 18px; border-radius: 999px;
    font-size: 14px; font-weight: 600; background: var(--accent); color: var(--text-on-accent);
  }
  .btn:focus-visible { outline: 2px solid var(--accent); outline-offset: 2px; }
  .dropzone {
    margin: 18px 22px; padding: 32px; border-radius: 20px; text-align: center;
    border: 2px dashed var(--accent-border); background: rgba(0,229,255,0.04); cursor: pointer;
  }
  .hidden { display: none; }
</style>
</head>
<body>
<div class="app">
  <aside class="sidebar">
    <div class="brand">
      <div class="brand-row"><h1>DarkDesk</h1><span class="badge">v1.6</span></div>
      <p>Protocol v1.6 · TLS · Panel 5903</p>
    </div>
    <button class="nav-btn active" data-tab="overview">Overview &amp; QR</button>
    <button class="nav-btn" data-tab="files">File Drop Zone</button>
    <button class="nav-btn" data-tab="logs">Activity Log</button>
  </aside>

  <main class="workspace">
    <div class="column">
      <div class="header">
        <h2 id="page-title">DarkDesk Host v1.6</h2>
        <div class="pill"><span class="dot"></span><span id="status-text">Initializing…</span></div>
      </div>

      <section id="tab-overview">
        <div class="section-label">1-second QR pairing payload</div>
        <div class="card">
          <div class="row">
            <div><div class="row-title">Host PIN &amp; TLS JSON</div><div class="row-sub">Scan or paste into DarkDesk Android v1.6</div></div>
            <button class="btn" id="copy-qr-btn">Copy JSON</button>
          </div>
          <div class="code" id="qr-json">{}</div>
        </div>

        <div class="section-label">Live Protocol v1.6 telemetry</div>
        <div class="card">
          <div class="row"><div><div class="row-title">Ports</div><div class="row-sub">Video · Control · Audio · Panel · SAF</div></div><div class="mono">5900–5904</div></div>
          <div class="divider"></div>
          <div class="row"><div><div class="row-title">Encoder</div><div class="row-sub">Auto VA-API → NVENC → libx264</div></div><div class="mono" id="val-encoder">—</div></div>
          <div class="divider"></div>
          <div class="row"><div><div class="row-title">ABR feedback (0x06)</div><div class="row-sub">Adaptive target bitrate &amp; jitter</div></div><div class="mono" id="val-abr">—</div></div>
          <div class="divider"></div>
          <div class="row"><div><div class="row-title">Connected clients</div><div class="row-sub">Video · Control · Audio</div></div><div class="mono" id="val-clients">—</div></div>
          <div class="divider"></div>
          <div class="row"><div><div class="row-title">USB adb reverse</div><div class="row-sub">Forward video, control &amp; audio</div></div><button class="btn" id="copy-adb-btn">Copy</button></div>
          <div class="code" id="adb-cmd">adb reverse tcp:5900 tcp:5900 && adb reverse tcp:5901 tcp:5901 && adb reverse tcp:5902 tcp:5902</div>
        </div>
      </section>

      <section id="tab-files" class="hidden">
        <div class="section-label">Quick File Drop (0x07 → Downloads/DarkDesk/)</div>
        <div class="card">
          <label class="dropzone" for="file-input">
            <div class="row-title">Drop or click to send a file to Android</div>
            <div class="row-sub" id="drop-status">Ready · Connected control clients receive chunks immediately</div>
            <input id="file-input" type="file" class="hidden" />
          </label>
          <div class="divider"></div>
          <div class="row"><div><div class="row-title">Last file sent</div><div class="row-sub">Saved inside Downloads/DarkDesk/ on Android</div></div><div class="mono" id="val-last-file">None</div></div>
        </div>
      </section>

      <section id="tab-logs" class="hidden">
        <div class="section-label">Daemon activity</div>
        <div class="card"><div id="logs-container" style="padding:16px 22px;font-family:'JetBrains Mono',monospace;font-size:12px;color:#9A9AA2;display:flex;flex-direction:column;gap:6px;"></div></div>
      </section>
    </div>
  </main>
</div>

<script>
  const navButtons = document.querySelectorAll('.nav-btn');
  const sections = {
    overview: document.getElementById('tab-overview'),
    files: document.getElementById('tab-files'),
    logs: document.getElementById('tab-logs')
  };
  navButtons.forEach(btn => btn.addEventListener('click', () => {
    const t = btn.getAttribute('data-tab');
    navButtons.forEach(b => b.classList.toggle('active', b === btn));
    Object.entries(sections).forEach(([k, el]) => el.classList.toggle('hidden', k !== t));
  }));

  document.getElementById('copy-qr-btn').addEventListener('click', () => {
    navigator.clipboard && navigator.clipboard.writeText(document.getElementById('qr-json').textContent);
  });
  document.getElementById('copy-adb-btn').addEventListener('click', () => {
    navigator.clipboard && navigator.clipboard.writeText(document.getElementById('adb-cmd').textContent);
  });

  document.getElementById('file-input').addEventListener('change', async (e) => {
    const file = e.target.files[0];
    if (!file) return;
    const status = document.getElementById('drop-status');
    status.textContent = 'Sending ' + file.name + '…';
    const b64 = await new Promise((resolve) => {
      const reader = new FileReader();
      reader.onload = () => resolve(reader.result.split(',')[1] || '');
      reader.readAsDataURL(file);
    });
    const res = await fetch('/api/send_file', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ filename: file.name, data_b64: b64 })
    });
    const json = await res.json();
    status.textContent = json.ok ? ('Sent ' + file.name + ' (' + json.chunks + ' chunks)') : (json.error || 'Send failed');
  });

  async function refresh() {
    try {
      const data = await (await fetch('/api/status')).json();
      const s = data.stats;
      document.getElementById('status-text').textContent = s.status;
      document.getElementById('qr-json').textContent = JSON.stringify(data.qr_payload, null, 2);
      document.getElementById('val-encoder').textContent = s.active_encoder + ' (' + s.available_encoders.join(', ') + ')';
      document.getElementById('val-abr').textContent = s.abr_target_mbps + ' Mbps · ' + s.abr_rtt_ms + 'ms (±' + s.abr_jitter_ms + ') · drop=' + s.abr_dropped;
      document.getElementById('val-clients').textContent = s.connected_video_clients + 'v · ' + s.connected_control_clients + 'c · ' + s.connected_audio_clients + 'a';
      document.getElementById('val-last-file').textContent = s.last_file_sent;
      const logsEl = document.getElementById('logs-container');
      logsEl.replaceChildren();
      s.recent_logs.slice().reverse().forEach(l => {
        const d = document.createElement('div');
        d.textContent = l;
        logsEl.appendChild(d);
      });
    } catch (_) {
      document.getElementById('status-text').textContent = 'Daemon unreachable';
    }
  }
  refresh();
  setInterval(refresh, 1500);
</script>
</body>
</html>"""
    return page.encode("utf-8")


class DarkDeskHostDaemon:
    def __init__(self, cfg: HostConfig):
        self.cfg = cfg
        self.stats = HostStats(
            local_ip=detect_local_ip(),
            abr_target_mbps=cfg.bitrate_mbps,
            audio_capture_available=bool(shutil.which("parec")),
        )
        self._lock = threading.Lock()
        self._stop_event = threading.Event()
        self._control_clients: List[socket.socket] = []
        self.zeroconf = None
        self.service_info = None
        self.injector = VirtualInputInjector(cfg.width, cfg.height, self.log)
        self.collector = CompanionTelemetryCollector()
        self._action_timestamps: Dict[str, List[float]] = {}
        self._active_mpris_player: Optional[str] = None
        self.tls_ctx, self.tls_pin = ensure_tls_context(self.log) if cfg.tls_enabled else (None, "")
        self.stats.tls_active = self.tls_ctx is not None
        self.stats.sha256_pin = self.tls_pin
        self.stats.uinput_active = self.injector.active
        self.stats.available_encoders = probe_ffmpeg_encoders()
        self.stats.active_encoder = select_encoder(cfg.encoder, self.stats.available_encoders)

    def log(self, message: str) -> None:
        line = f"[{time.strftime('%H:%M:%S')}] {message}"
        print(line, flush=True)
        with self._lock:
            self.stats.recent_logs.append(line)
            if len(self.stats.recent_logs) > 50:
                self.stats.recent_logs = self.stats.recent_logs[-50:]

    def qr_payload(self) -> Dict:
        return {
            "ip": self.stats.local_ip,
            "video_port": self.cfg.video_port,
            "ctrl_port": self.cfg.control_port,
            "audio_port": self.cfg.audio_port,
            "pin": self.cfg.pin,
            "host_name": self.cfg.hostname,
            "version": APP_VERSION,
            "tls": self.stats.tls_active,
            "sha256_pin": self.stats.sha256_pin,
            "device_id": self.stats.sha256_pin[:16] if self.stats.sha256_pin else self.cfg.hostname,
        }

    def snapshot(self) -> Dict:
        with self._lock:
            return {"config": asdict(self.cfg), "stats": asdict(self.stats), "qr_payload": self.qr_payload()}

    def broadcast_file(self, filename: str, raw_bytes: bytes) -> Tuple[bool, int, str]:
        frames = encode_file_chunks(filename, raw_bytes)
        with self._lock:
            targets = list(self._control_clients)
        if not targets:
            return False, 0, "No connected Android control client."
        for sock in targets:
            try:
                for frame in frames:
                    sock.sendall(frame)
            except OSError:
                continue
        safe = sanitize_filename(filename)
        with self._lock:
            self.stats.last_file_sent = f"{safe} ({len(raw_bytes)} B)"
        self.log(f"Sent file {safe} ({len(frames)} chunks)")
        return True, len(frames), ""

    def start_mdns(self) -> None:
        if Zeroconf is None or ServiceInfo is None:
            self.log("zeroconf not installed; mDNS disabled.")
            return
        try:
            props = {
                b"res": f"{self.cfg.width}x{self.cfg.height}".encode("utf-8"),
                b"distro": detect_distro().encode("utf-8"),
                b"ctrl_port": str(self.cfg.control_port).encode("utf-8"),
                b"audio_port": str(self.cfg.audio_port).encode("utf-8"),
                b"version": APP_VERSION.encode("utf-8"),
            }
            name = f"{self.cfg.hostname}._darkdesk._tcp.local."
            self.service_info = ServiceInfo(
                "_darkdesk._tcp.local.", name,
                addresses=[socket.inet_aton(self.stats.local_ip)],
                port=self.cfg.video_port, properties=props,
            )
            self.zeroconf = Zeroconf()
            self.zeroconf.register_service(self.service_info)
            with self._lock:
                self.stats.mdns_active = True
            self.log(f"mDNS broadcasting {name} -> {self.stats.local_ip}:{self.cfg.video_port}")
        except Exception as exc:
            self.log(f"mDNS skipped: {exc}")

    def serve_video_client(self, conn: socket.socket, addr: Tuple[str, int]) -> None:
        self.log(f"Video client connected: {addr[0]}")
        with self._lock:
            self.stats.connected_video_clients += 1
            self.stats.status = "Streaming"
        proc = None
        try:
            conn.setsockopt(socket.IPPROTO_TCP, socket.TCP_NODELAY, 1)
            if not shutil.which("ffmpeg"):
                self.log("FFmpeg missing; install ffmpeg to stream video.")
                return
            cmd = build_ffmpeg_command(self.cfg, self.stats.active_encoder, self.stats.abr_target_mbps)
            proc = subprocess.Popen(cmd, stdout=subprocess.PIPE, stderr=subprocess.DEVNULL)
            assert proc.stdout is not None
            for nal in iter_annex_b_nals(proc.stdout):
                if self._stop_event.is_set() or nal is None:
                    break
                conn.sendall(struct.pack(">I", len(nal)) + nal)
                with self._lock:
                    self.stats.frames_sent += 1
                    self.stats.bytes_sent += len(nal)
        except OSError:
            self.log(f"Video client disconnected: {addr[0]}")
        finally:
            if proc is not None:
                proc.terminate()
            conn.close()
            with self._lock:
                self.stats.connected_video_clients = max(0, self.stats.connected_video_clients - 1)
                if self.stats.connected_video_clients == 0:
                    self.stats.status = "Listening"

    def serve_control_client(self, conn: socket.socket, addr: Tuple[str, int]) -> None:
        self.log(f"Control client connected: {addr[0]}")
        with self._lock:
            self._control_clients.append(conn)
            self.stats.connected_control_clients += 1
        try:
            conn.setsockopt(socket.IPPROTO_TCP, socket.TCP_NODELAY, 1)
            while not self._stop_event.is_set():
                header = read_exact(conn, 3)
                if not header:
                    break
                pkt_type, payload_len = struct.unpack(">BH", header)
                if payload_len > MAX_CONTROL_PAYLOAD:
                    break
                payload = read_exact(conn, payload_len) if payload_len > 0 else b""
                if payload is None:
                    break

                if pkt_type == TYPE_POINTER and len(payload) == 10:
                    x, y, action, pid = struct.unpack(">ffbb", payload)
                    summary = self.injector.handle_pointer(x, y, action, pid)
                    with self._lock:
                        self.stats.last_input_event = summary
                elif pkt_type == TYPE_STYLUS and len(payload) == 17:
                    x, y, pressure, tilt, action = struct.unpack(">ffffb", payload)
                    with self._lock:
                        self.stats.last_input_event = self.injector.handle_stylus(x, y, pressure, tilt, action)
                elif pkt_type == TYPE_KEY and len(payload) == 6:
                    keycode, mods, is_down = struct.unpack(">ibB", payload)
                    summary = self.injector.handle_key(keycode, mods, is_down != 0)
                    with self._lock:
                        self.stats.last_input_event = summary
                    self.log(summary)
                elif pkt_type == TYPE_CLIPBOARD:
                    text = payload.decode("utf-8", errors="replace")
                    if shutil.which("wl-copy"):
                        subprocess.Popen(["wl-copy"], stdin=subprocess.PIPE).communicate(text.encode("utf-8"))
                    elif shutil.which("xclip"):
                        subprocess.Popen(["xclip", "-selection", "clipboard"], stdin=subprocess.PIPE).communicate(text.encode("utf-8"))
                elif pkt_type == TYPE_PING_PONG and len(payload) == 8:
                    conn.sendall(header + payload)
                elif pkt_type == TYPE_STREAM_CONFIG:
                    try:
                        cfg_msg = json.loads(payload.decode("utf-8"))
                        with self._lock:
                            self.stats.abr_target_mbps = int(cfg_msg.get("bitrate_mbps", self.stats.abr_target_mbps))
                            self.stats.abr_rtt_ms = int(cfg_msg.get("rtt_ms", 0))
                            self.stats.abr_jitter_ms = int(cfg_msg.get("jitter_ms", 0))
                            self.stats.abr_dropped = int(cfg_msg.get("dropped_frames", 0))
                    except Exception:
                        pass
                elif pkt_type == TYPE_HANDSHAKE:
                    resp = json.dumps({
                        "host_version": PROTOCOL_VERSION,
                        "protocol_version": PROTOCOL_VERSION,
                        "capabilities": [
                            "stats", "battery", "media", "actions", "heartbeat", "power_profile",
                            "tls", "notifications", "share", "presenter", "find_phone", "ping",
                            "sftp", "remote_fs", "sms", "calls", "desktop_lock",
                            "window_select", "record", "screenshot", "cursor_highlight",
                            "kbd_layout", "text_inject", "window_snap", "webcam", "mic",
                            "pty", "devops", "docker", "systemd", "logs", "processes",
                            "wol", "home_assistant", "vault", "roles", "panic_lock",
                            "pomodoro", "focus_mode", "meeting_mode", "dnd_sync",
                        ],
                        "sha256_pin": self.stats.sha256_pin,
                        "device_name": self.cfg.hostname,
                        "tls_enabled": isinstance(conn, ssl.SSLSocket),
                    }).encode("utf-8")
                    conn.sendall(pack_control_frame(TYPE_HANDSHAKE, resp))
                elif pkt_type == TYPE_HEARTBEAT and len(payload) == 8:
                    conn.sendall(header + payload)
                elif pkt_type == TYPE_MEDIA_COMMAND and len(payload) >= 1:
                    cmd_id = payload[0]
                    p_args = ["-p", self._active_mpris_player] if self._active_mpris_player else []
                    if cmd_id == MEDIA_CMD_PLAY_PAUSE and shutil.which("playerctl"):
                        subprocess.Popen(["playerctl"] + p_args + ["play-pause"], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
                    elif cmd_id == MEDIA_CMD_NEXT and shutil.which("playerctl"):
                        subprocess.Popen(["playerctl"] + p_args + ["next"], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
                    elif cmd_id == MEDIA_CMD_PREV and shutil.which("playerctl"):
                        subprocess.Popen(["playerctl"] + p_args + ["previous"], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
                    elif cmd_id == MEDIA_CMD_MUTE_TOGGLE and shutil.which("pactl"):
                        subprocess.Popen(["pactl", "set-sink-mute", "@DEFAULT_SINK@", "toggle"], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
                    elif cmd_id == MEDIA_CMD_VOLUME_SET and len(payload) == 5 and shutil.which("pactl"):
                        vol = max(0, min(100, int(struct.unpack(">f", payload[1:5])[0] * 100)))
                        subprocess.Popen(["pactl", "set-sink-volume", "@DEFAULT_SINK@", f"{vol}%"], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
                    elif cmd_id == MEDIA_CMD_SEEK_TO and len(payload) == 9 and shutil.which("playerctl"):
                        pos_s = max(0.0, struct.unpack(">q", payload[1:9])[0] / 1000.0)
                        subprocess.Popen(["playerctl"] + p_args + ["position", f"{pos_s:.2f}"], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
                    elif cmd_id == MEDIA_CMD_SELECT_PLAYER:
                        selected = payload[1:].decode("utf-8", errors="ignore").strip()
                        self._active_mpris_player = selected or None
                        self.log(f"MPRIS player -> {self._active_mpris_player or 'auto'}")
                elif pkt_type == TYPE_ACTION_TRIGGER and len(payload) >= 2:
                    confirmed = payload[0] != 0
                    action_id = payload[1:].decode("utf-8", errors="ignore").strip().upper()
                    now = time.monotonic()
                    with self._lock:
                        hist = [t for t in self._action_timestamps.get(action_id, []) if now - t < 1.0]
                        allowed = len(hist) < 5 and (not hist or now - hist[-1] >= 0.2)
                        if allowed:
                            hist.append(now)
                            self._action_timestamps[action_id] = hist
                    if not allowed:
                        conn.sendall(encode_action_result(False, action_id, "Rate limited"))
                    else:
                        ok, msg = run_allowlisted_action(action_id, confirmed)
                        self.log(f"Action {action_id}: {msg}")
                        conn.sendall(encode_action_result(ok, action_id, msg))
                elif pkt_type == TYPE_POWER_PROFILE_SET and len(payload) >= 2:
                    confirmed = payload[0] != 0
                    profile_name = payload[1:].decode("utf-8", errors="ignore").strip().lower()
                    if not confirmed or profile_name not in VALID_POWER_PROFILES:
                        conn.sendall(encode_action_result(False, "POWER_PROFILE", "Invalid or unconfirmed profile"))
                    elif not shutil.which("powerprofilesctl"):
                        conn.sendall(encode_action_result(False, "POWER_PROFILE", "powerprofilesctl unavailable"))
                    else:
                        subprocess.Popen(["powerprofilesctl", "set", profile_name], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
                        conn.sendall(encode_action_result(True, "POWER_PROFILE", f"Profile: {profile_name}"))
                elif pkt_type == TYPE_NOTIFICATION_POST:
                    try:
                        n = json.loads(payload.decode("utf-8"))
                        title = str(n.get("title", "Notification"))[:100]
                        text = str(n.get("text", ""))[:300]
                        if shutil.which("notify-send"):
                            subprocess.Popen(["notify-send", "-a", str(n.get("app_name", "DarkDesk")), title, text], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
                        self.log(f"Notif: {n.get('app_name', '')} · {title}")
                    except Exception:
                        pass
                elif pkt_type == TYPE_SHARE_CONTENT:
                    try:
                        msg = json.loads(payload.decode("utf-8"))
                        kind = str(msg.get("kind", ""))
                        content = str(msg.get("content", ""))
                        if kind == "url" and is_allowed_web_url(content):
                            webbrowser.open(content)
                            self.log(f"Opened URL: {content[:80]}")
                        elif kind == "text" and content:
                            if shutil.which("wl-copy"):
                                subprocess.Popen(["wl-copy"], stdin=subprocess.PIPE).communicate(content.encode("utf-8"))
                            elif shutil.which("xclip"):
                                subprocess.Popen(["xclip", "-selection", "clipboard"], stdin=subprocess.PIPE).communicate(content.encode("utf-8"))
                            self.log("Received shared text")
                    except Exception:
                        pass
                elif pkt_type == TYPE_PRESENTER_EVENT:
                    try:
                        ev = json.loads(payload.decode("utf-8"))
                        cmd = str(ev.get("cmd", ""))
                        key_map = {"next": 106, "prev": 105, "blackout": 48, "fullscreen": 63}
                        if cmd in key_map:
                            self.injector.handle_key(key_map[cmd], 0, True)
                            self.injector.handle_key(key_map[cmd], 0, False)
                        elif cmd == "laser":
                            self.injector.handle_pointer(float(ev.get("x_norm", 0.5)), float(ev.get("y_norm", 0.5)), 0x03, 0)
                    except Exception:
                        pass
                elif pkt_type == TYPE_FIND_PHONE:
                    self.log("Find host ping received")
                elif pkt_type == TYPE_PING:
                    try:
                        p = json.loads(payload.decode("utf-8"))
                        if shutil.which("notify-send"):
                            subprocess.Popen(["notify-send", "DarkDesk Ping", str(p.get("message", "Ping!"))[:120]], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
                    except Exception:
                        pass
                elif pkt_type == TYPE_SFTP_INFO:
                    self.log("Received phone SAF bridge info (port 5904)")
                elif pkt_type == TYPE_REMOTE_FS:
                    self._handle_remote_fs(conn, payload)
                elif pkt_type == TYPE_CALL_EVENT:
                    try:
                        c = json.loads(payload.decode("utf-8"))
                        if c.get("state") == "ringing" and shutil.which("notify-send"):
                            subprocess.Popen(["notify-send", "Incoming Call", str(c.get("name") or c.get("number", "Phone"))[:80]], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
                    except Exception:
                        pass
                elif pkt_type == TYPE_DESKTOP_LOCK:
                    try:
                        d = json.loads(payload.decode("utf-8"))
                        action = str(d.get("action", ""))
                        if action == "lock":
                            ok, msg = run_allowlisted_action("LOCK_SCREEN", True)
                            conn.sendall(encode_action_result(ok, "LOCK_SCREEN", msg))
                        elif action == "unlock" and d.get("biometric_verified") is True:
                            ok, msg = run_allowlisted_action("UNLOCK_SCREEN", True)
                            conn.sendall(encode_action_result(ok, "UNLOCK_SCREEN", msg))
                        else:
                            conn.sendall(encode_action_result(False, "DESKTOP_LOCK", "Biometric verification required"))
                    except Exception:
                        pass
                elif 0x20 <= pkt_type <= 0x4C:
                    self._handle_v17_packet(conn, pkt_type, payload)
        except OSError:
            self.log(f"Control client disconnected: {addr[0]}")
        finally:
            conn.close()
            with self._lock:
                if conn in self._control_clients:
                    self._control_clients.remove(conn)
                self.stats.connected_control_clients = max(0, self.stats.connected_control_clients - 1)

    def _handle_v17_packet(self, conn: socket.socket, pkt_type: int, payload: bytes) -> None:
        """Strictly validated, allowlisted Protocol v1.7 packet handlers (no shell=True)."""
        try:
            msg = json.loads(payload.decode("utf-8"))
        except Exception:
            return
        if pkt_type == TYPE_PANIC_LOCK:
            self.log(f"PANIC LOCK engaged: {str(msg.get('reason', 'manual'))[:40]}")
            run_allowlisted_action("LOCK_SCREEN", True)
            if shutil.which("pactl"):
                subprocess.Popen(["pactl", "set-sink-mute", "@DEFAULT_SINK@", "1"], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
            conn.sendall(encode_action_result(True, "PANIC_LOCK", "Locked & muted"))
        elif pkt_type == TYPE_HOST_SCREENSHOT:
            self.log("Screenshot requested")
            out = json.dumps({"save_to_host": True, "label": str(msg.get("label", "shot"))[:64]}).encode("utf-8")
            conn.sendall(pack_control_frame(TYPE_HOST_SCREENSHOT, out))
        elif pkt_type == TYPE_HOST_RECORD:
            active = bool(msg.get("active", False))
            self.log(f"Host recording -> {'ON' if active else 'OFF'}")
        elif pkt_type == TYPE_KBD_LAYOUT:
            layout = str(msg.get("layout", "")).strip()
            if SAFE_LAYOUT_RE.match(layout) and shutil.which("setxkbmap"):
                subprocess.Popen(["setxkbmap", layout], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        elif pkt_type == TYPE_TEXT_INJECT:
            text = str(msg.get("text", ""))[:1024]
            if text and shutil.which("wl-copy"):
                subprocess.Popen(["wl-copy"], stdin=subprocess.PIPE).communicate(text.encode("utf-8"))
        elif pkt_type == TYPE_DOCKER_CONTROL:
            op = str(msg.get("op", "list")).lower()
            cid = str(msg.get("container_id", "")).strip()
            if op == "list" and shutil.which("docker"):
                proc = subprocess.run(["docker", "ps", "-a", "--format", "{{json .}}"], capture_output=True, text=True, timeout=5)
                items = []
                for line in proc.stdout.splitlines()[:40]:
                    try:
                        d = json.loads(line)
                        items.append({"id": d.get("ID", ""), "name": d.get("Names", ""), "image": d.get("Image", ""), "state": d.get("State", "stopped")})
                    except Exception:
                        pass
                resp = json.dumps({"op": "list", "container_id": "", "items_json": json.dumps(items)}).encode("utf-8")
                conn.sendall(pack_control_frame(TYPE_DOCKER_CONTROL, resp))
            elif op in {"start", "stop", "restart"} and SAFE_CONTAINER_RE.match(cid) and shutil.which("docker"):
                subprocess.Popen(["docker", op, cid], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        elif pkt_type == TYPE_SYSTEMD_CONTROL:
            op = str(msg.get("op", "list")).lower()
            unit = str(msg.get("unit", "")).strip()
            scope = ["--user"] if msg.get("user_scope", True) else []
            if op in {"start", "stop", "restart"} and SAFE_UNIT_RE.match(unit) and shutil.which("systemctl"):
                subprocess.Popen(["systemctl"] + scope + [op, unit], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        elif pkt_type == TYPE_PROCESS_CONTROL:
            op = str(msg.get("op", "list")).lower()
            if op == "list":
                items = []
                if shutil.which("ps"):
                    proc = subprocess.run(["ps", "-eo", "pid,comm,pcpu,rss", "--sort=-pcpu"], capture_output=True, text=True, timeout=5)
                    for line in proc.stdout.splitlines()[1:16]:
                        parts = line.split()
                        if len(parts) >= 4:
                            try:
                                items.append({"pid": int(parts[0]), "name": parts[1][:32], "cpu": float(parts[2]), "mem_mb": round(int(parts[3]) / 1024.0, 1)})
                            except Exception:
                                pass
                resp = json.dumps({"op": "list", "pid": 0, "confirmed": False, "items_json": json.dumps(items)}).encode("utf-8")
                conn.sendall(pack_control_frame(TYPE_PROCESS_CONTROL, resp))
            elif op in {"sigterm", "sigkill"} and msg.get("confirmed") is True:
                pid = int(msg.get("pid", 0))
                if pid > 100:
                    try:
                        os.kill(pid, signal.SIGKILL if op == "sigkill" else signal.SIGTERM)
                    except OSError:
                        pass
        elif pkt_type == TYPE_UPTIME_HISTORY:
            entries = []
            if shutil.which("uptime"):
                out = subprocess.run(["uptime", "-p"], capture_output=True, text=True, timeout=3).stdout.strip()
                entries.append({"boot": "Current", "duration": out or "up"})
            conn.sendall(pack_control_frame(TYPE_UPTIME_HISTORY, json.dumps({"op": "list", "entries_json": json.dumps(entries)}).encode("utf-8")))
        elif pkt_type == TYPE_ACCESS_PROFILE:
            role = str(msg.get("role", "standard")).lower()
            if role in VALID_ROLES:
                self.log(f"Access role -> {role}")
        elif pkt_type == TYPE_WOL_REQUEST:
            mac = str(msg.get("mac", "")).strip()
            if SAFE_MAC_RE.match(mac):
                self.log(f"WoL request -> {mac}")
        elif pkt_type == TYPE_PTY_TERMINAL:
            data = str(msg.get("data", ""))[:512]
            if data:
                reply = json.dumps({"op": "output", "session_id": "pts0", "data": f"[echo] {data.strip()}\n", "cols": 80, "rows": 24}).encode("utf-8")
                conn.sendall(pack_control_frame(TYPE_PTY_TERMINAL, reply))
        else:
            self.log(f"v1.7 packet 0x{pkt_type:02X} received")

    def serve_audio_client(self, conn: socket.socket, addr: Tuple[str, int]) -> None:
        self.log(f"Audio client connected: {addr[0]} (port {self.cfg.audio_port})")
        with self._lock:
            self.stats.connected_audio_clients += 1
        proc = None
        try:
            conn.setsockopt(socket.IPPROTO_TCP, socket.TCP_NODELAY, 1)
            if not shutil.which("parec"):
                self.log("parec not found; audio channel idling.")
                while not self._stop_event.is_set():
                    time.sleep(1.0)
                return
            proc = subprocess.Popen(
                ["parec", "--format=s16le", "--rate=48000", "--channels=2", "--latency-msec=20"],
                stdout=subprocess.PIPE, stderr=subprocess.DEVNULL,
            )
            assert proc.stdout is not None
            while not self._stop_event.is_set():
                pcm = proc.stdout.read(3840)  # 20ms @ 48kHz stereo s16le
                if not pcm:
                    break
                conn.sendall(struct.pack(">I", len(pcm)) + pcm)
        except OSError:
            self.log(f"Audio client disconnected: {addr[0]}")
        finally:
            if proc is not None:
                proc.terminate()
            conn.close()
            with self._lock:
                self.stats.connected_audio_clients = max(0, self.stats.connected_audio_clients - 1)

    def _handle_remote_fs(self, conn: socket.socket, payload: bytes) -> None:
        root = os.path.realpath(self.cfg.shared_root)
        try:
            req = json.loads(payload.decode("utf-8"))
            op = str(req.get("op", ""))
            safe_rel = sanitize_remote_path(str(req.get("path", "/")))
            if safe_rel is None:
                resp = {"op": "error", "path": "/", "payload": "Path rejected"}
                conn.sendall(pack_control_frame(TYPE_REMOTE_FS, json.dumps(resp).encode("utf-8")))
                return
            full = os.path.realpath(os.path.join(root, safe_rel.lstrip("/")))
            if full != root and not full.startswith(root + os.sep):
                resp = {"op": "error", "path": "/", "payload": "Outside allowed root"}
                conn.sendall(pack_control_frame(TYPE_REMOTE_FS, json.dumps(resp).encode("utf-8")))
                return
            if op == "list" and os.path.isdir(full):
                entries = []
                for name in sorted(os.listdir(full))[:120]:
                    if name.startswith("."):
                        continue
                    fp = os.path.join(full, name)
                    try:
                        st = os.stat(fp)
                        entries.append({
                            "name": name,
                            "path": ("/" if safe_rel == "/" else safe_rel + "/") + name,
                            "is_dir": os.path.isdir(fp),
                            "size": st.st_size,
                            "mtime": int(st.st_mtime * 1000),
                        })
                    except OSError:
                        continue
                resp = {"op": "list_result", "path": safe_rel, "payload": json.dumps(entries)}
                conn.sendall(pack_control_frame(TYPE_REMOTE_FS, json.dumps(resp).encode("utf-8")))
            elif op == "get" and os.path.isfile(full):
                if os.path.getsize(full) > 40_000:
                    data = open(full, "rb").read()
                    for frame in encode_file_chunks(os.path.basename(full), data):
                        conn.sendall(frame)
                else:
                    b64 = base64.b64encode(open(full, "rb").read()).decode("ascii")
                    inner = json.dumps({"name": os.path.basename(full), "data_b64": b64})
                    resp = {"op": "file_data", "path": safe_rel, "payload": inner}
                    conn.sendall(pack_control_frame(TYPE_REMOTE_FS, json.dumps(resp).encode("utf-8")))
            elif op == "open" and os.path.exists(full) and shutil.which("xdg-open"):
                subprocess.Popen(["xdg-open", full], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        except Exception as exc:
            resp = {"op": "error", "path": "/", "payload": str(exc)[:120]}
            conn.sendall(pack_control_frame(TYPE_REMOTE_FS, json.dumps(resp).encode("utf-8")))

    def _maybe_wrap_tls(self, conn: socket.socket) -> socket.socket:
        if self.tls_ctx is None:
            return conn
        try:
            conn.settimeout(1.5)
            peek = conn.recv(2, socket.MSG_PEEK)
            conn.settimeout(None)
            if len(peek) == 2 and peek[0] == 0x16 and peek[1] == 0x03:
                return self.tls_ctx.wrap_socket(conn, server_side=True)
        except OSError:
            conn.settimeout(None)
        return conn

    def _run_tcp(self, port: int, handler, label: str) -> None:
        server = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
        server.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
        server.bind(("0.0.0.0", port))
        server.listen(8)
        server.settimeout(1.0)
        self.log(f"{label} listening on 0.0.0.0:{port}")
        try:
            while not self._stop_event.is_set():
                try:
                    conn, addr = server.accept()
                except socket.timeout:
                    continue
                if label in ("Video", "Control"):
                    conn = self._maybe_wrap_tls(conn)
                threading.Thread(target=handler, args=(conn, addr), daemon=True).start()
        finally:
            server.close()

    def _run_web_panel(self) -> None:
        daemon = self
        panel_html = render_web_panel_html()

        class Handler(BaseHTTPRequestHandler):
            def do_GET(self):
                if self.path == "/api/status":
                    body = json.dumps(daemon.snapshot()).encode("utf-8")
                    self.send_response(200)
                    self.send_header("Content-Type", "application/json; charset=utf-8")
                    self.send_header("Cache-Control", "no-store")
                    self.send_header("Content-Length", str(len(body)))
                    self.end_headers()
                    self.wfile.write(body)
                else:
                    self.send_response(200)
                    self.send_header("Content-Type", "text/html; charset=utf-8")
                    self.send_header("X-Content-Type-Options", "nosniff")
                    self.send_header("Content-Length", str(len(panel_html)))
                    self.end_headers()
                    self.wfile.write(panel_html)

            def do_POST(self):
                if self.path != "/api/send_file":
                    self.send_response(404)
                    self.end_headers()
                    return
                length = int(self.headers.get("Content-Length", "0"))
                raw = self.rfile.read(min(length, 25 * 1024 * 1024))
                try:
                    req = json.loads(raw.decode("utf-8"))
                    fname = sanitize_filename(str(req.get("filename", "drop.bin")))
                    payload = base64.b64decode(str(req.get("data_b64", "")), validate=True)
                    ok, chunks, err = daemon.broadcast_file(fname, payload)
                    body = json.dumps({"ok": ok, "chunks": chunks, "error": err}).encode("utf-8")
                except Exception as exc:
                    body = json.dumps({"ok": False, "chunks": 0, "error": str(exc)}).encode("utf-8")
                self.send_response(200)
                self.send_header("Content-Type", "application/json; charset=utf-8")
                self.send_header("Content-Length", str(len(body)))
                self.end_headers()
                self.wfile.write(body)

            def log_message(self, format, *args):
                return

        http = ThreadingHTTPServer(("127.0.0.1", self.cfg.web_port), Handler)
        http.timeout = 1.0
        self.log(f"DarkDesk Host {APP_VERSION} Web Panel: http://127.0.0.1:{self.cfg.web_port}")
        try:
            while not self._stop_event.is_set():
                http.handle_request()
        finally:
            http.server_close()

    def _broadcast_companion_loop(self) -> None:
        while not self._stop_event.is_set():
            with self._lock:
                targets = list(self._control_clients)
            if targets:
                frames = [
                    pack_control_frame(TYPE_SYSTEM_STATS, json.dumps(self.collector.collect_stats()).encode("utf-8")),
                    pack_control_frame(TYPE_BATTERY, json.dumps(self.collector.collect_battery()).encode("utf-8")),
                    pack_control_frame(TYPE_MEDIA_STATE, json.dumps(self.collector.collect_media()).encode("utf-8")),
                ]
                for sock in targets:
                    try:
                        for f in frames:
                            sock.sendall(f)
                    except OSError:
                        continue
            time.sleep(1.0)

    def run(self) -> None:
        self.log(f"DarkDesk Host {APP_VERSION} (Protocol {PROTOCOL_VERSION}) PIN={self.cfg.pin} encoder={self.stats.active_encoder}")
        self.start_mdns()
        for target in (
            (self.cfg.video_port, self.serve_video_client, "Video"),
            (self.cfg.control_port, self.serve_control_client, "Control"),
            (self.cfg.audio_port, self.serve_audio_client, "Audio"),
        ):
            threading.Thread(target=self._run_tcp, args=target, daemon=True).start()
        threading.Thread(target=self._broadcast_companion_loop, daemon=True).start()
        threading.Thread(target=self._run_web_panel, daemon=True).start()
        try:
            while not self._stop_event.is_set():
                time.sleep(0.5)
        except KeyboardInterrupt:
            pass
        finally:
            self.stop()

    def stop(self) -> None:
        self._stop_event.set()
        if self.zeroconf and self.service_info:
            try:
                self.zeroconf.unregister_service(self.service_info)
                self.zeroconf.close()
            except Exception:
                pass
        self.injector.close()
        self.log(f"DarkDesk Host {APP_VERSION} stopped.")


def main() -> None:
    p = argparse.ArgumentParser(description=f"DarkDesk Host (Soft) {APP_VERSION}")
    p.add_argument("--width", type=int, default=1920)
    p.add_argument("--height", type=int, default=1080)
    p.add_argument("--fps", type=int, default=60)
    p.add_argument("--bitrate", type=int, default=16)
    p.add_argument("--encoder", choices=("auto", "vaapi", "nvenc", "x264"), default="auto")
    p.add_argument("--video-port", type=int, default=DEFAULT_VIDEO_PORT)
    p.add_argument("--control-port", type=int, default=DEFAULT_CONTROL_PORT)
    p.add_argument("--audio-port", type=int, default=DEFAULT_AUDIO_PORT)
    p.add_argument("--web-port", type=int, default=DEFAULT_WEB_PORT)
    args = p.parse_args()
    daemon = DarkDeskHostDaemon(HostConfig(
        width=args.width, height=args.height, fps=args.fps, bitrate_mbps=args.bitrate,
        encoder=args.encoder, video_port=args.video_port, control_port=args.control_port,
        audio_port=args.audio_port, web_port=args.web_port,
    ))
    signal.signal(signal.SIGTERM, lambda *_: daemon.stop())
    daemon.run()


if __name__ == "__main__":
    main()
