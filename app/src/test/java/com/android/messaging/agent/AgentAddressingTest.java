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
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Pure-logic tests for {@link AgentAddressing}. */
public final class AgentAddressingTest {

    @Test
    public void agentAddressConstant() {
        assertEquals("+9990000000", AgentAddressing.AGENT_ADDRESS);
        assertEquals("b", AgentAddressing.AGENT_NAME);
    }

    @Test
    public void matchesAcceptsAgentAddressForms() {
        assertTrue(AgentAddressing.matches("+9990000000"));
        assertTrue(AgentAddressing.matches("+999 000 0000"));
        assertTrue(AgentAddressing.matches("009990000000"));
        assertTrue(AgentAddressing.matches("+999-000-0000"));
        assertTrue(AgentAddressing.matches("(+999) 000 0000"));
        assertTrue(AgentAddressing.matches("  +9990000000  "));
    }

    @Test
    public void matchesRejectsOtherDestinations() {
        assertFalse(AgentAddressing.matches("+15551234567"));
        assertFalse(AgentAddressing.matches("+9990000001"));
        assertFalse(AgentAddressing.matches("9990000000"));
        assertFalse(AgentAddressing.matches("b"));
        assertFalse(AgentAddressing.matches(""));
        assertFalse(AgentAddressing.matches(null));
    }
}
