# Rune relay

A dumb WebSocket switchboard between the Rune app on the phone and whatever answers as the agent. The relay has no opinions about what the agent says; all of that lives in the brain.

```
  phone (Rune app)  --ws-->  relay  <--ws--  brain (your code)
                        /app            /brain
```

## Run it

```sh
cd relay
npm install
node server.js                    # port 8787, no token
PORT=9000 TOKEN=hunter2 node server.js
node brain-example.js             # a sample brain, replies "you said: <text>"
```

`GET /health` on the same port returns `{"ok":true,"apps":1,"brains":1,"port":8787}`, which is the quickest way to check the phone found it.

With `TOKEN` set, both sockets must pass `?token=...` on the upgrade request or the relay answers `401 Unauthorized`. There is no TLS here; on a LAN that is fine, over the internet put it behind a tunnel or a TLS reverse proxy and use `wss://`.

## Routes

| path | who connects | notes |
| --- | --- | --- |
| `/app` | the Rune app, one client | reconnect with backoff is the client's job |
| `/brain` | your agent, any number of clients | every brain sees every app frame |
| anything else | nobody | `404` |

The relay keeps the last 50 app→brain frames in memory and replays them to a brain that connects late. Nothing else is stored, and nothing survives a restart.

## Protocol 1

Every frame is one JSON object with a `type`. Text only; no binary frames.

### app → relay

```json
{"type":"hello","protocol":1}
{"type":"ping","ts":1797128992882}
{"type":"outbound","id":"msg-abc123","thread":"b","text":"hello from the phone","ts":1797128992882}
```

- `hello` is logged and otherwise ignored. It exists so a future protocol version has somewhere to negotiate.
- `ping` gets a `pong` and nothing else. The app sends one every 30 s as a keepalive.
- `outbound` is the only frame that carries a message. `id` is the app's message id, `thread` is always `"b"` today, `ts` is the phone's epoch milliseconds.

### relay → app

```json
{"type":"ready","protocol":1,"agent":{"id":"b","name":"b"},"brains":1}
{"type":"pong","ts":1797128992882}
{"type":"ack","id":"msg-abc123","state":"relayed"}
{"type":"delivery","id":"msg-abc123","state":"no_brain"}
{"type":"presence","agent":{"id":"b","state":"online"}}
{"type":"typing"}
{"type":"inbound","thread":"b","reply_to":"msg-abc123","text":"you said: hello from the phone","ts":1797128994000}
```

- `ready` arrives once, right after the socket opens, and says whether any brain is attached.
- `ack` means the relay took the frame. `delivery` with `state: "no_brain"` means nobody was there to read it. Neither is a promise that the agent read it; only the brain's own `ack` is.
- `presence` is `online` when the first brain connects and `offline` when the last one leaves. That is the app's "b is online" dot.
- `inbound` is a message from the agent. The app stores it as a received message in the `b` thread, exactly like an SMS.

### brain → relay

```json
{"type":"inbound","thread":"b","reply_to":"msg-abc123","text":"...","ts":1797128994000}
{"type":"ack","id":"msg-abc123","state":"read"}
{"type":"typing"}
```

- `inbound` goes to every app and is echoed to the other brains as `{"type":"echo","from":"brain",...}` so a multi-brain setup stays coherent.
- `ack` is how a brain says "I have this one"; the app uses it for the second tick.
- `typing` is forwarded to the app as-is. The app ignores it today.

### brain ← relay

On connect a brain gets the protocol version and the backlog:

```json
{"type":"hello","protocol":1,"replay":[{"type":"message","from":"app","id":"msg-abc123","thread":"b","text":"...","ts":1797128992882}]}
```

And every app frame arrives as `message`, with `from: "app"` added. So a brain sees `type: "message"` for new traffic and the same thing inside `replay` for anything it missed. Reply with `inbound`, keyed on the same `id`.

## Design notes

- The relay is deliberately stateless: no queue, no retries, no dedupe. If the phone dies mid-send the frame is lost, and losing a text message is the right failure mode for a chat app with a phone as the source of truth.
- One app connection at a time is the intended shape; a second `/app` socket also gets frames, which is handy for debugging and bad for production.
- Nothing here is specific to Rune's agent being "b". The name only appears in `agent.name` on `ready`.

## Not the same thing

This is not SMS, not MMS and not RCS. The relay carries text to and from the agent thread only. If the relay is down, messages to `b` fail visibly in the app; they are never handed to the carrier.
