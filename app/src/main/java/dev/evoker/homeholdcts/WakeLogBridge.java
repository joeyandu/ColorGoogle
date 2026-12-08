// SPDX-License-Identifier: GPL-3.0-only
package dev.evoker.homeholdcts;

import android.app.ForegroundServiceStartNotAllowedException;
import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Binder;
import android.os.Bundle;
import android.os.IBinder;

/** Runs in :watcher. Only ADB shell may supply the log-source Binder. */
public final class WakeLogBridge extends ContentProvider {
    static final String AUTHORITY = "dev.evoker.homeholdcts.wakelog";
    static volatile IDesktopSearchAgent agent;
    static boolean isSelected(Context c) {
        return c.getSharedPreferences("adb_log_source", 0).getBoolean("selected", false);
    }
    @Override public boolean onCreate() { return true; }
    @Override public Bundle call(String method, String arg, Bundle extras) {
        if (Binder.getCallingUid() != 2000) throw new SecurityException("ADB shell required");
        if (!"attach".equals(method)) throw new IllegalArgumentException("Unknown method");
        IBinder binder = extras == null ? null : extras.getBinder("agent");
        if (binder == null) throw new IllegalArgumentException("Missing agent");
        if (extras.getInt("version", -1) != BuildConfig.VERSION_CODE) throw new SecurityException("Agent version mismatch");
        IDesktopSearchAgent next = IDesktopSearchAgent.Stub.asInterface(binder);
        try {
            binder.linkToDeath(() -> {
                if (agent == next) {
                    AgentDiagnostics.app(getContext(), (RunIntent.localEnabled(getContext()) ? "AGENT_DISAPPEARED reason=unconfirmed session=" : "AGENT_DISCONNECTED after_master_stop session=") + extras.getString("session", "unknown"));
                    agent = null;
                    HomeHoldService.adbAgentChanged();
                    WirelessRecovery.get(getContext()).agentChanged();
                }
            }, 0);
        } catch (android.os.RemoteException e) { throw new IllegalStateException(e); }
        // Separate preferences file owned only by :watcher, avoiding cross-process overwrites.
        if (!getContext().getSharedPreferences("adb_log_source", 0).edit()
                .putBoolean("selected", true).commit()) throw new IllegalStateException("Cannot save log source");
        agent = next;
        AgentDiagnostics.app(getContext(), "AGENT_ATTACHED session=" + extras.getString("session", "unknown") + " generation=" + extras.getInt("generation"));
        HomeHoldService.adbAgentChanged();
        WirelessRecovery.get(getContext()).agentChanged();
        if (RunIntent.localEnabled(getContext())) {
            try {
                getContext().startForegroundService(new Intent(getContext(), HomeHoldService.class));
            } catch (ForegroundServiceStartNotAllowedException denied) {
                // The live Binder is attached. MainActivity starts the watcher on resume.
                AgentDiagnostics.app(getContext(), "WATCHER_START_DEFERRED reason=background_start_denied");
            }
        }
        Bundle result = new Bundle();
        result.putBoolean("attached", true);
        result.putInt("version", BuildConfig.VERSION_CODE);
        result.putBoolean("runEnabled", RunIntent.localEnabled(getContext()));
        return result;
    }
    @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) { throw new UnsupportedOperationException(); }
    @Override public String getType(Uri u) { return null; }
    @Override public Uri insert(Uri u, ContentValues v) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri u, String s, String[] a) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { throw new UnsupportedOperationException(); }
}
