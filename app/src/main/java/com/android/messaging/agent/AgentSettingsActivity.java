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

import android.os.Bundle;
import android.text.InputType;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.android.messaging.ui.BugleActionBarActivity;

import java.util.UUID;

/**
 * Settings for the Rune agent seam: relay URL, optional token, agent display name,
 * a live connection status line, and buttons to save-and-connect and to send one
 * test outbound frame through the bridge.
 *
 * <p>Plain programmatic UI (no layout XML), themed as a settings activity. Reachable
 * from the app's General settings screen.</p>
 */
public final class AgentSettingsActivity extends BugleActionBarActivity {

    private EditText mRelayUrlEdit;
    private EditText mTokenEdit;
    private EditText mAgentNameEdit;
    private TextView mStatusText;

    private final AgentSocket.Listener mListener = new AgentSocket.Listener() {
        @Override
        public void onConnectionStateChanged(final boolean connected, final String presence,
                final String lastError) {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    refreshStatus();
                }
            });
        }
    };

    @Override
    protected void onCreate(final Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        }

        final int padding = (int) (16 * getResources().getDisplayMetrics().density);
        final LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(padding, padding, padding, padding);

        mStatusText = new TextView(this);
        layout.addView(mStatusText, matchWidthWrapHeight());

        mRelayUrlEdit = addField(layout, "Relay URL",
                AgentConfig.getRelayUrl(this),
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                        | InputType.TYPE_TEXT_VARIATION_URI);
        mTokenEdit = addField(layout, "Token (optional)",
                AgentConfig.getToken(this),
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        mAgentNameEdit = addField(layout, "Agent name",
                AgentConfig.getAgentName(this),
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);

        final Button saveButton = new Button(this);
        saveButton.setText("Save & connect");
        saveButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(final View view) {
                saveFieldsFromUi();
                AgentBridge.connect(AgentSettingsActivity.this);
                Toast.makeText(AgentSettingsActivity.this, "Saved", Toast.LENGTH_SHORT).show();
                refreshStatus();
            }
        });
        layout.addView(saveButton, matchWidthWrapHeight());

        final Button testButton = new Button(this);
        testButton.setText("Send test message");
        testButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(final View view) {
                // Persist what is on screen first so the test proves the send path
                // against the URL/token the user is looking at.
                saveFieldsFromUi();
                AgentBridge.init(AgentSettingsActivity.this);
                final boolean sent = AgentBridge.sendOutbound(AgentAddressing.AGENT_ADDRESS,
                        "test from rune", UUID.randomUUID().toString());
                Toast.makeText(AgentSettingsActivity.this,
                        sent ? "Test message sent to relay"
                                : "Not connected - test message not sent",
                        Toast.LENGTH_SHORT).show();
                refreshStatus();
            }
        });
        layout.addView(testButton, matchWidthWrapHeight());

        final ScrollView scrollView = new ScrollView(this);
        scrollView.addView(layout);
        setContentView(scrollView);
        refreshStatus();
    }

    @Override
    protected void onResume() {
        super.onResume();
        AgentBridge.addListener(mListener);
        refreshStatus();
    }

    @Override
    protected void onPause() {
        AgentBridge.removeListener(mListener);
        super.onPause();
    }

    @Override
    public boolean onOptionsItemSelected(final MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            finish();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    private EditText addField(final LinearLayout layout, final String label,
            final String initialValue, final int inputType) {
        final TextView labelView = new TextView(this);
        labelView.setText(label);
        final LinearLayout.LayoutParams labelParams = matchWidthWrapHeight();
        labelParams.topMargin = (int) (12 * getResources().getDisplayMetrics().density);
        layout.addView(labelView, labelParams);

        final EditText edit = new EditText(this);
        edit.setText(initialValue);
        edit.setSingleLine(true);
        edit.setInputType(inputType);
        layout.addView(edit, matchWidthWrapHeight());
        return edit;
    }

    private LinearLayout.LayoutParams matchWidthWrapHeight() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private void saveFieldsFromUi() {
        AgentConfig.setRelayUrl(this, mRelayUrlEdit.getText().toString());
        AgentConfig.setToken(this, mTokenEdit.getText().toString());
        AgentConfig.setAgentName(this, mAgentNameEdit.getText().toString());
        AgentConfig.setEnabled(this, true);
    }

    private void refreshStatus() {
        if (mStatusText != null) {
            mStatusText.setText(AgentBridge.getStatusLine(this));
        }
    }
}
