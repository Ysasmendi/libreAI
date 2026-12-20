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

/** The persisted key is independent of translated labels and of the app's display name. */
final class Destinations {
    enum Mode {
        ASSIST(R.string.mode_assist, Intent.ACTION_ASSIST),
        VOICE(R.string.mode_voice, Intent.ACTION_VOICE_COMMAND),
        APP(R.string.mode_app, Intent.ACTION_MAIN);

        final int label;
        final String action;

        Mode(int label, String action) {
            this.label = label;
            this.action = action;
        }

        Intent intent() {
            Intent intent = new Intent(action);
            if (this == APP) intent.addCategory(Intent.CATEGORY_LAUNCHER);
            return intent;
        }

        int matchFlags() {
            return this == APP ? 0 : PackageManager.MATCH_DEFAULT_ONLY;
        }
    }

    record Target(Mode mode, ComponentName component) {
        String key() {
            return mode.name() + "|" + component.flattenToString();
        }

        static Target parse(String key) {
            if (key == null) return null;
            int separator = key.indexOf('|');
            if (separator <= 0 || separator == key.length() - 1) return null;
            ComponentName name = ComponentName.unflattenFromString(key.substring(separator + 1));
            if (name == null || name.getPackageName().isEmpty() || name.getClassName().isEmpty()) {
                return null;
            }
            try {
                Target target = new Target(Mode.valueOf(key.substring(0, separator)), name);
                return key.equals(target.key()) ? target : null;
            } catch (IllegalArgumentException unknownMode) {
                return null;
            }
        }

        Intent intent() {
            // Never forward caller-supplied extras, URI grants or flags.
            Intent intent = mode.intent().setComponent(component).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            if (mode != Mode.APP) intent.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
            return intent;
        }
    }

    record Entry(Target target, String app, String label) {
        String title() {
            return app.equals(label) ? app : app + " · " + label;
        }

        String key() {
            return target.key();
        }
    }

    private final Context context;
    private final PackageManager manager;

    Destinations(Context context) {
        this.context = context.getApplicationContext();
        manager = context.getPackageManager();
    }

    private boolean eligible(ActivityInfo activity) {
        return activity != null && activity.enabled && activity.exported
                && activity.applicationInfo != null && activity.applicationInfo.enabled
                && activity.name != null && activity.packageName != null
                && !isBridge(activity.packageName)
                && (activity.permission == null || context.checkSelfPermission(activity.permission)
                    == PackageManager.PERMISSION_GRANTED);
    }

    // Both builds can coexist. Neither should ever route a gesture back to the other.
    private boolean isBridge(String packageName) {
        return context.getPackageName().equals(packageName)
                || "dev.pulsavoz.bridge".equals(packageName)
                || "dev.pulsavoz.bridge.preview".equals(packageName);
    }

    private static ComponentName component(ActivityInfo activity) {
        return new ComponentName(activity.packageName, activity.name);
    }

    private Entry describe(Target target, ResolveInfo result) {
        return new Entry(target, result.activityInfo.applicationInfo.loadLabel(manager).toString(),
                result.loadLabel(manager).toString());
    }

    // Query the actual action within the saved package. An explicit Intent alone would
    // also resolve activities whose filters changed in an update.
    private ResolveInfo lookup(Target target) {
        if (target == null || isBridge(target.component().getPackageName())) {
            return null;
        }
        Mode mode = target.mode();
        Intent query = mode.intent().setPackage(target.component().getPackageName());
        for (ResolveInfo result : manager.queryIntentActivities(query, mode.matchFlags())) {
            if (eligible(result.activityInfo) && target.component().equals(component(result.activityInfo))) {
                return result;
            }
        }
        return null;
    }

    /** Hot path for the gesture. One scoped query, no labels, icons or sorting. */
    Target resolve(String key) {
        Target target = Target.parse(key);
        return lookup(target) == null ? null : target;
    }

    Entry describe(String key) {
        Target target = Target.parse(key);
        ResolveInfo result = lookup(target);
        return result == null ? null : describe(target, result);
    }

    /** Full discovery is only used by the picker, on a worker thread. */
    List<Entry> installed() {
        Map<String, Entry> unique = new LinkedHashMap<>();
        for (Mode mode : Mode.values()) {
            for (ResolveInfo result : manager.queryIntentActivities(mode.intent(), mode.matchFlags())) {
                if (Thread.currentThread().isInterrupted()) return List.of();
                if (!eligible(result.activityInfo)) continue;
                Target target = new Target(mode, component(result.activityInfo));
                if (!unique.containsKey(target.key())) {
                    unique.put(target.key(), describe(target, result));
                }
            }
        }
        List<Entry> entries = new ArrayList<>(unique.values());
        sort(entries);
        return entries;
    }

    static void sort(List<Entry> entries) {
        Collator collator = Collator.getInstance();
        entries.sort((a, b) -> {
            int group = Boolean.compare(a.target().mode() == Mode.APP, b.target().mode() == Mode.APP);
            if (group != 0) return group;
            int name = collator.compare(a.title(), b.title());
            return name != 0 ? name : a.key().compareTo(b.key());
        });
    }
}
