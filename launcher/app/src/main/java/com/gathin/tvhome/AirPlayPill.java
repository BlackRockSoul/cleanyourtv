package com.gathin.tvhome;

import android.content.ActivityNotFoundException;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ProviderInfo;
import android.database.ContentObserver;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.TextView;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Home presentation for the optional, separately installed and same-signed AirPlay receiver. */
final class AirPlayPill implements AutoCloseable {
    static final String RECEIVER_PACKAGE = "io.github.jqssun.airplay.dot";
    private static final String AUTHORITY = RECEIVER_PACKAGE + ".control";
    private static final String OPEN_SETTINGS = RECEIVER_PACKAGE + ".OPEN_SETTINGS";
    private static final String RECEIVER_ACTIVITY = "io.github.jqssun.airplay.MainActivity";
    private static final String CONTROL_PERMISSION = RECEIVER_PACKAGE + ".permission.CONTROL";
    private static final Uri CONTROL = Uri.parse("content://" + AUTHORITY);

    private final TextView button;
    private final View focusFallback;
    private final AirPlayStatusIcon icon;
    private final Context app;
    private final ContentResolver resolver;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final ContentObserver observer = new ContentObserver(ui) {
        @Override public void onChange(boolean selfChange) { refresh(); }
    };

    // Worker owns registration. UI owns rendering and coalescing. A generation invalidates queued work on pause.
    private boolean registered;
    private volatile int generation;
    private boolean active;
    private boolean refreshing;
    private boolean refreshAgain;
    private boolean commandPending;
    private boolean settingsPending;
    private AirPlayState state;

    AirPlayPill(TextView button, View focusFallback) {
        this.button = button;
        this.focusFallback = focusFallback;
        app = button.getContext().getApplicationContext();
        resolver = app.getContentResolver();
        icon = new AirPlayStatusIcon(button.getContext());
        button.setCompoundDrawableTintList(null);
        button.setCompoundDrawablesRelativeWithIntrinsicBounds(icon, null, null, null);
        button.setOnClickListener(v -> toggle());
        // Consume a completed long press, so releasing OK cannot also toggle the receiver.
        button.setOnLongClickListener(v -> {
            openSettings();
            return true;
        });
        button.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View view, AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(view, info);
                info.removeAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_LONG_CLICK);
                info.addAction(new AccessibilityNodeInfo.AccessibilityAction(
                        AccessibilityNodeInfo.ACTION_LONG_CLICK,
                        view.getContext().getString(R.string.airplay_open_settings)));
            }
        });
    }

    void resume() {
        if (active) return;
        active = true;
        ++generation;
        refresh();
    }

    void pause() {
        if (!active) return;
        active = false;
        ++generation;
        refreshing = refreshAgain = commandPending = settingsPending = false;
        worker.execute(this::unregister);
    }

    @Override public void close() {
        pause();
        worker.shutdown();
    }

    void refresh() {
        if (!active) return;
        if (refreshing || commandPending) {
            refreshAgain = true;
            return;
        }
        refreshing = true;
        int ticket = generation;
        worker.execute(() -> {
            if (ticket != generation) return;
            AirPlayState observed = readStatus();
            ui.post(() -> {
                if (ticket != generation) return;
                refreshing = false;
                render(observed);
                flushRefresh();
            });
        });
    }

    private void toggle() {
        if (!active || settingsPending || commandPending || refreshing || state == null || !state.canToggle()) return;
        commandPending = true;
        int ticket = generation;
        boolean enable = state.enableOnToggle();
        worker.execute(() -> {
            if (ticket != generation) return;
            AirPlayState observed = null;
            try {
                if (trustedProvider()) {
                    Bundle extras = new Bundle();
                    extras.putBoolean("enabled", enable);
                    observed = decode(resolver.call(CONTROL, "setEnabled", null, extras));
                }
            } catch (RuntimeException ignored) {
                // App stopped, removed or updated during the call.
            }
            AirPlayState result = observed;
            ui.post(() -> {
                if (ticket != generation) return;
                commandPending = false;
                render(result);
                if (result == null) refresh();
                else flushRefresh();
            });
        });
    }

    private void openSettings() {
        if (!active || settingsPending || state == null) return;
        settingsPending = true;
        int ticket = generation;
        worker.execute(() -> {
            if (ticket != generation) return;
            boolean verified = false;
            try {
                verified = trustedProvider();
            } catch (RuntimeException ignored) {
                // Receiver replacement or removal can race with the long press.
            }
            boolean trusted = verified;
            ui.post(() -> {
                if (ticket != generation) return;
                settingsPending = false;
                if (!trusted) {
                    refresh();
                    return;
                }
                Intent intent = new Intent(OPEN_SETTINGS).setClassName(RECEIVER_PACKAGE, RECEIVER_ACTIVITY);
                try {
                    button.getContext().startActivity(intent);
                } catch (ActivityNotFoundException | SecurityException ignored) {
                    refresh();
                }
            });
        });
    }

    private void flushRefresh() {
        if (!refreshAgain) return;
        refreshAgain = false;
        refresh();
    }

    private AirPlayState readStatus() {
        try {
            if (!trustedProvider()) {
                unregister();
                return null;
            }
            // Subscribe before reading so a transition always has either the snapshot or a notification.
            if (!registered) {
                resolver.registerContentObserver(CONTROL, false, observer);
                registered = true;
            }
            return decode(resolver.call(CONTROL, "status", null, null));
        } catch (RuntimeException ignored) {
            unregister();
            return null;
        }
    }

    private boolean trustedProvider() {
        PackageManager pm = app.getPackageManager();
        ProviderInfo info = pm.resolveContentProvider(AUTHORITY, 0);
        return info != null && info.exported && info.enabled
                && RECEIVER_PACKAGE.equals(info.packageName)
                && pm.checkSignatures(app.getPackageName(), info.packageName) == PackageManager.SIGNATURE_MATCH
                && app.checkSelfPermission(CONTROL_PERMISSION) == PackageManager.PERMISSION_GRANTED;
    }

    private void unregister() {
        if (!registered) return;
        registered = false;
        resolver.unregisterContentObserver(observer);
    }

    private static AirPlayState decode(Bundle reply) {
        return reply == null ? null : AirPlayState.fromWire(reply.getString("state"));
    }

    private void render(AirPlayState observed) {
        state = observed;
        if (state == null) {
            if (button.hasFocus()) focusFallback.requestFocus();
            button.setVisibility(View.GONE);
            return;
        }
        int label;
        switch (state) {
            case OFF: label = R.string.airplay_off; break;
            case READY: label = R.string.airplay_ready; break;
            case CONNECTED: label = R.string.airplay_connected; break;
            case STARTING: label = R.string.airplay_starting; break;
            default: label = R.string.airplay_error; break;
        }
        Context context = button.getContext();
        String status = context.getString(R.string.airplay_status, context.getString(label));
        icon.setAirPlayState(state);
        button.setContentDescription(state.canToggle() ? status + ". " + context.getString(
                state.enableOnToggle() ? R.string.airplay_turn_on : R.string.airplay_turn_off) : status);
        button.setVisibility(View.VISIBLE);
    }
}
