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

import static org.junit.Assert.assertEquals;

import org.json.JSONObject;
import org.junit.Test;

/** Pure-logic tests for the outbound frame encoder in {@link AgentSocket}. */
public final class AgentSocketFrameTest {

    @Test
    public void buildOutboundFrameHasExactKeys() throws Exception {
        final JSONObject frame = AgentSocket.buildOutboundFrame(
                "hello b", "msg-1", 123456789L);

        assertEquals("outbound", frame.getString("type"));
        assertEquals("msg-1", frame.getString("id"));
        assertEquals("b", frame.getString("thread"));
        assertEquals("hello b", frame.getString("text"));
        assertEquals(123456789L, frame.getLong("ts"));
        assertEquals(5, frame.length());
    }

    @Test
    public void buildOutboundFrameToleratesNullTextAndId() throws Exception {
        final JSONObject frame = AgentSocket.buildOutboundFrame(null, null, 0L);

        assertEquals("outbound", frame.getString("type"));
        assertEquals("", frame.getString("id"));
        assertEquals("b", frame.getString("thread"));
        assertEquals("", frame.getString("text"));
        assertEquals(0L, frame.getLong("ts"));
        assertEquals(5, frame.length());
    }
}
