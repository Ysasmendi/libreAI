package dev.pulsavoz.bridge;

import android.app.Activity;
import android.app.KeyguardManager;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.hardware.display.DisplayManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.view.Display;
import android.view.View;

/** Exported Android entry point. Never accepts a destination from the caller. */
public final class RouteActivity extends Activity {
    static final long FOCUS_TIMEOUT_MS = 5_000;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable timeout = () -> complete(Diagnostics.Outcome.EXPIRED);
    private Diagnostics diagnostics;
    private long receipt;
    private long deadline;
    private boolean handled;
    private boolean attachedAsleep;

    @Override protected void attachBaseContext(Context base) {
        super.attachBaseContext(base);
        // The power state can change during cold activity startup, before onCreate runs.
        attachedAsleep = !base.getSystemService(PowerManager.class).isInteractive();
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        String action = getIntent().getAction();
        if (!Intent.ACTION_VOICE_COMMAND.equals(action) && !Intent.ACTION_ASSIST.equals(action)) {
            finish();
            return;
        }

        diagnostics = new Diagnostics(this);
        if (state == null) {
            deadline = SystemClock.elapsedRealtime() + FOCUS_TIMEOUT_MS;
            receipt = diagnostics.receive(action);
        } else {
            if (state.getBoolean("handled")) {
                finish();
                return;
            }
            deadline = state.getLong("deadline");
            receipt = state.getLong("receipt");
        }
        if (!canRoute()) return;
        handler.postDelayed(timeout, Math.max(0, deadline - SystemClock.elapsedRealtime()));
        setContentView(new View(this));
    }

    private boolean canRoute() {
        if (handled || isFinishing() || isDestroyed()) return false;
        Display screen = getSystemService(DisplayManager.class).getDisplay(Display.DEFAULT_DISPLAY);
        // A Handler's clock stops during deep sleep. Check real elapsed time again on focus.
        if (SystemClock.elapsedRealtime() >= deadline) {
            complete(Diagnostics.Outcome.EXPIRED);
        } else if (attachedAsleep || !getSystemService(PowerManager.class).isInteractive()
                || screen == null || screen.getState() != Display.STATE_ON
                || getSystemService(KeyguardManager.class).isKeyguardLocked()) {
            complete(Diagnostics.Outcome.LOCKED);
        }
        return !handled;
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (!focused || !canRoute()) return;

        Routing.Plan plan = new Routing(this).plan(getIntent().getAction());
        if (plan.ask()) {
            pick(PickerActivity.Purpose.ASK, Diagnostics.Outcome.CHOOSING);
            return;
        }
        Destinations.Target target = new Destinations(this).resolve(plan.key());
        if (!canRoute()) return;
        if (target == null) {
            pick(plan.assistOnly() ? PickerActivity.Purpose.REPAIR_ASSIST : PickerActivity.Purpose.FIRST,
                    plan.key().isEmpty() ? Diagnostics.Outcome.CHOOSING : Diagnostics.Outcome.MISSING);
            return;
        }
        try {
            startActivity(target.intent());
            complete(Diagnostics.Outcome.REQUESTED);
        } catch (ActivityNotFoundException | SecurityException unavailable) {
            pick(plan.assistOnly() ? PickerActivity.Purpose.REPAIR_ASSIST : PickerActivity.Purpose.FIRST,
                    Diagnostics.Outcome.REJECTED);
        }
    }

    private void pick(PickerActivity.Purpose purpose, Diagnostics.Outcome outcome) {
        try {
            startActivity(PickerActivity.intent(this, purpose, receipt, outcome));
            complete(outcome);
        } catch (ActivityNotFoundException | SecurityException unavailable) {
            complete(Diagnostics.Outcome.REJECTED);
        }
    }

    private void complete(Diagnostics.Outcome outcome) {
        if (handled) return;
        handled = true;
        handler.removeCallbacks(timeout);
        diagnostics.update(receipt, outcome);
        finish();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putBoolean("handled", handled);
        state.putLong("deadline", deadline);
        state.putLong("receipt", receipt);
    }

    @Override protected void onStop() {
        if (!isChangingConfigurations() && !isFinishing() && !handled) {
            complete(Diagnostics.Outcome.EXPIRED);
        }
        super.onStop();
    }

    @Override protected void onDestroy() {
        handler.removeCallbacks(timeout);
        super.onDestroy();
    }
}
