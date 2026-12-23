# DarkDesk Host (Soft) v1.4

Companion Python 3 daemon aligned with **DarkDesk Android v1.4** and **Protocol v1.4**.

## Ports
- **TCP `5900`:** Video Channel (`[4B length][H.264/H.265 NAL]`)
- **TCP `5901`:** Control Channel (`0x01`–`0x07` input/stylus/keys/clipboard/ping/ABR/file drops, `0x08`–`0x0F` Companion stats/battery/media/actions/heartbeat/power profiles, `0x10` version handshake)
- **TCP `5902`:** Audio Channel (`[4B length][PCM 48kHz s16le stereo]`)
- **HTTP `127.0.0.1:5903`:** One UI Dark + Cyan Web Control Panel, **QR Pairing JSON**, and **File Drop Zone**

## Quick Start

```bash
pip install -r requirements.txt
python3 darkdesk_host.py --width 1920 --height 1080 --fps 60 --bitrate 16 --encoder auto
```

Open **`http://127.0.0.1:5903`** to copy the pairing JSON, monitor ABR telemetry, or drag files directly to your Android **Files** tab (`Downloads/DarkDesk/`).

## USB Wired Mode

```bash
adb reverse tcp:5900 tcp:5900 && adb reverse tcp:5901 tcp:5901 && adb reverse tcp:5902 tcp:5902
```
