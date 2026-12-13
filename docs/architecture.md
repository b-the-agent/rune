# How the agent seam works

Rune is AOSP's Messaging app plus one deliberate hole: a single conversation whose messages never touch the radio. Everything else in the app still works the way AOSP wrote it.

## The address

The agent is a fixed number, `+9990000000` (`AgentAddressing.AGENT_ADDRESS`). Country code 999 does not exist, so if any code path ever hands that address to the carrier by mistake, nothing real can receive it. `AgentAddressing.matches()` normalises spaces, dashes, parentheses and a leading `00` before comparing; it is called on the send path, so it allocates as little as possible.

## The three touch points

Only three places in the app know the seam exists.

**1. Outgoing, `SendMessageAction.doBackgroundWork()`.** Right where AOSP calls `MmsUtils.sendSmsMessage(...)`, Rune checks `AgentAddressing.matches(recipient)` first. If it matches, the text goes to `AgentBridge.sendOutbound()` instead and the message is marked sent if the socket took the frame, retryable if it did not. The MMS branch refuses the agent address outright: an MMS to a fake number would be a real carrier request, so it fails visibly instead. Everything after the hook (including the normal sent/failed marking) is untouched, so ticks and status text work as usual.

**2. Incoming, `AgentSocket` → `AgentBridge.onAgentMessage()`.** An `inbound` frame becomes a `ContentValues` built the same way AOSP's `SmsReceiver` builds one for a real SMS, and goes through `ReceiveSmsMessageAction`. That means it lands in the telephony inbox and the app database, creates or finds the conversation, and runs the ordinary notification path. A plain provider insert is the fallback if the action cannot be queued. Then `SyncManager.immediateSync()` so it appears immediately.

**3. Naming, `ParticipantData.getDisplayName()`.** The agent address returns the configured name (`b` by default) instead of the formatted number, so the thread is titled `b` rather than a phone number.

There is no fourth place. If you want to change which address is the agent, change `AgentAddressing.AGENT_ADDRESS` and nothing else.

## The socket

`AgentSocket` is a plain OkHttp WebSocket client for the relay in `relay/` (protocol 1, documented in `relay/README.md`):

- connects to the URL and token from the `rune_agent` SharedPreferences (`AgentConfig`)
- `hello` on open, JSON `ping` every 30 s
- reconnect with 1 s doubling to a 30 s backoff, reset on success, one connection attempt at a time
- `inbound` → `AgentBridge`; `ready`, `presence`, `ack`, `delivery` only update the status line
- `sendOutbound()` returns false when there is no connection, so a message to `b` while the relay is down shows as failed instead of vanishing

`AgentService` is a foreground service (`dataSync`) that owns the socket so it survives the app going to the background. It starts at app startup (`BugleApplication.initializeSync`) and after boot (`AgentBootReceiver`), and stops reconnecting in `onDestroy`.

## Knobs

Settings → General → **Agent (b)**: relay URL, token, agent name, status line, **Save & connect**, **Send test message**. Defaults live in `AgentConfig`, and the default relay URL is `ws://192.168.0.38:8787/app`, a LAN address, so a fresh install points at a box on the same network rather than at the internet.

## What this is not

- **Not RCS.** There is no RCS anywhere in AOSP's Messaging app, so there is none here. The agent thread is a WebSocket that happens to be laid out like a conversation.
- **Not a radio bypass for anyone else.** Real contacts still go out through SMS/MMS exactly as AOSP does it.
- **Not a sync layer.** The relay stores nothing but the last 50 frames, for late-joining brains. If the phone is offline, the message waits in the app and fails visibly.

## Known limits

- **Attachments to `b` are not supported.** Text only. An MMS to the agent address fails on purpose.
- **Android 15+ gives a `dataSync` foreground service about 6 hours per 24.** After that the system stops it and the socket drops until the app is opened again. The conversation is intact; only live replies pause.
- **`POST_NOTIFICATIONS` is declared but not requested at runtime** (Android 13+). Without it the persistent "Rune agent" notification is suppressed; the service and socket still run.
- **`usesCleartextTraffic="true"`** is set app-wide, because the default relay is a plain `ws://` on a LAN and targetSdk 35 denies cleartext by default. Use `wss://` behind a tunnel if the relay is exposed.
- **One app connection at a time** is the intended shape; a second `/app` socket also receives frames.
- **Nothing runtime-level has been tested on a device.** The build, the unit tests and the manifest are verified; socket connect/reconnect on a phone, boot start under background-start restrictions, and notification behaviour are not.
