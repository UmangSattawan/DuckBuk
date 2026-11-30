<div align="center">

<img src="app/src/main/res/drawable/img_duckbuk_icon_1795787211063.jpg" alt="DuckBuk Logo" width="140" style="border-radius: 32px;" />

# DuckBuk

**Ultra-Low-Latency Gaming Voice Rooms, 1-on-1 Private Calls & Screen Sharing for Android**

[![Platform](https://img.shields.io/badge/Platform-Android%207.0%2B%20(API%2024%2B)-3DDC84?logo=android&logoColor=white)](#)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.0%2B-7F52FF?logo=kotlin&logoColor=white)](#)
[![UI](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?logo=jetpackcompose&logoColor=white)](#)
[![WebRTC](https://img.shields.io/badge/WebRTC-P2P%20Mesh%20%2B%20Opus-FF6F00)](#)
[![Push](https://img.shields.io/badge/FCM-High%20Priority%20Push-FFCA28?logo=firebase&logoColor=black)](#)

</div>

---

## Overview

**DuckBuk** is a lightweight, high-performance Android voice & video communication app built for gamers and friends. Designed with **Jetpack Compose**, **WebRTC**, **Coroutines/Flow**, and **Firebase Cloud Messaging (FCM)**, DuckBuk delivers crystal-clear voice rooms, instant 1-on-1 private calls, live 480p screen sharing, and camera streaming while running at your device's native high refresh rate (90Hz / 120Hz).

---

## Screenshots

<div align="center">
<table>
  <tr>
    <td align="center"><b>Lobby & Saved Rooms</b></td>
    <td align="center"><b>1-on-1 Private Call</b></td>
    <td align="center"><b>Profile & Settings</b></td>
  </tr>
  <tr>
    <td><img src="screenshots/lobby_rooms.jpg" alt="DuckBuk Lobby Screen" width="260" /></td>
    <td><img src="screenshots/private_call.jpg" alt="DuckBuk Private Call Screen" width="260" /></td>
    <td><img src="screenshots/settings_profile.jpg" alt="DuckBuk Settings Screen" width="260" /></td>
  </tr>
</table>
</div>

---

## Key Features & How It Works

### 1. Voice Rooms & Live Ownership Tracking
- **Create or Join by ID:** Instant room creation or quick join via Room ID from a unified segmented action card in the Lobby.
- **Host vs. Joined Room States:**
  - Rooms you create give you full host controls (including deleting/closing the room for everyone).
  - Rooms created by friends appear in your **Saved Rooms** list with a **`Joined Room`** badge (no accidental delete button while active).
  - When a host deletes their room, connected peers are notified in real time over WebSocket; the room transitions live to a **`Closed`** badge in friends' lobbies and unlocks a trash button so each member can permanently dismiss it (`POST /rooms/remove-saved`).

### 2. 1-on-1 Private Calls with Smart Expiry
- **Direct Friend Calling:** Tap the call button on any friend to spin up an invite-only private room and ring their device immediately.
- **Mutual Session Termination:** In a private 1-on-1 call, if **either** participant hangs up, the entire call session is terminated and cleaned up for both sides immediately.
- **Expired Call Protection:** If an invite arrives while your phone was away and the caller has already left, DuckBuk verifies live room occupancy before joining (`GET /rooms/check/{room_id}`) and marks stale invites as **Expired** with a one-tap **Call Back** option instead of dropping you into an empty room.

### 3. WebRTC Audio, Screen Share & Camera Engine
- **Opus Audio Tuning:** Hardware Acoustic Echo Cancellation (AEC), Noise Suppression (NS), voice-optimized 24 kbps Opus bitrate capping, and proximity-aware wake lock management so your screen never turns off unexpectedly mid-action.
- **Live Screen Sharing & Camera:** Stream your game or screen at smooth 480p / 24 FPS via Android `MediaProjection`, or toggle front/rear camera video with floating Picture-in-Picture (PiP) previews.

### 4. True Online/Offline Presence & Instant Push Notifications (Telegram-Style)
- **True Presence Status:** DuckBuk connects to the Presence WebSocket (`/ws/presence/{device_id}`) **only** while the app is open (or during an active voice call). When you close or swipe away the app, the socket disconnects immediately so friends see your real **Offline** status—no fake 24/7 online status and no battery-draining background service icon.
- **Instant FCM Wake-Up:** Incoming friend requests, room invites, and private calls are delivered via **Firebase Cloud Messaging (FCM)** high-priority data pushes (`DuckBukFirebaseMessagingService`), waking the device immediately even when the app is completely closed.

### 5. Optional Dynamic Island / Live Call Status
- During an active call, a quiet notification runs in the system shade by default.
- Users on modern Android devices can enable **Dynamic Island / Live Status** in **Settings** (`Off` by default) to request promoted live status-bar call chips.

---

## Project Architecture

```text
app/src/main/java/com/duckbuk/app/
├── data/
│   ├── AppConfig.kt             # Central config bound to BuildConfig (.env / .env.example)
│   ├── DuckBukRepository.kt     # REST API repository, error sanitization & local cache merge
│   ├── ImageUtils.kt            # Avatar compression & downscaling
│   ├── Models.kt                # Moshi KSP codegen data models (zero reflection)
│   └── SessionPreferences.kt    # Jetpack DataStore persistence & deterministic device_id
├── network/
│   ├── DuckBukApi.kt            # Retrofit + OkHttp client with auth headers & HTML-guard
│   ├── PresenceWebSocketClient.kt # Real-time presence, invites & live room-close events
│   └── RoomWebSocketClient.kt   # WebRTC signaling (offer, answer, ICE, media_state)
├── service/
│   ├── DuckBukFirebaseMessagingService.kt # FCM token sync & instant wake-up notifications
│   ├── DuckBukNotificationHelper.kt       # High-priority notification channels & builders
│   ├── NotificationSyncJobService.kt      # Lightweight JobScheduler fallback sync
│   ├── ScreenShareService.kt              # MediaProjection foreground service during screen share
│   └── VoiceCallService.kt                # Active voice call foreground service & Dynamic Island chip
├── ui/
│   ├── components/              # Reusable Material 3 cards, avatars, buttons
│   ├── screens/                 # Onboarding, Lobby, VoiceRoom, Settings screens
│   ├── theme/                   # Color palette & custom typography
│   └── viewmodel/               # AppViewModel (single source of truth UI state)
└── webrtc/
    ├── SdpUtils.kt              # Opus bitrate & codec SDP optimizer
    └── VoiceCallManager.kt      # PeerConnectionFactory, audio routing, screen & camera tracks
```

---

## Connecting Your Own Server (`.env` Setup)

No server URLs, API tokens, or Firebase keys are hardcoded in the source code. Everything is injected from a single `.env` file into `BuildConfig` via the **Secrets Gradle Plugin** and consumed by `AppConfig.kt`.

### Step 1: Create `.env` from `.env.example`

Copy the template file in the root directory:

```bash
cp .env.example .env
```

Edit `.env` with your own server URLs and secret token:

```dotenv
# Base HTTPS URL of your DuckBuk backend server (no trailing slash)
DUCKBUK_BASE_URL=https://your-duckbuk-server.example.com

# Base WSS (WebSocket Secure) URL of your DuckBuk backend server (no trailing slash)
DUCKBUK_WS_BASE_URL=wss://your-duckbuk-server.example.com

# Shared secret token validated by your server
DUCKBUK_API_TOKEN=your_secret_api_token_here
```

> **How it propagates:** When you build the project, the Secrets Gradle Plugin generates `BuildConfig.DUCKBUK_BASE_URL`, `BuildConfig.DUCKBUK_WS_BASE_URL`, and `BuildConfig.DUCKBUK_API_TOKEN`. `AppConfig.kt` reads these properties directly, so changing `.env` updates every REST request, WebSocket URL, and avatar URL across the entire app automatically.
>
> `.env` and `app/google-services.json` are listed in `.gitignore`, ensuring your private credentials are never pushed to GitHub.

### Step 2: (Optional) Configure Firebase Cloud Messaging (FCM)

To enable instant push notifications when the app is completely closed:
1. Create a Firebase project at [console.firebase.google.com](https://console.firebase.google.com/).
2. Add an Android app with package name `com.duckbuk.app`.
3. Download `google-services.json` and place it at `app/google-services.json` (see `app/google-services.json.example` for structure).
4. On your Python backend, initialize `firebase-admin` with your Firebase Service Account JSON to send data messages to saved user `fcm_token`s.

*(Note: Even without `app/google-services.json`, the project compiles cleanly thanks to `MissingGoogleServicesStrategy.WARN` and falls back to `NotificationSyncJobService` + live WebSockets.)*

---

## Building Your Own DuckBuk Backend Server

You can host the DuckBuk backend using **Python (FastAPI + Uvicorn)** or any framework of your choice. Below is the complete API contract expected by the Android app.

### Global Authentication Headers & Query Parameters

Every HTTP request sent by the app includes:
- Header `v`: App version string (e.g., `1.0.0`)
- Header `token`: Your `DUCKBUK_API_TOKEN` from `.env`

Every WebSocket connection appends query parameters:
- `?v=1.0.0&token=<DUCKBUK_API_TOKEN>`

---

### 1. Bootstrap Endpoint

| Method | Path | Query Params | Description |
| :--- | :--- | :--- | :--- |
| `GET` | `/bootstrap` | `v=1.0.0` | Verifies app version compatibility and returns the dynamic API prefix used for all subsequent routes. |

**Response (`200 OK`):**
```json
{
  "valid": true,
  "message": "OK",
  "api_prefix": "/api/v1_duckbuk"
}
```
*(All endpoints below are prefixed with the `api_prefix` returned by `/bootstrap`, e.g. `/api/v1_duckbuk/...`)*

---

### 2. Authentication & Profile Endpoints

#### `GET {prefix}/auth/check-username?username=<username>`
Checks if a lowercase username (`3-24` chars, `a-z`, `0-9`, `.`, `_`) is available.
```json
{
  "available": true,
  "reason": null
}
```

#### `POST {prefix}/auth/register` (`multipart/form-data`)
- **Parts:** `device_id` (text), `username` (text), `display_name` (text, optional), `photo` (file `image/jpeg`, optional)
- **Response (`200 OK`):**
```json
{
  "success": true,
  "user": {
    "device_id": "dev_AbCdEf1234",
    "username": "player.one",
    "display_name": "Player One",
    "avatar_url": "/uploads/dev_AbCdEf1234.jpg"
  }
}
```

#### `POST {prefix}/auth/auto-login` (`application/x-www-form-urlencoded`)
- **Fields:** `device_id` (required), `fcm_token` (optional)
- **Response (`200 OK`):**
```json
{
  "registered": true,
  "user": {
    "device_id": "dev_AbCdEf1234",
    "username": "player.one",
    "display_name": "Player One",
    "avatar_url": "/uploads/dev_AbCdEf1234.jpg"
  },
  "saved_rooms": [
    {
      "room_id": "8f3a19c2",
      "room_name": "Nether Raid",
      "owner_id": "dev_AbCdEf1234",
      "is_private": false,
      "is_closed": false
    }
  ]
}
```

#### `POST {prefix}/auth/fcm-token` (`application/x-www-form-urlencoded`)
- **Fields:** `device_id`, `fcm_token`
- Saves or updates the device's Firebase Cloud Messaging token for push notifications.
- **Response (`200 OK`):** `{"success": true}`

#### `POST {prefix}/profile/update` (`multipart/form-data`)
- **Parts:** `device_id` (text), `username` (text, optional), `display_name` (text, optional), `photo` (file `image/jpeg`, optional)
- **Response (`200 OK`):** Same schema as `/auth/register`.

#### `POST {prefix}/profile/remove-photo` (`application/x-www-form-urlencoded`)
- **Fields:** `device_id`
- **Response (`200 OK`):** `{"success": true, "user": { ... }}`

#### `DELETE {prefix}/auth/delete-account?device_id=<device_id>`
Permanently deletes the user account, their created rooms, and friendships.
- **Response (`200 OK`):** `{"success": true, "message": "Account and all rooms deleted permanently"}`

---

### 3. User Search & Friends Endpoints

#### `GET {prefix}/users/search?q=<query>`
Searches users by username/display name.
```json
{
  "users": [
    {
      "device_id": "dev_XyZ9876543",
      "username": "friend.exe",
      "display_name": "Friend",
      "avatar_url": "",
      "is_online": true
    }
  ]
}
```

#### `GET {prefix}/friends/list?device_id=<device_id>`
Returns the user's friends list, incoming friend requests, and outgoing request target IDs.
```json
{
  "friends": [
    {
      "device_id": "dev_XyZ9876543",
      "username": "friend.exe",
      "display_name": "Friend",
      "avatar_url": "",
      "is_online": true
    }
  ],
  "incoming_requests": [
    {
      "request_id": "req_12345",
      "from_id": "dev_XyZ9876543",
      "from_username": "friend.exe",
      "from_display_name": "Friend",
      "from_avatar_url": ""
    }
  ],
  "outgoing_requests": ["dev_OtherUser"]
}
```

#### `POST {prefix}/friends/request` (`application/x-www-form-urlencoded`)
- **Fields:** `from_id`, `to_id`
- Sends a friend request, pushes a real-time event over `/ws/presence/{to_id}` if online, and triggers an FCM push notification to `to_id`.
- **Response (`200 OK`):** `{"success": true}`

#### `POST {prefix}/friends/respond` (`application/x-www-form-urlencoded`)
- **Fields:** `device_id`, `request_id`, `action` (`"accept"` or `"decline"`)
- **Response (`200 OK`):** `{"success": true}`

#### `DELETE {prefix}/friends/{friend_id}?device_id=<device_id>`
Removes a friend from both users' friend lists.
- **Response (`200 OK`):** `{"success": true}`

---

### 4. Rooms & Invites Endpoints

#### `POST {prefix}/rooms/create` (`application/x-www-form-urlencoded`)
- **Fields:** `device_id`, `room_name`, `is_private` (`true` for 1-on-1 calls, `false` for voice rooms)
- **Response (`200 OK`):**
```json
{
  "room_id": "8f3a19c2",
  "room_name": "Nether Raid",
  "owner_id": "dev_AbCdEf1234",
  "is_private": false
}
```

#### `GET {prefix}/rooms/check/{room_id}`
Checks whether a room exists and how many active participants are currently inside.
```json
{
  "exists": true,
  "valid": true,
  "room_id": "8f3a19c2",
  "room_name": "Nether Raid",
  "owner_id": "dev_AbCdEf1234",
  "is_private": false,
  "is_active": true,
  "active_count": 2
}
```

#### `DELETE {prefix}/rooms/{room_id}?device_id=<device_id>`
- For **public rooms**: closes the room when called by the room owner, marks it `is_closed: true` in joined members' `saved_rooms`, and broadcasts `{"type": "room_closed", "room_id": "<room_id>"}` to connected peers.
- For **private 1-on-1 calls**: allows **either** participant to terminate and delete the session immediately.
- **Response (`200 OK`):** `{"success": true}`

#### `POST {prefix}/rooms/remove-saved` (`application/x-www-form-urlencoded`)
- **Fields:** `device_id`, `room_id`
- Permanently removes a closed/dismissed room from a user's `saved_rooms` list on the server so it never reappears after reinstalling the app.
- **Response (`200 OK`):** `{"success": true}`

#### `POST {prefix}/invites/send` (`application/x-www-form-urlencoded`)
- **Fields:** `from_id`, `to_id`, `room_id`, `invite_type` (`"room"` or `"private_call"`)
- Sends an invite, emits `new_invite` on `/ws/presence/{to_id}`, and sends a high-priority FCM data push to `to_id`.
- **Response (`200 OK`):** `{"success": true}`

#### `GET {prefix}/invites/list?device_id=<device_id>`
Returns pending room and private call invites for the user.
```json
{
  "invites": [
    {
      "invite_id": "inv_98765",
      "from_id": "dev_AbCdEf1234",
      "from_username": "player.one",
      "from_display_name": "Player One",
      "from_avatar_url": "",
      "room_id": "8f3a19c2",
      "room_name": "Nether Raid",
      "invite_type": "room",
      "is_expired": false
    }
  ]
}
```

#### `POST {prefix}/invites/respond` (`application/x-www-form-urlencoded`)
- **Fields:** `device_id`, `invite_id`, `action` (`"accept"` or `"decline"`)
- **Response (`200 OK`):**
```json
{
  "success": true,
  "room_id": "8f3a19c2",
  "room_name": "Nether Raid",
  "is_private": false
}
```

---

### 5. Real-Time WebSocket Protocols

#### A. Presence WebSocket: `WSS {prefix}/ws/presence/{device_id}?v=1.0.0&token=<TOKEN>`
- **Heartbeat:** Client sends `"ping"` every 10s; server replies `"pong"`.
- **Server-to-Client JSON Events:**
  - `{"type": "new_invite", "invite_id": "...", "from_id": "...", "from_username": "...", "from_display_name": "...", "from_avatar_url": "...", "room_id": "...", "room_name": "...", "invite_type": "room|private_call"}`
  - `{"type": "friend_request", "request_id": "...", "from_id": "...", "from_username": "...", "from_display_name": "...", "from_avatar_url": "..."}`
  - `{"type": "friend_accepted"}` / `{"type": "friends_updated"}`
  - `{"type": "presence_update", "device_id": "...", "is_online": true}`
  - `{"type": "profile_updated", "device_id": "...", "username": "...", "display_name": "...", "avatar_url": "..."}`
  - `{"type": "room_closed", "room_id": "..."}`
  - `{"type": "invite_cancelled", "invite_id": "...", "room_id": "..."}`

#### B. Room Signaling WebSocket: `WSS {prefix}/ws/room/{room_id}/{device_id}?v=1.0.0&token=<TOKEN>`
- **On Connect (Server -> Client):**
  ```json
  {
    "type": "room_state",
    "owner_id": "dev_AbCdEf1234",
    "active_screen_sharers": [],
    "peers": [
      {
        "device_id": "dev_AbCdEf1234",
        "username": "player.one",
        "display_name": "Player One",
        "avatar_url": "",
        "muted": false,
        "screen": false
      }
    ]
  }
  ```
- **Peer Lifecycle Events (Server -> Client):**
  - `{"type": "peer_joined", "device_id": "...", "username": "...", "display_name": "...", "avatar_url": "...", "muted": false, "screen": false}`
  - `{"type": "peer_left", "device_id": "..."}`
  - `{"type": "room_closed"}` (when host deletes public room)
  - `{"type": "private_call_ended"}` (when either peer ends a 1-on-1 call)
- **WebRTC Signaling & Media State (Bidirectional Relay):**
  - `{"type": "offer", "target": "<peer_id>", "sdp": "<sdp>"}` (Server relays with `"sender": "<from_id>"`)
  - `{"type": "answer", "target": "<peer_id>", "sdp": "<sdp>"}`
  - `{"type": "ice", "target": "<peer_id>", "candidate": {"candidate": "...", "sdpMid": "0", "sdpMLineIndex": 0}}`
  - `{"type": "media_state", "muted": false, "screen": true}`
  - `{"type": "end_private_call", "room_id": "..."}`

---

### 6. FCM Push Notification Payload Format (Python `firebase-admin`)

When sending a push notification from your Python backend so closed devices wake up immediately, use an **FCM data payload** with `priority="high"`:

```python
from firebase_admin import messaging

def send_duckbuk_push(fcm_token: str, data_payload: dict):
    message = messaging.Message(
        token=fcm_token,
        data={k: str(v) for k, v in data_payload.items() if v is not None},
        android=messaging.AndroidConfig(priority="high"),
    )
    messaging.send(message)
```

Supported `data` payloads handled by `DuckBukFirebaseMessagingService`:
- **Friend Request:**
  `{"type": "friend_request", "request_id": "...", "from_id": "...", "from_username": "...", "from_display_name": "..."}`
- **Room / Private Call Invite:**
  `{"type": "invite", "invite_id": "...", "from_id": "...", "from_username": "...", "from_display_name": "...", "room_id": "...", "room_name": "...", "invite_type": "room|private_call"}`

---

## License

Open-sourced for educational and personal server deployments. Built with care by **Umang Sattawan**.
