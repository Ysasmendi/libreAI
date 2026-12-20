package dev.pulsavoz.bridge;

import android.content.ComponentName;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.util.LruCache;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.TextView;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.regex.Pattern;

import dev.pulsavoz.bridge.Destinations.Entry;
import dev.pulsavoz.bridge.Destinations.Mode;

/** Sectioned, searchable rows. A check mark identifies the exact saved action, not just its app. */
final class EntriesAdapter extends BaseAdapter {
    record Row(Entry entry, int heading, String detail, String search) {}
    private static final Pattern MARKS = Pattern.compile("\\p{M}+");

    private List<Row> catalog = List.of();
    private final List<Row> visible = new ArrayList<>();
    private final LruCache<ComponentName, Drawable.ConstantState> icons = new LruCache<>(32);
    private final Set<String> selected;
    private final boolean multiple;
    private final ExecutorService worker;

    EntriesAdapter(Set<String> selected, boolean multiple, ExecutorService worker) {
        this.selected = selected;
        this.multiple = multiple;
        this.worker = worker;
    }

    private static String normalize(String text) {
        return MARKS.matcher(Normalizer.normalize(text, Normalizer.Form.NFD))
                .replaceAll("").toLowerCase(Locale.ROOT);
    }

    private static String label(Entry entry) {
        return entry.title() + "|" + entry.target().mode();
    }

    // Prepare searchable text and disambiguating labels on the discovery thread.
    static List<Row> prepare(List<Entry> entries) {
        List<Row> rows = new ArrayList<>(entries.size());
        Map<String, Integer> counts = new HashMap<>();
        for (Entry entry : entries) {
            String name = label(entry);
            counts.merge(name, 1, Integer::sum);
            counts.merge(name + "|" + entry.target().component().getPackageName(), 1, Integer::sum);
        }
        for (Entry entry : entries) {
            String name = label(entry);
            ComponentName id = entry.target().component();
            String detail = "";
            if (counts.get(name) > 1) {
                detail = counts.get(name + "|" + id.getPackageName()) > 1
                        ? id.flattenToShortString() : id.getPackageName();
            }
            rows.add(new Row(entry, 0, detail, normalize(entry.title() + " " + id.flattenToString())));
        }
        return rows;
    }

    void setRows(List<Row> rows) {
        catalog = rows;
    }

    void filter(String query, boolean quick) {
        String term = normalize(query.trim());
        visible.clear();
        int lastHeading = 0;
        for (Row row : catalog) {
            if (!row.search().contains(term)) continue;
            int heading = row.entry().target().mode() == Mode.APP ? R.string.pick_app : R.string.pick_voice;
            if (!quick && heading != lastHeading) {
                visible.add(new Row(null, heading, "", ""));
                lastHeading = heading;
            }
            visible.add(row);
        }
        notifyDataSetChanged();
    }

    @Override public int getCount() { return visible.size(); }
    @Override public Entry getItem(int position) { return visible.get(position).entry(); }
    @Override public long getItemId(int position) { return position; }
    @Override public int getViewTypeCount() { return 2; }
    @Override public int getItemViewType(int position) { return isEnabled(position) ? 1 : 0; }
    @Override public boolean areAllItemsEnabled() { return false; }
    @Override public boolean isEnabled(int position) { return getItem(position) != null; }

    @Override public View getView(int position, View recycled, ViewGroup parent) {
        Row row = visible.get(position);
        LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        if (row.entry() == null) {
            TextView title = (TextView) (recycled == null ? inflater.inflate(R.layout.group, parent, false) : recycled);
            title.setText(row.heading());
            return title;
        }
        View item = recycled == null ? inflater.inflate(R.layout.entry, parent, false) : recycled;
        Entry entry = row.entry();
        boolean checked = selected.contains(entry.key());
        TextView title = item.findViewById(R.id.name);
        title.setText(entry.title());
        TextView mode = item.findViewById(R.id.mode);
        mode.setText(entry.target().mode().label);
        TextView detail = item.findViewById(R.id.component);
        detail.setVisibility(row.detail().isEmpty() ? View.GONE : View.VISIBLE);
        detail.setText(row.detail());
        CheckBox star = item.findViewById(R.id.star);
        star.setVisibility(multiple ? View.VISIBLE : View.GONE);
        star.setChecked(checked);
        item.findViewById(R.id.tick).setVisibility(!multiple && checked ? View.VISIBLE : View.GONE);
        item.setSelected(checked);
        item.setStateDescription(checked ? parent.getContext().getString(R.string.selected) : null);
        loadIcon(item.findViewById(R.id.icon), entry.target().component());
        return item;
    }

    private void loadIcon(ImageView view, ComponentName id) {
        if (id.equals(view.getTag())) return;
        view.setTag(id);
        Drawable.ConstantState cached = icons.get(id);
        if (cached != null) {
            view.setImageDrawable(cached.newDrawable(view.getResources()));
            return;
        }
        view.setImageDrawable(null);
        PackageManager manager = view.getContext().getPackageManager();
        if (worker.isShutdown()) return;
        worker.execute(() -> {
            try {
                Drawable icon = manager.getActivityIcon(id);
                if (icon.getConstantState() != null) icons.put(id, icon.getConstantState());
                view.post(() -> {
                    if (id.equals(view.getTag())) view.setImageDrawable(icon);
                });
            } catch (PackageManager.NameNotFoundException | SecurityException unavailable) {
                // App changed during discovery. The component is revalidated on tap.
            }
        });
    }
}
