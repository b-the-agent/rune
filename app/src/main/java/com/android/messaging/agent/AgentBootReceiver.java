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

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import com.android.messaging.util.LogUtil;

/** Restarts the agent service after boot, when the seam is enabled. */
public final class AgentBootReceiver extends BroadcastReceiver {

    private static final String TAG = "RuneAgent";

    @Override
    public void onReceive(final Context context, final Intent intent) {
        if (intent == null || !Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) {
            return;
        }
        if (!AgentConfig.isEnabled(context)) {
            LogUtil.i(TAG, "AgentBootReceiver: agent seam disabled, not starting service");
            return;
        }
        LogUtil.i(TAG, "AgentBootReceiver: starting agent service after boot");
        AgentService.start(context);
    }
}
