#!/usr/bin/env node
/*
 * Rune relay. Apache-2.0. This is Rune code (not AOSP, not Google).
 *
 * Two socket types:
 *   /app    the Rune app on the phone connects here (one client, reconnect with backoff)
 *   /brain  whatever you want to answer as the agent connects here (any number)
 *
 * The relay is deliberately dumb: it forwards frames between the app and every brain,
 * and remembers the last 50 app->brain frames so a brain that connects late still sees
 * what was just said. All policy ("what should b actually reply") lives in the brain.
 *
 * Run:  npm install && node server.js            (defaults to port 8787)
 *       PORT=9000 TOKEN=secret node server.js
 */

const { WebSocketServer } = require('ws');

const PORT = Number(process.env.PORT || 8787);
const TOKEN = process.env.TOKEN || '';        // optional shared secret, ?token=... on both sockets
const MAX_REPLAY = 50;

const apps = new Set();
const brains = new Set();
const backlog = [];                            // recent app -> relay frames

function log(...args) {
  console.log(new Date().toISOString(), ...args);
}

function sendAll(set, obj) {
  const text = JSON.stringify(obj);
  for (const ws of set) {
    if (ws.readyState === ws.OPEN) ws.send(text);
  }
}

function authed(req) {
  if (!TOKEN) return true;
  const url = new URL(req.url, 'http://localhost');
  return url.searchParams.get('token') === TOKEN;
}

function wssFor(path, onConnection) {
  const wss = new WebSocketServer({ noServer: true });
  wss.on('connection', onConnection);
  return { path, wss };
}

const routes = [
  wssFor('/app', (ws) => {
    apps.add(ws);
    log('app connected;', apps.size, 'app(s)', brains.size, 'brain(s)');
    ws.send(JSON.stringify({ type: 'ready', protocol: 1, agent: { id: 'b', name: 'b' }, brains: brains.size }));
    // Replay anything the brain might have missed from before it connected.
    if (brains.size === 0) {
      // Nobody is listening: tell the app so it can show "b is offline" instead of hanging.
      ws.send(JSON.stringify({ type: 'presence', agent: { id: 'b', state: 'offline' } }));
    }
    ws.on('message', (data) => {
      let frame;
      try {
        frame = JSON.parse(data.toString());
      } catch {
        log('bad json from app');
        return;
      }
      if (frame.type === 'ping') {
        ws.send(JSON.stringify({ type: 'pong', ts: Date.now() }));
        return;
      }
      if (frame.type !== 'outbound') {
        log('app ->', frame.type);
        return;
      }
      backlog.push(frame);
      if (backlog.length > MAX_REPLAY) backlog.shift();
      log('outbound', frame.thread, JSON.stringify(frame.text).slice(0, 80));
      // Ack immediately: the app shows one tick when the relay took it, two when a brain acks.
      ws.send(JSON.stringify({ type: 'ack', id: frame.id, state: 'relayed' }));
      if (brains.size === 0) {
        ws.send(JSON.stringify({ type: 'delivery', id: frame.id, state: 'no_brain' }));
      }
      sendAll(brains, { ...frame, type: 'message', from: 'app' });
    });
    ws.on('close', () => {
      apps.delete(ws);
      log('app disconnected;', apps.size, 'app(s)');
    });
  }),

  wssFor('/brain', (ws) => {
    brains.add(ws);
    log('brain connected;', brains.size, 'brain(s)');
    ws.send(JSON.stringify({ type: 'hello', protocol: 1, replay: backlog }));
    sendAll(apps, { type: 'presence', agent: { id: 'b', state: 'online' } });

    ws.on('message', (data) => {
      let frame;
      try {
        frame = JSON.parse(data.toString());
      } catch {
        log('bad json from brain');
        return;
      }
      if (frame.type === 'inbound') {
        log('inbound ->', JSON.stringify(frame.text).slice(0, 80));
        sendAll(apps, frame);
        sendAll(brains, { ...frame, type: 'echo', from: 'brain' });
        return;
      }
      if (frame.type === 'typing') {
        sendAll(apps, frame);
        return;
      }
      if (frame.type === 'ack') {
        // Brain saying "I have actually answered this one".
        sendAll(apps, frame);
        return;
      }
      log('brain ->', frame.type);
    });
    ws.on('close', () => {
      brains.delete(ws);
      log('brain disconnected;', brains.size, 'brain(s)');
      if (brains.size === 0) sendAll(apps, { type: 'presence', agent: { id: 'b', state: 'offline' } });
    });
  }),
];

const server = require('http').createServer((req, res) => {
  // Tiny health endpoint so you can curl it before pointing the phone at it.
  res.writeHead(200, { 'content-type': 'application/json' });
  res.end(JSON.stringify({ ok: true, apps: apps.size, brains: brains.size, port: PORT }));
});

server.on('upgrade', (req, socket, head) => {
  if (!authed(req)) {
    socket.write('HTTP/1.1 401 Unauthorized\r\n\r\n');
    socket.destroy();
    return;
  }
  const path = new URL(req.url, 'http://localhost').pathname;
  const route = routes.find((r) => r.path === path);
  if (!route) {
    socket.write('HTTP/1.1 404 Not Found\r\n\r\n');
    socket.destroy();
    return;
  }
  route.wss.handleUpgrade(req, socket, head, (ws) => route.wss.emit('connection', ws, req));
});

server.listen(PORT, () => log('rune relay listening on', PORT, TOKEN ? '(token required)' : '(no token)'));
