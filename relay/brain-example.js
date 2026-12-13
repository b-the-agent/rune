#!/usr/bin/env node
/*
 * Sample brain for the Rune relay. Apache-2.0, Rune code.
 *
 * This is the whole contract an agent has to satisfy: connect to the relay as a brain,
 * receive {type:"message"} frames, and reply with {type:"inbound"} frames.
 * Swap the `reply` function for a call to whatever model you want. That is the point:
 * the phone has no idea what a brain is, it just sees inbound messages in a thread.
 *
 * Run:  node brain-example.js ws://localhost:8787/brain        (add ?token=... if set)
 */

const WebSocket = require('ws');

const url = process.argv[2] || 'ws://localhost:8787/brain';
const ws = new WebSocket(url);

let queue = Promise.resolve();

async function reply(text) {
  // Replace this with your model call. Keeping it dumb here on purpose.
  await new Promise((r) => setTimeout(r, 400));
  return `you said: ${text}`;
}

ws.on('open', () => console.log('brain connected to', url));

ws.on('message', (data) => {
  const frame = JSON.parse(data.toString());
  if (frame.type === 'hello') {
    console.log('relay said hi, protocol', frame.protocol, 'replay backlog:', frame.replay.length);
    // A late-joining brain gets the recent messages it missed, so answer them too.
    for (const old of frame.replay) handle(old);
    return;
  }
  if (frame.type === 'message' && frame.from === 'app') handle(frame);
});

function handle(frame) {
  // Serialise replies so a fast brain can't interleave answers to two messages.
  queue = queue.then(async () => {
    console.log('<<', frame.text);
    const answer = await reply(frame.text);
    ws.send(JSON.stringify({
      type: 'inbound',
      thread: frame.thread || 'b',
      reply_to: frame.id,
      text: answer,
      ts: Date.now(),
    }));
    ws.send(JSON.stringify({ type: 'ack', id: frame.id, state: 'answered' }));
    console.log('>>', answer);
  });
}

ws.on('close', () => {
  console.log('relay closed us; reconnecting in 2s');
  setTimeout(() => process.exit(0), 2000); // let a supervisor restart it
});
