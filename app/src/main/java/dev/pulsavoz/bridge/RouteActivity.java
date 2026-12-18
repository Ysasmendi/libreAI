package dev.pulsavoz.bridge;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;

public final class RouteActivity extends Activity {
    private boolean routed;

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        String action = getIntent().getAction();
        if (!Intent.ACTION_VOICE_COMMAND.equals(action) && !Intent.ACTION_ASSIST.equals(action)) {
            finish();
            return;
        }
        setContentView(new View(this));
    }

    @Override
    public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (!focused || routed || isFinishing()) return;
        routed = true;

        Destinations destinations = new Destinations(this);
        Destinations.Destination selected = destinations.selected(destinations.installed());
        if (selected != null) {
            try {
                startActivity(selected.intent());
                finish();
                return;
            } catch (ActivityNotFoundException | SecurityException ignored) {
                // App availability may have changed since discovery.
            }
        }
        startActivity(new Intent(this, SetupActivity.class)
                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra(SetupActivity.EXTRA_PICK, true));
        finish();
    }
}
