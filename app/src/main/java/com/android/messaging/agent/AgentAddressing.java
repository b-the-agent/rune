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

/**
 * Addressing for the single Rune agent thread.
 *
 * <p>The agent is addressed as {@link #AGENT_ADDRESS}, a fixed non-dialable number:
 * country code 999 does not exist, so a stray send can never route to a real person.
 * Messages to this address are carried by the relay WebSocket and never touch the
 * telephony radio.</p>
 */
public final class AgentAddressing {

    /** Fixed, non-dialable address of the agent thread. */
    public static final String AGENT_ADDRESS = "+9990000000";

    /** Default display name of the agent contact (overridable in settings). */
    public static final String AGENT_NAME = "b";

    private AgentAddressing() {
        // Utility class.
    }

    /**
     * Returns true when {@code destination} addresses the agent. Spaces, dashes and
     * parentheses are ignored and a leading {@code 00} is normalised to {@code +}.
     * This is called on the send path, so it is deliberately cheap, allocation-light
     * and null-safe.
     */
    public static boolean matches(final String destination) {
        if (destination == null) {
            return false;
        }
        final int length = destination.length();
        if (length == 0) {
            return false;
        }
        final StringBuilder stripped = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            final char c = destination.charAt(i);
            if (c != ' ' && c != '-' && c != '(' && c != ')' && c != '\t') {
                stripped.append(c);
            }
        }
        String normalized = stripped.toString();
        if (normalized.startsWith("00")) {
            normalized = "+" + normalized.substring(2);
        }
        return AGENT_ADDRESS.equals(normalized);
    }
}
