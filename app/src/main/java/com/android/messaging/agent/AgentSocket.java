/*
 * Copyright (C) Rune contributors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * Rune code (not AOSP, not Google).
 */

package com.android.messaging.agent;

import android.content.Context;

import com.android.messaging.util.LogUtil;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.WebSocket;
import okhttp3.WebSocketListener;

/**
 * OkHttp WebSocket client for the Rune relay (app side of protocol 1).
 *
 * <p>Connects to {@link AgentConfig#getRelayUrl(Context)} (plus token when configured),
 * sends a {@code hello} frame on open and a JSON {@code ping} every 30 s, and reconnects
 * with exponential backoff (1 s doubling to a 30 s cap, reset on success) because the
 * relay will move and the phone will sleep.</p>
 *
 * <p>Inbound {@code inbound} frames are handed to {@link AgentBridge}; {@code presence},
 * {@code ack} and {@code delivery} frames only update the latest known state used by the
 * settings screen and the service notification. This class is called from OkHttp threads
 * and from the send path, so it is thread-safe.</p>
 */
public final class AgentSocket {

    /** Relay protocol version implemented here (see relay/server.js). */
    public static final int PROTOCOL_VERSION = 1;

    /** Thread identifier carried in outbound frames. Fixed by the relay protocol. */
    public static final String THREAD_ID = "b";

    private static final String TAG = "RuneAgent";

    private static final long INITIAL_BACKOFF_MS = 1000L;
    private static final long MAX_BACKOFF_MS = 30000L;
    private static final long PING_INTERVAL_SECONDS = 30L;

    /** Callbacks for connection state. Invoked on OkHttp/scheduler threads. */
    public interface Listener {
        void onConnectionStateChanged(boolean connected, String presence, String lastError);
    }

    private final Object mLock = new Object();
    private final Context mContext;
    private final CopyOnWriteArrayList<Listener> mListeners = new CopyOnWriteArrayList<>();

    private volatile boolean mConnected;
    private volatile boolean mConnecting;
    private volatile String mPresence = "";
    private volatile String mLastError = "";
    private volatile String mLastAck = "";

    // Guarded by mLock.
    private boolean mStarted;
    private boolean mClosed;
    private int mGeneration;
    private long mBackoffMs = INITIAL_BACKOFF_MS;
    private boolean mReconnectScheduled;
    private WebSocket mWebSocket;
    private OkHttpClient mClient;
    private ScheduledExecutorService mScheduler;
    private ScheduledFuture<?> mPingFuture;
    private ScheduledFuture<?> mReconnectFuture;

    public AgentSocket(final Context context) {
        mContext = context.getApplicationContext();
        mPresence = AgentConfig.getPresence(mContext);
        mLastError = AgentConfig.getLastError(mContext);
        mLastAck = AgentConfig.getLastAck(mContext);
        // A persisted "connected" from a previous process is stale; start offline.
        mConnected = false;
    }

    // ---- Listener management -------------------------------------------------

    public void addListener(final Listener listener) {
        if (listener != null) {
            mListeners.addIfAbsent(listener);
        }
    }

    public void removeListener(final Listener listener) {
        mListeners.remove(listener);
    }

    private void notifyListeners() {
        final boolean connected = mConnected;
        final String presence = mPresence;
        final String lastError = mLastError;
        for (final Listener listener : mListeners) {
            listener.onConnectionStateChanged(connected, presence, lastError);
        }
    }

    // ---- Queries -------------------------------------------------------------

    public boolean isConnected() {
        return mConnected;
    }

    public String getPresence() {
        return mPresence;
    }

    public String getLastError() {
        return mLastError;
    }

    public String getLastAck() {
        return mLastAck;
    }

    // ---- Lifecycle -----------------------------------------------------------

    /** Starts connecting (idempotent while already started). */
    public void start() {
        final int generation;
        synchronized (mLock) {
            mClosed = false;
            if (mStarted) {
                return;
            }
            mStarted = true;
            mBackoffMs = INITIAL_BACKOFF_MS;
            generation = mGeneration;
            ensureSchedulerLocked();
        }
        executeConnect(generation);
    }

    /** Drops the current socket and reconnects immediately with a fresh backoff. */
    public void restart() {
        final int generation;
        final WebSocket oldWebSocket;
        synchronized (mLock) {
            mClosed = false;
            mStarted = true;
            mBackoffMs = INITIAL_BACKOFF_MS;
            mGeneration++;
            generation = mGeneration;
            mConnected = false;
            mConnecting = false;
            oldWebSocket = mWebSocket;
            mWebSocket = null;
            cancelPingLocked();
            cancelReconnectLocked();
            ensureSchedulerLocked();
        }
        if (oldWebSocket != null) {
            oldWebSocket.cancel();
        }
        executeConnect(generation);
    }

    /** Permanently closes the socket: no reconnects, no leaked threads. */
    public void close() {
        final WebSocket webSocket;
        final OkHttpClient client;
        final ScheduledExecutorService scheduler;
        synchronized (mLock) {
            mClosed = true;
            mStarted = false;
            mGeneration++;
            mConnected = false;
            mConnecting = false;
            webSocket = mWebSocket;
            mWebSocket = null;
            client = mClient;
            mClient = null;
            scheduler = mScheduler;
            mScheduler = null;
            cancelPingLocked();
            cancelReconnectLocked();
        }
        if (webSocket != null) {
            webSocket.cancel();
        }
        if (scheduler != null) {
            scheduler.shutdownNow();
        }
        if (client != null) {
            client.dispatcher().executorService().shutdown();
            client.connectionPool().evictAll();
        }
        AgentConfig.setConnected(mContext, false);
        notifyListeners();
    }

    // ---- Outbound ------------------------------------------------------------

    /**
     * Builds the exact outbound frame for the relay:
     * {@code {"type":"outbound","id":...,"thread":"b","text":...,"ts":<epoch ms>}}.
     */
    public static JSONObject buildOutboundFrame(final String text, final String messageId,
            final long timestampMs) throws JSONException {
        final JSONObject frame = new JSONObject();
        frame.put("type", "outbound");
        frame.put("id", messageId == null ? "" : messageId);
        frame.put("thread", THREAD_ID);
        frame.put("text", text == null ? "" : text);
        frame.put("ts", timestampMs);
        return frame;
    }

    /**
     * Hands one outbound frame to OkHttp.
     *
     * @return true when the socket handed the frame to OkHttp, false when there is no
     *         connection (so the caller can mark the message failed instead of silently
     *         dropping it)
     */
    public boolean sendOutbound(final String text, final String messageId) {
        final WebSocket webSocket;
        synchronized (mLock) {
            webSocket = mConnected ? mWebSocket : null;
        }
        if (webSocket == null) {
            LogUtil.w(TAG, "AgentSocket.sendOutbound: no connection, not sending");
            return false;
        }
        try {
            final JSONObject frame = buildOutboundFrame(text, messageId,
                    System.currentTimeMillis());
            final boolean handed = webSocket.send(frame.toString());
            if (!handed) {
                LogUtil.w(TAG, "AgentSocket.sendOutbound: frame not accepted by socket");
            }
            return handed;
        } catch (final JSONException e) {
            LogUtil.e(TAG, "AgentSocket.sendOutbound: failed to build frame", e);
            return false;
        }
    }

    // ---- Connection machinery ------------------------------------------------

    private void executeConnect(final int generation) {
        final ScheduledExecutorService scheduler;
        synchronized (mLock) {
            scheduler = ensureSchedulerLocked();
        }
        try {
            scheduler.execute(new Runnable() {
                @Override
                public void run() {
                    connectInternal(generation);
                }
            });
        } catch (final RuntimeException e) {
            // Scheduler was shut down by a racing close(); nothing to reconnect.
            LogUtil.w(TAG, "AgentSocket: connect task rejected (socket closing)", e);
        }
    }

    private ScheduledExecutorService ensureSchedulerLocked() {
        if (mScheduler == null || mScheduler.isShutdown()) {
            final ThreadFactory factory = new ThreadFactory() {
                @Override
                public Thread newThread(final Runnable runnable) {
                    final Thread thread = new Thread(runnable, "rune-agent-socket");
                    thread.setDaemon(true);
                    return thread;
                }
            };
            mScheduler = Executors.newScheduledThreadPool(1, factory);
        }
        return mScheduler;
    }

    private void connectInternal(final int generation) {
        final OkHttpClient client;
        synchronized (mLock) {
            if (mClosed || !mStarted || generation != mGeneration || mConnecting
                    || (mConnected && mWebSocket != null)) {
                return;
            }
            mConnecting = true;
            if (mClient == null) {
                mClient = new OkHttpClient.Builder().build();
            }
            client = mClient;
        }

        final WebSocket webSocket;
        try {
            final Request request = new Request.Builder()
                    .url(buildUrlWithToken())
                    .build();
            webSocket = client.newWebSocket(request, new AgentWebSocketListener(generation));
        } catch (final RuntimeException e) {
            // Bad URL and similar: record it, then back off like any other failure.
            synchronized (mLock) {
                mConnecting = false;
            }
            recordError(describe(e));
            scheduleReconnect(generation);
            return;
        }

        synchronized (mLock) {
            if (mClosed || !mStarted || generation != mGeneration) {
                mConnecting = false;
                webSocket.cancel();
                return;
            }
            mWebSocket = webSocket;
        }
    }

    private String buildUrlWithToken() {
        final String base = AgentConfig.getRelayUrl(mContext);
        final String token = AgentConfig.getToken(mContext);
        if (token.length() == 0) {
            return base;
        }
        String encoded = token;
        try {
            encoded = URLEncoder.encode(token, "UTF-8");
        } catch (final UnsupportedEncodingException ignored) {
            // UTF-8 is always available; fall back to the raw token.
        }
        return base + (base.contains("?") ? "&token=" : "?token=") + encoded;
    }

    private void scheduleReconnect(final int generation) {
        final ScheduledExecutorService scheduler;
        final long delayMs;
        synchronized (mLock) {
            if (mClosed || !mStarted || generation != mGeneration || mReconnectScheduled) {
                return;
            }
            delayMs = mBackoffMs;
            mBackoffMs = Math.min(MAX_BACKOFF_MS, mBackoffMs * 2);
            mReconnectScheduled = true;
            scheduler = ensureSchedulerLocked();
            try {
                mReconnectFuture = scheduler.schedule(new Runnable() {
                    @Override
                    public void run() {
                        synchronized (mLock) {
                            mReconnectScheduled = false;
                        }
                        connectInternal(generation);
                    }
                }, delayMs, TimeUnit.MILLISECONDS);
            } catch (final RuntimeException e) {
                mReconnectScheduled = false;
                LogUtil.w(TAG, "AgentSocket: reconnect scheduling rejected (closing)", e);
                return;
            }
        }
        LogUtil.i(TAG, "AgentSocket: reconnect in " + delayMs + " ms");
    }

    private void cancelPingLocked() {
        if (mPingFuture != null) {
            mPingFuture.cancel(false);
            mPingFuture = null;
        }
    }

    private void cancelReconnectLocked() {
        mReconnectScheduled = false;
        if (mReconnectFuture != null) {
            mReconnectFuture.cancel(false);
            mReconnectFuture = null;
        }
    }

    private void startPingLocked(final int generation) {
        cancelPingLocked();
        final ScheduledExecutorService scheduler = ensureSchedulerLocked();
        mPingFuture = scheduler.scheduleWithFixedDelay(new Runnable() {
            @Override
            public void run() {
                ping(generation);
            }
        }, PING_INTERVAL_SECONDS, PING_INTERVAL_SECONDS, TimeUnit.SECONDS);
    }

    private void ping(final int generation) {
        final WebSocket webSocket;
        synchronized (mLock) {
            if (mClosed || generation != mGeneration || !mConnected) {
                return;
            }
            webSocket = mWebSocket;
        }
        if (webSocket != null) {
            final JSONObject frame = new JSONObject();
            try {
                frame.put("type", "ping");
                frame.put("ts", System.currentTimeMillis());
                webSocket.send(frame.toString());
            } catch (final JSONException e) {
                LogUtil.e(TAG, "AgentSocket: failed to build ping", e);
            }
        }
    }

    private void sendHello(final WebSocket webSocket) {
        final JSONObject frame = new JSONObject();
        try {
            frame.put("type", "hello");
            frame.put("protocol", PROTOCOL_VERSION);
            webSocket.send(frame.toString());
        } catch (final JSONException e) {
            LogUtil.e(TAG, "AgentSocket: failed to build hello", e);
        }
    }

    private void recordError(final String error) {
        mLastError = error == null ? "" : error;
        AgentConfig.setLastError(mContext, mLastError);
    }

    private void recordPresence(final String presence) {
        mPresence = presence == null ? "" : presence;
        AgentConfig.setPresence(mContext, mPresence);
    }

    private void recordAck(final String type, final String state) {
        final String summary = state.length() == 0 ? type : type + ":" + state;
        mLastAck = summary;
        AgentConfig.setLastAck(mContext, summary);
    }

    private static String describe(final Throwable throwable) {
        if (throwable == null) {
            return "";
        }
        final String message = throwable.getMessage();
        final String description = throwable.getClass().getSimpleName()
                + (message == null || message.length() == 0 ? "" : ": " + message);
        return description.length() > 200 ? description.substring(0, 200) : description;
    }

    private boolean isCurrent(final int generation) {
        synchronized (mLock) {
            return !mClosed && generation == mGeneration;
        }
    }

    private class AgentWebSocketListener extends WebSocketListener {
        private final int mGeneration;

        AgentWebSocketListener(final int generation) {
            mGeneration = generation;
        }

        @Override
        public void onOpen(final WebSocket webSocket, final Response response) {
            synchronized (mLock) {
                if (mClosed || AgentSocket.this.mGeneration != mGeneration) {
                    webSocket.cancel();
                    return;
                }
                mWebSocket = webSocket;
                mConnected = true;
                mConnecting = false;
                mBackoffMs = INITIAL_BACKOFF_MS;
                startPingLocked(mGeneration);
            }
            AgentConfig.setConnected(mContext, true);
            recordError("");
            LogUtil.i(TAG, "AgentSocket: connected to relay");
            sendHello(webSocket);
            notifyListeners();
        }

        @Override
        public void onMessage(final WebSocket webSocket, final String text) {
            if (!isCurrent(mGeneration)) {
                return;
            }
            handleFrame(text);
        }

        @Override
        public void onClosing(final WebSocket webSocket, final int code,
                final String reason) {
            webSocket.close(1000, null);
        }

        @Override
        public void onClosed(final WebSocket webSocket, final int code,
                final String reason) {
            handleDisconnect(webSocket, "closed " + code
                    + (reason == null || reason.length() == 0 ? "" : ": " + reason));
        }

        @Override
        public void onFailure(final WebSocket webSocket, final Throwable t,
                final Response response) {
            handleDisconnect(webSocket, describe(t));
        }

        private void handleDisconnect(final WebSocket ws, final String error) {
            synchronized (mLock) {
                if (mClosed || AgentSocket.this.mGeneration != mGeneration || !mStarted) {
                    return;
                }
                if (mWebSocket == ws) {
                    mWebSocket = null;
                }
                mConnected = false;
                mConnecting = false;
                cancelPingLocked();
            }
            AgentConfig.setConnected(mContext, false);
            recordPresence("offline");
            if (error != null && error.length() > 0) {
                recordError(error);
            }
            LogUtil.w(TAG, "AgentSocket: disconnected (" + error + ")");
            notifyListeners();
            scheduleReconnect(mGeneration);
        }
    }

    private void handleFrame(final String text) {
        final JSONObject frame;
        try {
            frame = new JSONObject(text);
        } catch (final JSONException e) {
            LogUtil.w(TAG, "AgentSocket: ignoring non-JSON frame");
            return;
        }
        final String type = frame.optString("type", "");
        if ("inbound".equals(type)) {
            final String inboundText = frame.optString("text", "");
            if (inboundText.length() == 0) {
                LogUtil.w(TAG, "AgentSocket: ignoring inbound frame without text");
                return;
            }
            final long timestampMs = frame.optLong("ts", 0L);
            AgentBridge.onAgentMessage(inboundText,
                    timestampMs > 0 ? timestampMs : System.currentTimeMillis());
        } else if ("presence".equals(type)) {
            String state = "";
            final JSONObject agent = frame.optJSONObject("agent");
            if (agent != null) {
                state = agent.optString("state", "");
            }
            if (state.length() == 0) {
                state = frame.optString("state", "");
            }
            if (state.length() > 0) {
                recordPresence(state);
                notifyListeners();
            }
        } else if ("ready".equals(type)) {
            // The relay announces how many brains are attached when the app connects.
            final int brains = frame.optInt("brains", 0);
            recordPresence(brains > 0 ? "online" : "offline");
            notifyListeners();
        } else if ("ack".equals(type) || "delivery".equals(type)) {
            recordAck(type, frame.optString("state", ""));
            notifyListeners();
        }
        // pong / typing / hello / echo and unknown types: nothing to keep.
    }
}
