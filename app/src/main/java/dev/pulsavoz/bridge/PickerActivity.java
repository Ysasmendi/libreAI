package dev.pulsavoz.bridge;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import dev.pulsavoz.bridge.Destinations.Entry;
import dev.pulsavoz.bridge.Diagnostics.Outcome;

/** Private UI for setup, gesture-time choices and recovery. No extras from the external intent. */
public final class PickerActivity extends Activity {
    enum Purpose { AUTO, ASSIST, FAVORITES, ASK, FIRST, REPAIR_ASSIST }

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private Future<?> loading;
    private int generation;
    private Destinations destinations;
    private Routing routing;
    private Diagnostics diagnostics;
    private Purpose purpose;
    private Outcome reason;
    private long receipt;
    private boolean expanded;
    private boolean launched;
    private Set<String> selected;
    private EntriesAdapter adapter;
    private ListView list;
    private EditText search;
    private Button action;
    private TextView hint;
    private TextView title;
    private TextView empty;
    private int firstVisible;
    private int offset;
    private AlertDialog confirmation;
    private String pending;

    static Intent intent(Context context, Purpose purpose) {
        return intent(context, purpose, 0, Outcome.CHOOSING);
    }

    static Intent intent(Context context, Purpose purpose, long receipt, Outcome reason) {
        return new Intent(context, PickerActivity.class).putExtra("purpose", purpose.name())
                .putExtra("receipt", receipt).putExtra("reason", reason.name());
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        purpose = Purpose.valueOf(getIntent().getStringExtra("purpose"));
        reason = Outcome.valueOf(getIntent().getStringExtra("reason"));
        receipt = getIntent().getLongExtra("receipt", 0);
        destinations = new Destinations(this);
        routing = new Routing(this);
        diagnostics = new Diagnostics(this);
        Ui.screen(this, R.layout.picker);
        title = findViewById(R.id.title);
        hint = findViewById(R.id.hint);
        empty = findViewById(R.id.empty);
        search = findViewById(R.id.search);
        list = findViewById(R.id.entries);
        action = findViewById(R.id.picker_action);
        findViewById(R.id.screen).setOnClickListener(v -> finish());
        findViewById(R.id.close).setOnClickListener(v -> finish());

        selected = new HashSet<>();
        if (purpose == Purpose.FAVORITES) {
            selected.addAll(routing.favorites());
        } else if (purpose != Purpose.ASK) {
            selected.add(assistOnly() ? routing.assistOverride() : routing.destination());
            selected.remove("");
        }
        if (state != null) {
            expanded = state.getBoolean("expanded");
            firstVisible = state.getInt("first");
            offset = state.getInt("offset");
            pending = state.getString("pending");
            ArrayList<String> saved = state.getStringArrayList("selected");
            if (saved != null) selected = new HashSet<>(saved);
        }
        adapter = new EntriesAdapter(selected, purpose == Purpose.FAVORITES, worker);
        list.setAdapter(adapter);
        list.setEmptyView(empty);
        list.setOnItemClickListener((parent, view, position, id) -> choose(adapter.getItem(position)));
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                adapter.filter(s.toString(), false);
                list.setSelection(0);
            }
        });
        configure(quick(), false);
    }

    private boolean assistOnly() {
        return purpose == Purpose.ASSIST || purpose == Purpose.REPAIR_ASSIST;
    }

    private boolean quick() {
        return purpose == Purpose.ASK && !expanded && !routing.favorites().isEmpty();
    }

    @Override protected void onStart() {
        super.onStart();
        load();
    }

    private void load() {
        if (loading != null) loading.cancel(true);
        int request = ++generation;
        boolean quick = quick();
        Set<String> favorites = routing.favorites();
        loading = worker.submit(() -> {
            List<Entry> entries = new ArrayList<>();
            if (quick) {
                for (String key : favorites) {
                    if (Thread.currentThread().isInterrupted()) return;
                    Entry entry = destinations.describe(key);
                    if (entry != null) entries.add(entry);
                }
                Destinations.sort(entries);
            }
            boolean missing = quick && entries.isEmpty();
            if (!quick || missing) entries = destinations.installed();
            List<EntriesAdapter.Row> result = EntriesAdapter.prepare(entries);
            if (!Thread.currentThread().isInterrupted()) {
                runOnUiThread(() -> {
                    if (request != generation || isFinishing() || isDestroyed()) return;
                    display(result, quick && !missing, missing);
                });
            }
        });
    }

    private void display(List<EntriesAdapter.Row> rows, boolean quick, boolean missing) {
        configure(quick, missing);
        if (purpose == Purpose.FAVORITES) {
            Set<String> valid = new HashSet<>();
            for (var row : rows) valid.add(row.entry().key());
            selected.retainAll(valid);
            showCount();
            action.setEnabled(true);
        }
        empty.setText(R.string.empty);
        adapter.setRows(rows);
        adapter.filter(search.getText().toString(), quick);
        if (firstVisible > 0 || offset != 0) list.setSelectionFromTop(firstVisible, offset);
        if (pending != null && confirmation == null) {
            for (var row : rows) {
                if (row.entry().key().equals(pending)) {
                    confirm(row.entry());
                    return;
                }
            }
            pending = null;
        }
    }

    private void configure(boolean quick, boolean missing) {
        title.setText(switch (purpose) {
            case FAVORITES -> R.string.edit_favorites;
            case ASK -> quick ? R.string.quick_title : R.string.picker_title;
            case ASSIST, REPAIR_ASSIST -> R.string.assist_override;
            default -> R.string.choose_target;
        });
        search.setVisibility(quick ? View.GONE : View.VISIBLE);
        int info = switch (purpose) {
            case FAVORITES -> R.string.favorites_info;
            case FIRST -> R.string.first_info;
            case ASSIST, REPAIR_ASSIST -> R.string.assist_info;
            default -> 0;
        };
        if (reason == Outcome.MISSING || reason == Outcome.REJECTED) info = reason.label;
        if (missing) info = R.string.favorites_empty;
        hint.setVisibility(info == 0 ? View.GONE : View.VISIBLE);
        if (info != 0) hint.setText(info);
        action.setVisibility(View.VISIBLE);
        if (purpose == Purpose.FAVORITES) {
            action.setBackgroundResource(R.drawable.primary);
            action.setTextColor(getColor(R.color.mint_ink));
            showCount();
            action.setEnabled(false);
            action.setOnClickListener(v -> {
                routing.setFavorites(selected);
                finish();
            });
        } else if (quick) {
            action.setText(R.string.all_apps);
            action.setOnClickListener(v -> {
                expanded = true;
                firstVisible = offset = 0;
                action.setEnabled(false);
                load();
            });
        } else if (purpose == Purpose.AUTO && !routing.destination().isEmpty()) {
            action.setText(R.string.clear_target);
            action.setOnClickListener(v -> {
                routing.select(false, null);
                finish();
            });
        } else {
            action.setVisibility(View.GONE);
        }
    }

    private void showCount() {
        int count = selected.size();
        action.setText(count == 0 ? getString(R.string.save_without_favorites)
                : getResources().getQuantityString(R.plurals.save_favorites, count, count));
    }

    private void choose(Entry entry) {
        if (entry == null || launched) return;
        switch (purpose) {
            case FAVORITES -> {
                if (!selected.add(entry.key())) selected.remove(entry.key());
                showCount();
                adapter.notifyDataSetChanged();
            }
            case ASK -> launch(entry, false);
            default -> confirm(entry);
        }
    }

    private void confirm(Entry entry) {
        pending = entry.key();
        boolean fromGesture = purpose == Purpose.FIRST || purpose == Purpose.REPAIR_ASSIST;
        int info = entry.target().mode() == Destinations.Mode.APP ? R.string.app_hint : R.string.voice_description;
        confirmation = new AlertDialog.Builder(this)
                .setTitle(entry.title())
                .setMessage(getString(R.string.confirm_detail, getString(entry.target().mode().label),
                        entry.target().component().flattenToShortString(), getString(info)))
                .setNegativeButton(R.string.cancel, null)
                .setNeutralButton(R.string.try_first, null)
                .setPositiveButton(fromGesture ? R.string.save_open : R.string.save, (d, which) -> {
                    if (fromGesture) {
                        launch(entry, true);
                    } else {
                        Destinations.Target target = validate(entry);
                        if (target != null) {
                            routing.select(assistOnly(), target);
                            finish();
                        }
                    }
                }).create();
        confirmation.setOnDismissListener(d -> {
            confirmation = null;
            pending = null;
        });
        confirmation.show();
        confirmation.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
            Destinations.Target target = validate(entry);
            if (target != null) Ui.launch(this, target.intent());
        });
    }

    private Destinations.Target validate(Entry entry) {
        Destinations.Target target = destinations.resolve(entry.key());
        if (target == null) {
            Toast.makeText(this, R.string.missing, Toast.LENGTH_LONG).show();
            diagnostics.update(receipt, Outcome.MISSING);
            if (confirmation != null) confirmation.dismiss();
            load();
        }
        return target;
    }

    private void launch(Entry entry, boolean save) {
        Destinations.Target target = validate(entry);
        if (target == null || launched) return;
        if (Ui.launch(this, target.intent())) {
            launched = true;
            if (save) routing.select(assistOnly(), target);
            diagnostics.update(receipt, Outcome.REQUESTED);
            finish();
        } else {
            diagnostics.update(receipt, Outcome.REJECTED);
            load();
        }
    }

    private void rememberPosition() {
        firstVisible = list.getFirstVisiblePosition();
        offset = list.getChildCount() == 0 ? 0 : list.getChildAt(0).getTop();
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        rememberPosition();
        out.putBoolean("expanded", expanded);
        out.putInt("first", firstVisible);
        out.putInt("offset", offset);
        out.putString("pending", pending);
        out.putStringArrayList("selected", new ArrayList<>(selected));
    }

    @Override protected void onStop() {
        rememberPosition();
        generation++;
        if (loading != null) loading.cancel(true);
        // A gesture menu belongs to this interaction only. Do not resurface it after Home.
        if (purpose == Purpose.ASK && receipt != 0 && !isFinishing() && !isChangingConfigurations()) {
            finish();
        }
        super.onStop();
    }

    @Override public void finish() {
        if (receipt != 0 && !launched) diagnostics.cancelPicker(receipt);
        super.finish();
    }

    @Override protected void onDestroy() {
        worker.shutdownNow();
        if (confirmation != null) confirmation.dismiss();
        super.onDestroy();
    }
}
