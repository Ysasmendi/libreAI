package dev.pulsavoz.bridge;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.os.Build;
import android.view.View;
import android.view.WindowInsets;
import android.widget.TextView;
import android.widget.Toast;

final class Ui {
    private Ui() {}

    @SuppressWarnings("deprecation") // API 30–34 opt in to the edge-to-edge layout enforced on 35.
    static void screen(Activity activity, int layout) {
        if (Build.VERSION.SDK_INT < 35) activity.getWindow().setDecorFitsSystemWindows(false);
        activity.setContentView(layout);
        View root = activity.findViewById(R.id.screen);
        int maxWidth = Math.round(600 * activity.getResources().getDisplayMetrics().density);
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            var bars = insets.getInsets(WindowInsets.Type.systemBars()
                    | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
            int inset = Math.max(0, (view.getWidth() - bars.left - bars.right - maxWidth) / 2);
            view.setPadding(bars.left + inset, bars.top, bars.right + inset, bars.bottom);
            return insets;
        });
        root.addOnLayoutChangeListener((view, l, t, r, b, oldL, oldT, oldR, oldB) -> {
            if (r - l != oldR - oldL) view.requestApplyInsets();
        });
    }

    static boolean launch(Activity activity, Intent intent) {
        try {
            activity.startActivity(intent);
            return true;
        } catch (ActivityNotFoundException | SecurityException unavailable) {
            Toast.makeText(activity, R.string.problem, Toast.LENGTH_LONG).show();
            return false;
        }
    }

    static Diagnostics.Receipt showReceipt(Activity activity, Diagnostics diagnostics) {
        Diagnostics.Receipt last = diagnostics.last();
        TextView receipt = activity.findViewById(R.id.receipt);
        TextView outcome = activity.findViewById(R.id.outcome);
        outcome.setVisibility(last == null ? View.GONE : View.VISIBLE);
        if (last == null) {
            receipt.setText(R.string.no_command);
        } else {
            receipt.setText(last.summary(activity));
            outcome.setText(last.outcome().label);
        }
        return last;
    }

    static void showReceiver(TextView label, Diagnostics.Receiver receiver) {
        label.setText(receiver.label());
        label.setTextColor(label.getContext().getColor(switch (receiver.status()) {
            case LIBREAI -> R.color.mint;
            case OTHER, NONE -> R.color.notice;
            case CHOOSER -> R.color.paper;
        }));
    }
}
