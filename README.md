# Phone Bridge

Android notifications, SMS, and calls → AI agent via MCP.

## Architecture

```
┌─────────────┐     WiFi/LAN      ┌─────────────┐     stdio      ┌──────────┐
│  Android    │ ◄───────────────► │   Bridge    │ ◄────────────► │  Agent   │
│  Phone App  │   HTTP + WS       │ MCP Server  │                │  (You)   │
└─────────────┘                   └─────────────┘                └──────────┘
```

## Android App (`android/`)

A foreground-service app that:
- Captures **all notifications** via `NotificationListenerService`
- Receives **SMS** via `BroadcastReceiver`
- Serves a local HTTP API (port `8745`) + WebSocket for real-time events
- Exposes endpoints for notifications, SMS, device info, clipboard, location, and more

### Build

**Option 1: GitHub Actions (no local tools needed)**
Push to GitHub and the workflow builds the debug APK automatically. Download it from the Actions artifacts.

**Option 2: Local command line (no Android Studio needed)**
```bash
cd android
# One-time: install Android command-line tools and set ANDROID_HOME
# Then:
gradle assembleDebug
# Install: adb install app/build/outputs/apk/debug/app-debug.apk
```

**Option 3: Android Studio**
Open `android/` in Android Studio and hit Run.


### Permissions Needed

1. **Notification Access** — Settings → Apps → Special access → Notification access → Phone Bridge
2. **SMS** — granted at runtime via the app (Samsung devices may block this; intent fallback is used)
3. **Location** — granted at runtime via the app (optional)
4. **Phone State** — granted at runtime via the app

The app runs as a foreground service with a persistent notification.

## Python Bridge (`bridge/`)

Async client for the Android HTTP API. Used by the MCP server.

```python
from client import PhoneBridgeClient

client = PhoneBridgeClient("http://192.168.1.xxx:8745")
notifs = await client.get_notifications(limit=10)
await client.send_sms("+15551234567", "Hello from the bridge")
```

## MCP Server (`mcp/`)

Exposes phone capabilities as MCP tools:

| Tool | Description |
|------|-------------|
| `get_notifications` | Recent notifications from phone |
| `dismiss_notification` | Clear a notification from the shade |
| `reply_to_notification` | Inline reply to a message notification |
| `get_sms` | Recent SMS messages |
| `send_sms` | Send an SMS (direct or intent fallback) |
| `get_clipboard` | Read phone clipboard text |
| `set_clipboard` | Write text to phone clipboard |
| `get_location` | Last known GPS/coarse location |
| `get_device_info` | Battery, IP, bridge status |

### Run

```bash
cd mcp
pip install -r requirements.txt
PHONE_BRIDGE_URL=http://192.168.1.xxx:8745 python src/server.py
```

Or configure in your MCP client (e.g. Claude Desktop, pi):

```json
{
  "mcpServers": {
    "phone-bridge": {
      "command": "python",
      "args": ["/path/to/phone-bridge/mcp/src/server.py"],
      "env": {
        "PHONE_BRIDGE_URL": "http://192.168.1.xxx:8745"
      }
    }
  }
}
```

## Networking

The Android app binds to `0.0.0.0:8745`. Use **Tailscale** or your local LAN to reach it from your Pi stack or desktop. The app displays its local IP in the UI and foreground notification.

Recommended: put both phone and Pi on the same Tailscale network, then use the Tailscale IP for `PHONE_BRIDGE_URL`.

## Security

- This binds to all interfaces on your local network. Do not expose port 8745 to the internet.
- Use Tailscale or a VPN for remote access.
- The app uses cleartext HTTP (intentionally — local network only).

## TODO / Future

- [x] Call state tracking (via `PhoneStateListener`)
- [x] Notification actions (reply, dismiss)
- [x] Clipboard sync
- [ ] MMS support
- [ ] App launcher / intent firing
- [ ] Screenshot / screen capture (MediaProjection)
- [ ] Biometric lock for sensitive endpoints
- [ ] TLS / mTLS for the HTTP server
