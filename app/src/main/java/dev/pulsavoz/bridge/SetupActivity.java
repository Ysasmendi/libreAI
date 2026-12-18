package dev.pulsavoz.bridge;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.role.RoleManager;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;

public final class SetupActivity extends Activity {
    static final String EXTRA_PICK = "pick_destination";

    private static final int PAPER = Color.rgb(232, 247, 243);
    private static final int MINT = Color.rgb(184, 243, 222);
    private static final int MUTED = Color.rgb(165, 190, 185);
    private static final int SURFACE = Color.rgb(29, 48, 48);
    private static final int INK = Color.rgb(16, 26, 28);

    private Destinations destinations;
    private LinearLayout content;

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        destinations = new Destinations(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        render();
        openPickerIfRequested();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
    }

    private void openPickerIfRequested() {
        if (getIntent().getBooleanExtra(EXTRA_PICK, false)) {
            getIntent().removeExtra(EXTRA_PICK);
            choose();
        }
    }

    private void render() {
        List<Destinations.Destination> installed = destinations.installed();
        Destinations.Destination selected = destinations.selected(installed);
        RoleManager roles = getSystemService(RoleManager.class);
        boolean supportsRole = roles != null && roles.isRoleAvailable(RoleManager.ROLE_ASSISTANT);
        boolean holdsRole = supportsRole && roles.isRoleHeld(RoleManager.ROLE_ASSISTANT);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(INK);
        scroll.setOnApplyWindowInsetsListener((view, insets) -> {
            var bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(24), dp(28), dp(24), dp(20));
        scroll.addView(content);
        setContentView(scroll);

        heading("PulsaVoz", 36, 0);
        paragraph(content, "Elige qué abrir al mantener pulsado tu AirPod.", MUTED, 16, 5);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(17), dp(15), dp(17), dp(16));
        GradientDrawable background = new GradientDrawable();
        background.setColor(SURFACE);
        background.setCornerRadius(dp(20));
        card.setBackground(background);
        add(content, card, 24);

        paragraph(card, "Destino del gesto", MINT, 14, 0);
        paragraph(card, selected == null ? "Elige una app" : selected.displayName(), PAPER, 24, 6);
        if (selected != null) {
            paragraph(card, selected.mode().label, MUTED, 15, 3);
        }
        button(card, selected == null ? "Elegir destino" : "Cambiar destino", true, 12, this::choose);
        if (selected != null) button(card, "Probar destino", false, 5, () -> test(selected));

        heading("Conectar con LibrePods", 23, 24);
        paragraph(content, "En LibrePods, asigna Asistente digital a la pulsación larga.",
                MUTED, 15, 6);
        button(content, "Abrir selector de voz", false, 9, this::connect);
        if (supportsRole && !holdsRole) {
            button(content, "Usar como asistente de Android", false, 5,
                    this::openAssistantSettings);
        } else if (holdsRole) {
            paragraph(content, "PulsaVoz es tu asistente de Android.", MINT, 14, 9);
        }
        button(content, "Ayuda de conexión", false, 5, this::help);
    }

    private void choose() {
        List<Destinations.Destination> installed = destinations.installed();
        if (installed.isEmpty()) {
            message("No hay apps disponibles para abrir.");
            return;
        }
        Destinations.Destination selected = destinations.selected(installed);
        CharSequence[] labels = new CharSequence[installed.size()];
        for (int index = 0; index < installed.size(); index++) {
            var entry = installed.get(index);
            labels[index] = entry.displayName() + "\n" + entry.mode().label;
        }
        new AlertDialog.Builder(this).setTitle("Elegir destino")
                .setSingleChoiceItems(labels, installed.indexOf(selected), (dialog, index) -> {
                    destinations.select(installed.get(index));
                    dialog.dismiss();
                    render();
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private void connect() {
        if (destinations.selected(destinations.installed()) == null) {
            choose();
            return;
        }
        new AlertDialog.Builder(this).setTitle("Vincular la pulsación larga")
                .setMessage("En el selector de Android, elige PulsaVoz y toca Siempre si aparece. "
                        + "Si se abre directamente otro asistente, consulta la ayuda de conexión.")
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Continuar", (dialog, which) ->
                        tryStart(new Intent(Intent.ACTION_VOICE_COMMAND)))
                .show();
    }

    private void help() {
        Intent voiceCommand = new Intent(Intent.ACTION_VOICE_COMMAND);
        PackageManager manager = getPackageManager();
        ResolveInfo resolved = manager.resolveActivity(voiceCommand, PackageManager.MATCH_DEFAULT_ONLY);
        ComponentName current = resolved == null || resolved.activityInfo == null ? null
                : new ComponentName(resolved.activityInfo.packageName, resolved.activityInfo.name);
        boolean hasOtherDefault = current != null && !getPackageName().equals(current.getPackageName())
                && manager.queryIntentActivities(voiceCommand, PackageManager.MATCH_DEFAULT_ONLY)
                .stream().anyMatch(activity -> current.getPackageName().equals(activity.activityInfo.packageName)
                        && current.getClassName().equals(activity.activityInfo.name));

        AlertDialog.Builder help = new AlertDialog.Builder(this).setTitle("Ayuda de conexión")
                .setMessage("Prueba la pulsación larga con el teléfono desbloqueado. Si Android abre "
                        + "otro asistente, borra sus preferencias de apertura en Ajustes y vuelve a "
                        + "abrir el selector de voz. El botón de asistente de Android cambia también "
                        + "el asistente de los gestos del sistema. Algunas apps solo ofrecen «Abrir app».")
                .setNegativeButton("Cerrar", null)
                .setNeutralButton("Apps predeterminadas", (dialog, which) ->
                        tryStart(new Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)));
        if (hasOtherDefault) {
            help.setPositiveButton("Ajustes de la app actual", (dialog, which) ->
                    tryStart(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.fromParts("package", current.getPackageName(), null))));
        }
        help.show();
    }

    private void openAssistantSettings() {
        try {
            startActivity(new Intent(Settings.ACTION_VOICE_INPUT_SETTINGS));
        } catch (ActivityNotFoundException | SecurityException ignored) {
            tryStart(new Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS));
        }
    }

    private void test(Destinations.Destination selected) {
        tryStart(selected.intent());
    }

    private void tryStart(Intent intent) {
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException | SecurityException ignored) {
            message("Android no pudo abrir esa opción.");
        }
    }

    private void message(String text) {
        Toast.makeText(this, text, Toast.LENGTH_LONG).show();
    }

    private void heading(String text, int size, int margin) {
        TextView heading = paragraph(content, text, PAPER, size, margin);
        heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        heading.setAccessibilityHeading(true);
    }

    private TextView paragraph(LinearLayout parent, String text, int color, int size, int margin) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextColor(color);
        view.setTextSize(size);
        add(parent, view, margin);
        return view;
    }

    private void button(LinearLayout parent, String text, boolean primary, int margin, Runnable action) {
        Button button = new Button(this);
        button.setText(text);
        button.setAllCaps(false);
        button.setTextColor(primary ? INK : PAPER);
        button.setBackgroundTintList(ColorStateList.valueOf(primary ? MINT : SURFACE));
        button.setOnClickListener(view -> action.run());
        add(parent, button, margin);
    }

    private void add(LinearLayout parent, View view, int margin) {
        var params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(margin);
        parent.addView(view, params);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
