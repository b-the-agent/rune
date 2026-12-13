# Installing Rune

The short version: back up your texts, install the APK, make Rune the default SMS app, then hand it the relay URL. Nothing here needs root.

Rune is not on any store. It installs as a normal sideloaded app and coexists with Google Messages.

## Before you install

1. **Back up your messages.** Google Messages has its own backup (Settings, Backup), and `SMS Backup & Restore` writes a plain XML you can keep anywhere. Do this even though Rune does not delete anything: if you uninstall Rune while it is the default SMS app, you want a copy you trust.
2. **Android 9 or newer.** `minSdkVersion` is 28, because Rune's GIF decoder uses `ImageDecoder`.
3. **~20 MB** of free space.

## Install

```sh
adb install -r app-debug.apk
```

or copy the APK to the phone and tap it (allow install from unknown sources for that file).

- `applicationId` is `dev.raygen.rune`, so this is a *different app* from Google Messages. It does not replace or overwrite it, and there is no signature conflict to resolve. Both can be installed at once.
- **Only one app can be the default SMS app** at a time. Rune cannot send or receive until it is. The app asks on first run; if you decline, it will keep asking, and sending will fail rather than silently doing nothing.

## Permissions it asks for

`RECEIVE_SMS`, `READ_SMS`, `SEND_SMS`, `RECEIVE_MMS`, `READ_CONTACTS` (for sender names), plus storage/photos for choosing MMS attachments, and `INTERNET` for the agent relay. The agent service also asks for foreground-service and notification permission so it can stay connected.

Nothing leaves the phone except frames to the relay URL you configured. There is no analytics and no other network traffic.

## What you get

- Your existing SMS and MMS history. Rune syncs from the same system SMS database the stock app reads, so conversations are already there on first launch. Rune keeps its own copy on top of it for search and its extra features (archiving, scheduled sends), and that copy starts empty.
- The UI is AOSP's Messenger, not the current Google Messages. Expect a 2015-era look: conversation list, bubbles, attachment picker. It is not being modernised.
- MMS works through the carrier's MMS APN settings, which Rune asks for on first run and stores locally.

## The agent thread

Once the seam is merged and you have a relay running (`relay/README.md`):

1. Open Rune's settings, then **Agent**.
2. Put in the relay URL, e.g. `ws://192.168.0.38:8787/app`, and the token if the relay wants one.
3. **Save & connect**. The status line should say connected.
4. **Send test message**. It should arrive at the brain and come back as a reply.

A contact named `b` (address `+9990000000`) then appears in the conversation list. Anything you send to that thread goes over the socket and never touches the radio; anything the brain answers shows up as an incoming message. Country code 999 does not exist, so a mis-sent message cannot reach a human.

## What breaks, and what does not

| thing | state |
| --- | --- |
| SMS send/receive | works, via the radio |
| MMS send/receive | works, needs correct APN |
| RCS | does not exist in Rune, at all, to any number |
| Agent thread | WebSocket, not SMS; needs your relay up |
| Sending a photo to the agent thread | not supported; the message fails visibly rather than going out over MMS |
| Group MMS | as AOSP had it, which is basic |
| Notifications | standard, plus a quiet one for the agent connection |

If you turn RCS off in Google Messages, nothing changes for the people you text: they just get SMS from Rune. If a contact has moved to RCS-only and their carrier dropped SMS fallback, Rune cannot reach them. That is a carrier decision, not a bug to fix here.

## Uninstall

Switching the default SMS app back to Google Messages first is the clean way out. Uninstalling Rune does not delete the system SMS database, so your messages survive, but Rune's own copy (and its extra features' state) goes with it.
