package dev.pulsavoz.bridge;

import android.app.Activity;
import android.app.role.RoleManager;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.widget.TextView;

public final class SettingsActivity extends Activity {
    private Diagnostics diagnostics;
    private Routing routing;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        diagnostics = new Diagnostics(this);
        routing = new Routing(this);
        Ui.screen(this, R.layout.settings);
        findViewById(R.id.back).setOnClickListener(view -> finish());
        findViewById(R.id.defaults).setOnClickListener(view -> openDefaults());
        findViewById(R.id.clear_log).setOnClickListener(view -> {
            diagnostics.clear();
            showLog();
        });
        findViewById(R.id.role_settings).setOnClickListener(view -> {
            try {
                startActivity(new Intent(Settings.ACTION_VOICE_INPUT_SETTINGS));
            } catch (ActivityNotFoundException | SecurityException unavailable) {
                openDefaults();
            }
        });
        findViewById(R.id.change_assist).setOnClickListener(view ->
                startActivity(PickerActivity.intent(this, PickerActivity.Purpose.ASSIST)));
        findViewById(R.id.follow).setOnClickListener(view -> {
            routing.select(true, null);
            showOverride();
        });
    }

    @Override protected void onResume() {
        super.onResume();
        showVersion(R.id.version, R.string.version, getPackageName());
        showVersion(R.id.librepods_version, R.string.librepods_version, Diagnostics.LIBREPODS);
        Diagnostics.Receiver receiver = diagnostics.receiver();
        Ui.showReceiver(findViewById(R.id.receiver), receiver);
        TextView prediction = findViewById(R.id.prediction);
        prediction.setText(switch (receiver.status()) {
            case LIBREAI -> R.string.predicted_here;
            case OTHER -> R.string.predicted_other;
            case NONE -> R.string.predicted_none;
            case CHOOSER -> R.string.predicted_chooser;
        });
        View current = findViewById(R.id.current_app);
        current.setVisibility(receiver.packageName() == null ? View.GONE : View.VISIBLE);
        if (receiver.packageName() != null) {
            current.setOnClickListener(view -> Ui.launch(this, new Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", receiver.packageName(), null))));
        }
        showLog();
        RoleManager roles = getSystemService(RoleManager.class);
        boolean available = roles != null && roles.isRoleAvailable(RoleManager.ROLE_ASSISTANT);
        TextView role = findViewById(R.id.role_state);
        role.setVisibility(available ? View.VISIBLE : View.GONE);
        role.setText(available && roles.isRoleHeld(RoleManager.ROLE_ASSISTANT)
                ? R.string.role_active : R.string.role_inactive);
        showOverride();
    }

    private void showVersion(int id, int format, String packageName) {
        TextView view = findViewById(id);
        try {
            String version = getPackageManager().getPackageInfo(packageName, 0).versionName;
            view.setText(getString(format, version == null ? "" : version).trim());
            if (id == R.id.librepods_version) view.setTextColor(getColor(R.color.mint));
        } catch (PackageManager.NameNotFoundException missing) {
            view.setText(R.string.librepods_unknown);
            view.setTextColor(getColor(R.color.notice));
        }
    }

    private void showLog() {
        boolean empty = Ui.showReceipt(this, diagnostics) == null;
        findViewById(R.id.clear_log).setVisibility(empty ? View.GONE : View.VISIBLE);
    }

    private void showOverride() {
        TextView target = findViewById(R.id.assist_target);
        String key = routing.assistOverride();
        if (key.isEmpty()) {
            target.setText(R.string.follow);
        } else {
            Destinations.Entry entry = new Destinations(this).describe(key);
            target.setText(entry == null ? getString(R.string.target_unavailable)
                    : getString(R.string.entry_summary, entry.title(), getString(entry.target().mode().label)));
        }
        findViewById(R.id.follow).setVisibility(key.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private void openDefaults() {
        Ui.launch(this, new Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS));
    }
}
