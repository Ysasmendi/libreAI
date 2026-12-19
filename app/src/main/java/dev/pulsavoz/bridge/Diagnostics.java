package dev.pulsavoz.bridge;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.text.format.DateFormat;

import java.util.Date;
import java.util.concurrent.TimeUnit;

/** Predicted resolution and actual receipt are independent signals. Neither identifies the caller. */
final class Diagnostics {
    static final String LIBREPODS = "me.kavishdevar.librepods";

    enum Status { LIBREAI, OTHER, CHOOSER, NONE }

    record Receiver(Status status, String label, String packageName) {}

    enum Outcome {
        RECEIVED(R.string.received),
        REQUESTED(R.string.requested),
        CHOOSING(R.string.choosing),
        MISSING(R.string.missing),
        REJECTED(R.string.rejected),
        LOCKED(R.string.locked),
        EXPIRED(R.string.expired),
        CANCELLED(R.string.cancelled);

        final int label;
        Outcome(int label) { this.label = label; }
    }

    record Receipt(long time, String action, Outcome outcome) {
        String summary(Context context) {
            String name = context.getString(Intent.ACTION_ASSIST.equals(action)
                    ? R.string.mode_assist : R.string.mode_voice);
            return context.getString(R.string.entry_summary, name,
                    DateFormat.getTimeFormat(context).format(new Date(time)));
        }
    }

    private final Context context;
    private final SharedPreferences log;

    Diagnostics(Context context) {
        this.context = context.getApplicationContext();
        log = context.getSharedPreferences("last_command", Context.MODE_PRIVATE);
    }

    static Intent voiceCommand() {
        return new Intent(Intent.ACTION_VOICE_COMMAND).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    Receiver receiver() {
        PackageManager manager = context.getPackageManager();
        Intent intent = voiceCommand();
        int flags = PackageManager.MATCH_DEFAULT_ONLY;
        ResolveInfo resolved = manager.resolveActivity(intent, flags);
        if (resolved == null || resolved.activityInfo == null) {
            return new Receiver(Status.NONE, context.getString(R.string.no_receiver), null);
        }
        var activity = resolved.activityInfo;
        var current = new ComponentName(activity.packageName, activity.name);
        if (current.equals(new ComponentName(context, RouteActivity.class))) {
            return new Receiver(Status.LIBREAI, context.getString(R.string.app_name), null);
        }
        for (ResolveInfo match : manager.queryIntentActivities(intent, flags)) {
            var info = match.activityInfo;
            if (info != null && current.getPackageName().equals(info.packageName)
                    && current.getClassName().equals(info.name)) {
                return new Receiver(Status.OTHER, info.applicationInfo.loadLabel(manager).toString(),
                        info.packageName);
            }
        }
        return new Receiver(Status.CHOOSER, context.getString(R.string.possible_picker), null);
    }

    // A single, local receipt. No arbitrary intent data, app list, audio or sender metadata.
    long receive(String action) {
        long time = System.currentTimeMillis();
        log.edit().putLong("time", time).putString("action", action)
                .putString("outcome", Outcome.RECEIVED.name()).apply();
        return time;
    }

    void update(long time, Outcome outcome) {
        // Tests launched from settings use zero. An older picker must not overwrite a newer gesture.
        if (time > 0 && log.getLong("time", 0) == time) {
            log.edit().putString("outcome", outcome.name()).apply();
        }
    }

    void cancelPicker(long time) {
        if (Outcome.CHOOSING.name().equals(log.getString("outcome", ""))) {
            update(time, Outcome.CANCELLED);
        }
    }

    Receipt last() {
        long time = log.getLong("time", 0);
        if (time == 0) return null;
        long age = System.currentTimeMillis() - time;
        if (age < 0 || age >= TimeUnit.DAYS.toMillis(1)) {
            clear();
            return null;
        }
        try {
            return new Receipt(time, log.getString("action", ""),
                    Outcome.valueOf(log.getString("outcome", "")));
        } catch (IllegalArgumentException invalid) {
            clear();
            return null;
        }
    }

    void clear() {
        log.edit().clear().apply();
    }
}
