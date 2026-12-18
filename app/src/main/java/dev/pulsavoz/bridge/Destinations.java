package dev.pulsavoz.bridge;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;

import java.text.Collator;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class Destinations {
    enum Mode {
        ASSIST("Asistente", Intent.ACTION_ASSIST),
        VOICE("Comando de voz", Intent.ACTION_VOICE_COMMAND),
        APP("Abrir app", Intent.ACTION_MAIN);

        final String label;
        final String action;

        Mode(String label, String action) {
            this.label = label;
            this.action = action;
        }

        Intent intent() {
            Intent intent = new Intent(action);
            if (this == APP) intent.addCategory(Intent.CATEGORY_LAUNCHER);
            return intent;
        }
    }

    record Destination(Mode mode, ComponentName component, String app, String entry) {
        String key() {
            return mode.name() + "|" + component.flattenToString();
        }

        String displayName() {
            return app.equals(entry) ? app : app + " · " + entry;
        }

        Intent intent() {
            return mode.intent().setComponent(component).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        }
    }

    private final Context context;

    Destinations(Context context) {
        this.context = context;
    }

    List<Destination> installed() {
        PackageManager manager = context.getPackageManager();
        Map<String, Destination> unique = new LinkedHashMap<>();
        for (Mode mode : Mode.values()) {
            int flags = mode == Mode.APP ? 0 : PackageManager.MATCH_DEFAULT_ONLY;
            for (ResolveInfo resolved : manager.queryIntentActivities(mode.intent(), flags)) {
                ActivityInfo activity = resolved.activityInfo;
                if (activity == null || !activity.exported
                        || context.getPackageName().equals(activity.packageName)
                        || (activity.permission != null && context.checkSelfPermission(activity.permission)
                            != PackageManager.PERMISSION_GRANTED)) {
                    continue;
                }
                Destination destination = new Destination(mode,
                        new ComponentName(activity.packageName, activity.name),
                        activity.applicationInfo.loadLabel(manager).toString(),
                        resolved.loadLabel(manager).toString());
                unique.putIfAbsent(destination.key(), destination);
            }
        }
        List<Destination> destinations = new ArrayList<>(unique.values());
        Collator collator = Collator.getInstance();
        destinations.sort((left, right) -> {
            int mode = Integer.compare(left.mode() == Mode.APP ? 1 : 0,
                    right.mode() == Mode.APP ? 1 : 0);
            if (mode != 0) return mode;
            int name = collator.compare(left.displayName(), right.displayName());
            return name != 0 ? name : left.key().compareTo(right.key());
        });
        return destinations;
    }

    Destination selected(List<Destination> installed) {
        String key = context.getSharedPreferences("routing", Context.MODE_PRIVATE)
                .getString("destination", "");
        for (Destination destination : installed) {
            if (destination.key().equals(key)) return destination;
        }
        return null;
    }

    void select(Destination destination) {
        context.getSharedPreferences("routing", Context.MODE_PRIVATE).edit()
                .putString("destination", destination.key()).apply();
    }
}
