package dev.pulsavoz.bridge;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import java.util.HashSet;
import java.util.Set;

final class Routing {
    // Keep the 0.1.x preference name and key for in-place upgrades.
    private static final String DESTINATION = "destination";
    private static final String ASSIST_OVERRIDE = "assist_destination";
    private static final String ASK = "ask";
    private static final String FAVORITES = "favorites";
    private final SharedPreferences preferences;

    Routing(Context context) {
        preferences = context.getSharedPreferences("routing", Context.MODE_PRIVATE);
    }

    String destination() {
        return preferences.getString(DESTINATION, "");
    }

    String assistOverride() {
        return preferences.getString(ASSIST_OVERRIDE, "");
    }

    boolean asks() {
        return preferences.getBoolean(ASK, false);
    }

    void setAsks(boolean value) {
        preferences.edit().putBoolean(ASK, value).apply();
    }

    void select(boolean assistOnly, Destinations.Target target) {
        preferences.edit().putString(assistOnly ? ASSIST_OVERRIDE : DESTINATION,
                target == null ? null : target.key()).apply();
    }

    Set<String> favorites() {
        return new HashSet<>(preferences.getStringSet(FAVORITES, Set.of()));
    }

    void setFavorites(Set<String> keys) {
        preferences.edit().putStringSet(FAVORITES, new HashSet<>(keys)).apply();
    }

    record Plan(boolean ask, boolean assistOnly, String key) {}

    Plan plan(String action) {
        if (Intent.ACTION_ASSIST.equals(action) && !assistOverride().isEmpty()) {
            return new Plan(false, true, assistOverride());
        }
        return new Plan(asks(), false, destination());
    }
}
