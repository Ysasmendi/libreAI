package dev.pulsavoz.bridge;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.RadioGroup;
import android.widget.TextView;

public final class SetupActivity extends Activity {
    private Routing routing;
    private Destinations destinations;
    private Diagnostics diagnostics;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        routing = new Routing(this);
        destinations = new Destinations(this);
        diagnostics = new Diagnostics(this);
        Ui.screen(this, R.layout.setup);

        RadioGroup modes = findViewById(R.id.modes);
        modes.setOnCheckedChangeListener((group, id) -> {
            if (id == View.NO_ID) return;
            boolean ask = id == R.id.selector;
            if (ask != routing.asks()) {
                routing.setAsks(ask);
                renderSelection();
            }
        });
        findViewById(R.id.choose).setOnClickListener(v -> openPicker(routing.asks()
                ? PickerActivity.Purpose.FAVORITES : PickerActivity.Purpose.AUTO));
        findViewById(R.id.try_selection).setOnClickListener(v -> testSelection());
        findViewById(R.id.test_command).setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle(R.string.test_title)
                .setMessage(R.string.test_help)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.continue_action,
                        (dialog, button) -> Ui.launch(this, Diagnostics.voiceCommand()))
                .show());
        View.OnClickListener settings = v -> startActivity(new Intent(this, SettingsActivity.class));
        findViewById(R.id.settings).setOnClickListener(settings);
        findViewById(R.id.diagnostics).setOnClickListener(settings);
    }

    @Override protected void onResume() {
        super.onResume();
        RadioGroup modes = findViewById(R.id.modes);
        modes.check(routing.asks() ? R.id.selector : R.id.automatic);
        renderSelection();
        Ui.showReceiver(findViewById(R.id.receiver), diagnostics.receiver());
        Ui.showReceipt(this, diagnostics);
        Intent librePods = getPackageManager().getLaunchIntentForPackage(Diagnostics.LIBREPODS);
        View open = findViewById(R.id.open_librepods);
        open.setVisibility(librePods == null ? View.GONE : View.VISIBLE);
        if (librePods != null) open.setOnClickListener(v -> Ui.launch(this, librePods));
    }

    private void renderSelection() {
        TextView title = findViewById(R.id.target);
        TextView mode = findViewById(R.id.target_mode);
        TextView hint = findViewById(R.id.target_hint);
        Button choose = findViewById(R.id.choose);
        View test = findViewById(R.id.try_selection);
        mode.setVisibility(View.GONE);
        if (routing.asks()) {
            int count = routing.favorites().size();
            title.setText(count == 0 ? getString(R.string.ask_every_time)
                    : getResources().getQuantityString(R.plurals.favorites_count, count, count));
            hint.setText(count == 0 ? R.string.ask_hint : R.string.favorites_hint);
            choose.setText(count == 0 ? R.string.pick_favorites : R.string.edit_favorites);
            test.setContentDescription(getString(R.string.test_selector));
            test.setVisibility(View.VISIBLE);
            return;
        }

        String key = routing.destination();
        Destinations.Entry entry = destinations.describe(key);
        if (entry == null) {
            title.setText(key.isEmpty() ? R.string.no_target : R.string.target_unavailable);
            hint.setText(key.isEmpty() ? R.string.no_target_hint : R.string.missing_hint);
        } else {
            title.setText(entry.title());
            mode.setVisibility(View.VISIBLE);
            mode.setText(entry.target().mode().label);
            hint.setText(entry.target().mode() == Destinations.Mode.APP
                    ? R.string.app_hint : R.string.auto_hint);
        }
        choose.setText(key.isEmpty() ? R.string.choose_target : R.string.change_target);
        test.setContentDescription(getString(R.string.test_target));
        test.setVisibility(entry == null ? View.GONE : View.VISIBLE);
    }

    private void openPicker(PickerActivity.Purpose purpose) {
        startActivity(PickerActivity.intent(this, purpose));
    }

    private void testSelection() {
        if (routing.asks()) {
            openPicker(PickerActivity.Purpose.ASK);
        } else {
            Destinations.Target target = destinations.resolve(routing.destination());
            if (target == null || !Ui.launch(this, target.intent())) renderSelection();
        }
    }
}
