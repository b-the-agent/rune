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
import android.content.SharedPreferences;
import android.text.TextUtils;

/**
 * SharedPreferences-backed settings for the Rune agent seam.
 *
 * <p>All values live in a single preferences file named {@code rune_agent}. Static
 * accessors take a {@link Context} and are null-safe: a null context yields the
 * defaults, which keeps display-name lookups safe before the app is fully up.</p>
 */
public final class AgentConfig {

    public static final String PREFS_NAME = "rune_agent";

    /** Default relay so a fresh install points at the LAN box (see relay/server.js). */
    public static final String DEFAULT_RELAY_URL = "ws://192.168.0.38:8787/app";

    private static final String KEY_RELAY_URL = "relay_url";
    private static final String KEY_TOKEN = "token";
    private static final String KEY_AGENT_NAME = "agent_name";
    private static final String KEY_ENABLED = "enabled";
    private static final String KEY_CONNECTED = "connected";
    private static final String KEY_PRESENCE = "presence";
    private static final String KEY_LAST_ERROR = "last_error";
    private static final String KEY_LAST_ACK = "last_ack";

    private AgentConfig() {
        // Utility class.
    }

    private static SharedPreferences prefs(final Context context) {
        if (context == null) {
            return null;
        }
        return context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public static String getRelayUrl(final Context context) {
        final SharedPreferences prefs = prefs(context);
        if (prefs == null) {
            return DEFAULT_RELAY_URL;
        }
        final String url = prefs.getString(KEY_RELAY_URL, DEFAULT_RELAY_URL);
        return TextUtils.isEmpty(url) ? DEFAULT_RELAY_URL : url;
    }

    public static void setRelayUrl(final Context context, final String relayUrl) {
        final SharedPreferences prefs = prefs(context);
        if (prefs != null) {
            prefs.edit().putString(KEY_RELAY_URL,
                    TextUtils.isEmpty(relayUrl) ? DEFAULT_RELAY_URL : relayUrl.trim())
                    .apply();
        }
    }

    /** Optional shared secret; when set it is appended to the relay URL as {@code ?token=}. */
    public static String getToken(final Context context) {
        final SharedPreferences prefs = prefs(context);
        if (prefs == null) {
            return "";
        }
        final String token = prefs.getString(KEY_TOKEN, "");
        return token == null ? "" : token;
    }

    public static void setToken(final Context context, final String token) {
        final SharedPreferences prefs = prefs(context);
        if (prefs != null) {
            prefs.edit().putString(KEY_TOKEN, token == null ? "" : token.trim()).apply();
        }
    }

    public static String getAgentName(final Context context) {
        final SharedPreferences prefs = prefs(context);
        if (prefs == null) {
            return AgentAddressing.AGENT_NAME;
        }
        final String name = prefs.getString(KEY_AGENT_NAME, AgentAddressing.AGENT_NAME);
        return TextUtils.isEmpty(name) ? AgentAddressing.AGENT_NAME : name;
    }

    public static void setAgentName(final Context context, final String agentName) {
        final SharedPreferences prefs = prefs(context);
        if (prefs != null) {
            prefs.edit().putString(KEY_AGENT_NAME,
                    TextUtils.isEmpty(agentName) ? AgentAddressing.AGENT_NAME : agentName.trim())
                    .apply();
        }
    }

    public static boolean isEnabled(final Context context) {
        final SharedPreferences prefs = prefs(context);
        return prefs == null || prefs.getBoolean(KEY_ENABLED, true);
    }

    public static void setEnabled(final Context context, final boolean enabled) {
        final SharedPreferences prefs = prefs(context);
        if (prefs != null) {
            prefs.edit().putBoolean(KEY_ENABLED, enabled).apply();
        }
    }

    /** Last known socket state, maintained by {@link AgentSocket} for the UI. */
    public static boolean isConnected(final Context context) {
        final SharedPreferences prefs = prefs(context);
        return prefs != null && prefs.getBoolean(KEY_CONNECTED, false);
    }

    public static void setConnected(final Context context, final boolean connected) {
        final SharedPreferences prefs = prefs(context);
        if (prefs != null) {
            prefs.edit().putBoolean(KEY_CONNECTED, connected).apply();
        }
    }

    /** Latest relay presence state ("online" / "offline"), or "" when unknown. */
    public static String getPresence(final Context context) {
        final SharedPreferences prefs = prefs(context);
        if (prefs == null) {
            return "";
        }
        final String presence = prefs.getString(KEY_PRESENCE, "");
        return presence == null ? "" : presence;
    }

    public static void setPresence(final Context context, final String presence) {
        final SharedPreferences prefs = prefs(context);
        if (prefs != null) {
            prefs.edit().putString(KEY_PRESENCE, presence == null ? "" : presence).apply();
        }
    }

    public static String getLastError(final Context context) {
        final SharedPreferences prefs = prefs(context);
        if (prefs == null) {
            return "";
        }
        final String error = prefs.getString(KEY_LAST_ERROR, "");
        return error == null ? "" : error;
    }

    public static void setLastError(final Context context, final String lastError) {
        final SharedPreferences prefs = prefs(context);
        if (prefs != null) {
            prefs.edit().putString(KEY_LAST_ERROR, lastError == null ? "" : lastError).apply();
        }
    }

    /** Latest ack/delivery state received from the relay, for the settings status line. */
    public static String getLastAck(final Context context) {
        final SharedPreferences prefs = prefs(context);
        if (prefs == null) {
            return "";
        }
        final String ack = prefs.getString(KEY_LAST_ACK, "");
        return ack == null ? "" : ack;
    }

    public static void setLastAck(final Context context, final String lastAck) {
        final SharedPreferences prefs = prefs(context);
        if (prefs != null) {
            prefs.edit().putString(KEY_LAST_ACK, lastAck == null ? "" : lastAck).apply();
        }
    }
}
