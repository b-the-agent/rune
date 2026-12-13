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

import android.content.ContentValues;
import android.content.Context;
import android.net.Uri;
import android.provider.Telephony.Sms;
import android.text.TextUtils;

import com.android.messaging.Factory;
import com.android.messaging.datamodel.SyncManager;
import com.android.messaging.datamodel.action.ReceiveSmsMessageAction;
import com.android.messaging.datamodel.data.ParticipantData;
import com.android.messaging.receiver.SendStatusReceiver;
import com.android.messaging.sms.MmsUtils;
import com.android.messaging.util.LogUtil;
import com.android.messaging.util.OsUtil;

/**
 * Singleton bridge between the Rune agent seam and the rest of the app.
 *
 * <p>Outgoing: the send path asks this class to hand text to the relay socket.
 * Incoming: the socket asks this class to store the agent's reply exactly like a
 * received SMS. Nothing here touches the telephony radio.</p>
 */
public final class AgentBridge {

    private static final String TAG = "RuneAgent";

    private static volatile AgentSocket sSocket;
    private static volatile Context sApplicationContext;

    private AgentBridge() {
        // Static-only singleton.
    }

    // ---- Lifecycle -----------------------------------------------------------

    /** Creates (once) and starts the relay socket. */
    public static void init(final Context context) {
        final AgentSocket socket = ensureSocket(context);
        if (socket != null) {
            socket.start();
        }
    }

    /** (Re)connects the socket, e.g. after the user saved new settings. */
    public static void connect(final Context context) {
        final AgentSocket socket = ensureSocket(context);
        if (socket != null) {
            socket.restart();
        }
        AgentService.start(context);
    }

    /** Closes the socket and stops reconnecting. Called when the service stops. */
    public static void shutdown() {
        final AgentSocket socket = sSocket;
        if (socket != null) {
            socket.close();
        }
    }

    /** Returns the socket, creating it if needed (but not starting it). */
    public static AgentSocket getSocket(final Context context) {
        return ensureSocket(context);
    }

    private static AgentSocket ensureSocket(final Context context) {
        AgentSocket socket = sSocket;
        if (socket == null) {
            synchronized (AgentBridge.class) {
                socket = sSocket;
                if (socket == null) {
                    final Context appContext = applicationContext(context);
                    if (appContext == null) {
                        return null;
                    }
                    socket = new AgentSocket(appContext);
                    sSocket = socket;
                }
            }
        }
        return socket;
    }

    private static Context applicationContext(final Context context) {
        if (context != null) {
            final Context appContext = context.getApplicationContext();
            sApplicationContext = appContext;
            return appContext;
        }
        if (sApplicationContext != null) {
            return sApplicationContext;
        }
        final Factory factory = Factory.get();
        if (factory != null) {
            sApplicationContext = factory.getApplicationContext();
            return sApplicationContext;
        }
        return null;
    }

    // ---- Outgoing ------------------------------------------------------------

    /**
     * Sends {@code text} to the agent over the relay socket.
     *
     * @return true when the socket handed the frame to OkHttp, false when there is no
     *         connection (or the destination is not the agent address), so the caller
     *         can mark the message failed instead of silently dropping it
     */
    public static boolean sendOutbound(final String destination, final String text,
            final String messageId) {
        if (!AgentAddressing.matches(destination)) {
            return false;
        }
        final Context context = applicationContext(null);
        if (context != null && !AgentConfig.isEnabled(context)) {
            LogUtil.w(TAG, "AgentBridge.sendOutbound: agent seam is disabled");
            return false;
        }
        AgentSocket socket = sSocket;
        if (socket == null) {
            // The service normally owns the socket; start one lazily if we were
            // asked to send before it got there. The connect is async, so this
            // first send still correctly reports false while offline.
            socket = ensureSocket(context);
            if (socket != null) {
                socket.start();
            }
        }
        if (socket == null) {
            LogUtil.w(TAG, "AgentBridge.sendOutbound: no socket available");
            return false;
        }
        return socket.sendOutbound(text, messageId);
    }

    // ---- Incoming ------------------------------------------------------------

    /**
     * Stores the agent's reply so it behaves like any other received message.
     *
     * <p>This mirrors what {@code SmsReceiver.deliverSmsMessages} does for a real
     * incoming SMS: build the same {@link ContentValues} (address
     * {@link AgentAddressing#AGENT_ADDRESS}, body, date, read/seen 0, inbox) and hand
     * them to {@link ReceiveSmsMessageAction}, which inserts into the telephony inbox
     * and the app database, creates/finds the conversation and runs the normal
     * notification path. A direct provider insert is the fallback if that action
     * cannot be queued. Either way {@link SyncManager#immediateSync()} is kicked so
     * the conversation appears in the UI immediately.</p>
     */
    public static void onAgentMessage(final String text, final long timestampMs) {
        if (text == null || text.length() == 0) {
            LogUtil.w(TAG, "AgentBridge.onAgentMessage: ignoring empty text");
            return;
        }
        final Context context = applicationContext(null);
        if (context == null) {
            LogUtil.e(TAG, "AgentBridge.onAgentMessage: no context available");
            return;
        }
        final long timestamp = timestampMs > 0 ? timestampMs : System.currentTimeMillis();

        final ContentValues values = new ContentValues();
        values.put(Sms.ADDRESS, AgentAddressing.AGENT_ADDRESS);
        values.put(Sms.BODY, text);
        try {
            if (MmsUtils.hasSmsDateSentColumn()) {
                values.put(Sms.DATE_SENT, Long.valueOf(timestamp));
            }
        } catch (final RuntimeException e) {
            LogUtil.w(TAG, "AgentBridge.onAgentMessage: date_sent check failed", e);
        }
        values.put(Sms.PROTOCOL, Integer.valueOf(0));
        values.put(Sms.REPLY_PATH_PRESENT, Integer.valueOf(0));
        values.put(Sms.ERROR_CODE, Integer.valueOf(SendStatusReceiver.NO_ERROR_CODE));
        values.put(Sms.DATE, Long.valueOf(timestamp));
        values.put(Sms.Inbox.READ, Integer.valueOf(0));
        values.put(Sms.Inbox.SEEN, Integer.valueOf(0));
        values.put(Sms.TYPE, Integer.valueOf(Sms.MESSAGE_TYPE_INBOX));
        values.put(Sms.STATUS, Integer.valueOf(-1));
        if (OsUtil.isAtLeastL_MR1()) {
            values.put(Sms.SUBSCRIPTION_ID,
                    Integer.valueOf(ParticipantData.DEFAULT_SELF_SUB_ID));
        }

        boolean queued = false;
        try {
            new ReceiveSmsMessageAction(values).start();
            queued = true;
        } catch (final RuntimeException e) {
            LogUtil.e(TAG, "AgentBridge.onAgentMessage: could not queue receive action", e);
        }
        if (!queued) {
            // Fallback: insert straight into the telephony SMS provider inbox; the
            // sync below imports it into the app database like any other provider row.
            try {
                final Uri uri = context.getContentResolver()
                        .insert(Sms.Inbox.CONTENT_URI, values);
                LogUtil.i(TAG, "AgentBridge.onAgentMessage: inserted into provider, uri=" + uri);
            } catch (final RuntimeException e) {
                LogUtil.e(TAG, "AgentBridge.onAgentMessage: provider insert failed", e);
            }
        }

        try {
            SyncManager.immediateSync();
        } catch (final RuntimeException e) {
            LogUtil.e(TAG, "AgentBridge.onAgentMessage: immediateSync failed", e);
        }
    }

    // ---- Status (for the service notification and the settings screen) ------------------

    public static boolean isConnected() {
        final AgentSocket socket = sSocket;
        return socket != null && socket.isConnected();
    }

    public static String getPresence() {
        final AgentSocket socket = sSocket;
        return socket == null ? "" : socket.getPresence();
    }

    public static String getLastError(final Context context) {
        final AgentSocket socket = sSocket;
        if (socket != null && socket.getLastError().length() > 0) {
            return socket.getLastError();
        }
        return AgentConfig.getLastError(context);
    }

    public static void addListener(final AgentSocket.Listener listener) {
        final AgentSocket socket = ensureSocket(applicationContext(null));
        if (socket != null) {
            socket.addListener(listener);
        }
    }

    public static void removeListener(final AgentSocket.Listener listener) {
        final AgentSocket socket = sSocket;
        if (socket != null) {
            socket.removeListener(listener);
        }
    }

    /** One-line status such as "connected - b online" or "offline - <last error>". */
    public static String getStatusLine(final Context context) {
        if (context != null && !AgentConfig.isEnabled(context)) {
            return "disabled";
        }
        final String name = AgentConfig.getAgentName(context);
        if (isConnected()) {
            final String presence = getPresence();
            if ("online".equals(presence)) {
                return "connected - " + name + " online";
            } else if ("offline".equals(presence)) {
                return "connected - " + name + " offline";
            }
            return "connected";
        }
        final String error = getLastError(context);
        return TextUtils.isEmpty(error) ? "offline" : "offline - " + error;
    }
}
