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

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;

import com.android.messaging.R;
import com.android.messaging.util.LogUtil;

/**
 * Foreground service (dataSync) that owns the relay socket and keeps it alive while
 * the app is backgrounded. Started from app startup and after boot; see
 * {@link #start(Context)} and {@link AgentBootReceiver}.
 */
public final class AgentService extends Service {

    private static final String TAG = "RuneAgent";

    public static final String CHANNEL_ID = "rune_agent";
    public static final String CHANNEL_NAME = "Rune agent";
    private static final int NOTIFICATION_ID = 1001;

    private final AgentSocket.Listener mListener = new AgentSocket.Listener() {
        @Override
        public void onConnectionStateChanged(final boolean connected, final String presence,
                final String lastError) {
            updateNotification();
        }
    };

    private boolean mForegroundStarted;

    /** Starts the service unless the agent seam is disabled in settings. */
    public static void start(final Context context) {
        if (context == null || !AgentConfig.isEnabled(context)) {
            return;
        }
        final Intent intent = new Intent(context, AgentService.class);
        try {
            ContextCompat.startForegroundService(context, intent);
        } catch (final RuntimeException e) {
            // e.g. background-start restrictions on newer Android versions; the app
            // startup path retries next time the app runs.
            LogUtil.e(TAG, "AgentService.start: could not start foreground service", e);
        }
    }

    public static void stop(final Context context) {
        if (context != null) {
            context.stopService(new Intent(context, AgentService.class));
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        createNotificationChannel();
        AgentBridge.init(this);
        AgentBridge.addListener(mListener);
    }

    @Override
    public int onStartCommand(final Intent intent, final int flags, final int startId) {
        if (!AgentConfig.isEnabled(this)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        AgentBridge.init(this);
        startForegroundWithNotification();
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        AgentBridge.removeListener(mListener);
        AgentBridge.shutdown();
        stopForeground(STOP_FOREGROUND_REMOVE);
        mForegroundStarted = false;
        super.onDestroy();
    }

    @Override
    public IBinder onBind(final Intent intent) {
        return null;
    }

    private void createNotificationChannel() {
        final NotificationManager manager =
                (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null) {
            return;
        }
        final NotificationChannel channel = new NotificationChannel(CHANNEL_ID, CHANNEL_NAME,
                NotificationManager.IMPORTANCE_LOW);
        channel.setDescription("Connection state of the Rune agent");
        channel.setShowBadge(false);
        manager.createNotificationChannel(channel);
    }

    private void startForegroundWithNotification() {
        final Notification notification = buildNotification();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }
        mForegroundStarted = true;
    }

    private void updateNotification() {
        if (!mForegroundStarted) {
            return;
        }
        NotificationManagerCompat.from(this).notify(NOTIFICATION_ID, buildNotification());
    }

    private Notification buildNotification() {
        final Intent intent = new Intent(this, AgentSettingsActivity.class);
        final PendingIntent pendingIntent = PendingIntent.getActivity(this, 0, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        return new NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle(AgentConfig.getAgentName(this))
                .setContentText(AgentBridge.getStatusLine(this))
                .setSmallIcon(R.drawable.ic_sms_light)
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setSilent(true)
                .setOngoing(true)
                .setShowWhen(false)
                .setContentIntent(pendingIntent)
                .build();
    }
}
