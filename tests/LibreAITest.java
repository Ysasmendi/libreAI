package dev.pulsavoz.bridge;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Application;
import android.app.KeyguardManager;
import android.app.role.RoleManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.content.res.XmlResourceParser;
import android.net.Uri;
import android.os.LocaleList;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.Display;
import android.view.View;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.TextView;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowAlertDialog;
import org.robolectric.shadows.ShadowApplication;
import org.robolectric.shadows.ShadowDisplay;
import org.robolectric.shadows.ShadowKeyguardManager;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.shadows.ShadowPackageManager;
import org.robolectric.shadows.ShadowPowerManager;
import org.robolectric.shadows.ShadowRoleManager;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import dev.pulsavoz.bridge.Destinations.Entry;
import dev.pulsavoz.bridge.Destinations.Mode;
import dev.pulsavoz.bridge.Destinations.Target;
import dev.pulsavoz.bridge.Diagnostics.Outcome;
import dev.pulsavoz.bridge.PickerActivity.Purpose;

import static org.junit.Assert.*;
import static org.robolectric.shadow.api.Shadow.extract;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {30, 33, 35, 36})
@LooperMode(LooperMode.Mode.PAUSED)
public class LibreAITest {
    private static final String APP = "dev.pulsavoz.bridge";
    private final ComponentName A = new ComponentName("test.first", "test.first.Assistant");
    private final ComponentName B = new ComponentName("test.second", "test.second.Choice");
    private final Target VOICE = new Target(Mode.VOICE, A);
    private final Target ASSIST = new Target(Mode.ASSIST, A);
    private final Target OTHER = new Target(Mode.ASSIST, B);
    private final Target LAUNCHER = new Target(Mode.APP, A);
    private final List<ActivityController<?>> active = new ArrayList<>();
    private Application app;
    private ShadowApplication shadow;
    private ShadowPackageManager packages;
    private Destinations destinations;
    private Routing routing;
    private Diagnostics diagnostics;

    @Before public void init() {
        app = RuntimeEnvironment.getApplication();
        shadow = extract(app);
        packages = extract(app.getPackageManager());
        destinations = new Destinations(app);
        routing = new Routing(app);
        diagnostics = new Diagnostics(app);
        app.getSharedPreferences("routing", 0).edit().clear().commit();
        diagnostics.clear();
        install(VOICE, "Ámbar", true, null);
        install(ASSIST, "Ámbar", true, null);
        install(LAUNCHER, "Ámbar", true, null);
        install(OTHER, "Norte", true, null);
    }

    @After public void cleanup() {
        AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
        if (dialog != null && dialog.isShowing()) dialog.dismiss();
        for (int i = active.size() - 1; i >= 0; i--) active.get(i).close();
        ShadowLooper.idleMainLooper();
    }

    private void install(Target target, String label, boolean exported, String permission) {
        ActivityInfo info = packages.addActivityIfNotPresent(target.component());
        info.exported = exported;
        info.permission = permission;
        info.enabled = true;
        info.nonLocalizedLabel = label;
        info.applicationInfo.enabled = true;
        info.applicationInfo.nonLocalizedLabel = label;
        packages.addOrUpdateActivity(info);
        IntentFilter filter = new IntentFilter(target.mode().action);
        filter.addCategory(target.mode() == Mode.APP ? Intent.CATEGORY_LAUNCHER : Intent.CATEGORY_DEFAULT);
        packages.addIntentFilterForActivity(target.component(), filter);
    }

    private <T extends Activity> ActivityController<T> create(Class<T> type, Intent intent) {
        ActivityController<T> controller = Robolectric.buildActivity(type, intent);
        active.add(controller);
        return controller;
    }

    private SetupActivity setup() {
        return create(SetupActivity.class, new Intent(Intent.ACTION_MAIN)).setup().get();
    }

    private RouteActivity route(Intent intent) {
        return create(RouteActivity.class, intent).create().get();
    }

    private Intent gesture() {
        route(Diagnostics.voiceCommand()).onWindowFocusChanged(true);
        return shadow.getNextStartedActivity();
    }

    private static void press(Activity activity, int id) {
        View view = activity.findViewById(id);
        assertEquals(View.VISIBLE, view.getVisibility());
        assertTrue(view.isEnabled() && view.isClickable());
        // RadioGroup listens for state changes, so performClick may return false.
        view.performClick();
        ShadowLooper.idleMainLooper();
    }

    private static void await(BooleanSupplier done) {
        int attempts = 2000;
        do {
            ShadowLooper.idleMainLooper();
            if (done.getAsBoolean()) return;
            java.util.concurrent.locks.LockSupport.parkNanos(1_000_000L);
        } while (--attempts > 0);
        fail("Picker data did not load");
    }

    private PickerActivity picker(Intent intent) {
        assertEquals(new ComponentName(app, PickerActivity.class), intent.getComponent());
        PickerActivity ui = create(PickerActivity.class, intent).setup().get();
        await(() -> entries(ui).getCount() > 0);
        return ui;
    }

    private PickerActivity picker(Purpose purpose) {
        return picker(PickerActivity.intent(app, purpose));
    }

    private static ListView entries(PickerActivity ui) {
        return ui.findViewById(R.id.entries);
    }

    private static int position(PickerActivity ui, Target target) {
        ListView list = entries(ui);
        for (int i = 0; i < list.getCount(); i++) {
            Entry item = (Entry) list.getItemAtPosition(i);
            if (item != null && target.equals(item.target())) return i;
        }
        throw new AssertionError("Entry missing: " + target.key());
    }

    private static void choose(PickerActivity ui, Target target) {
        ListView list = entries(ui);
        int index = position(ui, target);
        list.performItemClick(list.getAdapter().getView(index, null, list), index, index);
        ShadowLooper.idleMainLooper();
    }

    private static void confirm(int button) {
        AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
        assertNotNull(dialog);
        assertTrue(dialog.isShowing());
        dialog.getButton(button).performClick();
        ShadowLooper.idleMainLooper();
    }

    private static String text(Activity activity, int id) {
        return activity.<TextView>findViewById(id).getText().toString();
    }

    @Test @Config(qualifiers = "en-rUS")
    public void englishSetupAndVoiceTestUseEnglishLabels() {
        var ui = setup();
        assertEquals("Automatic", text(ui, R.id.automatic));
        assertEquals("Ask every time", text(ui, R.id.selector));
        assertEquals("Choose an app", text(ui, R.id.choose));
        assertEquals("Connection and settings", ui.findViewById(R.id.settings).getContentDescription());
        press(ui, R.id.test_command);
        var dialog = ShadowAlertDialog.getLatestAlertDialog();
        assertEquals("Continue", dialog.getButton(AlertDialog.BUTTON_POSITIVE).getText().toString());
        assertEquals("Cancel", dialog.getButton(AlertDialog.BUTTON_NEGATIVE).getText().toString());
    }

    @Test @Config(qualifiers = "es-rMX")
    public void regionalSpanishCoversFavoritesSearchAndAccessibility() {
        var ui = setup();
        assertEquals("Automático", text(ui, R.id.automatic));
        press(ui, R.id.selector);
        assertEquals("Elegir favoritos", text(ui, R.id.choose));
        assertEquals("Probar selector", ui.findViewById(R.id.try_selection).getContentDescription());
        var editor = picker(Purpose.FAVORITES);
        assertEquals("Buscar app o paquete", editor.<EditText>findViewById(R.id.search).getHint().toString());
        assertEquals("Guardar sin favoritos", text(editor, R.id.picker_action));
        choose(editor, ASSIST);
        assertEquals("Guardar 1 favorito", text(editor, R.id.picker_action));
        choose(editor, OTHER);
        assertEquals("Guardar 2 favoritos", text(editor, R.id.picker_action));
    }

    @Test @Config(qualifiers = "fr-rFR")
    public void unsupportedLanguageFallsBackToEnglish() {
        var ui = setup();
        assertEquals("Choose an app", text(ui, R.id.choose));
        assertEquals("None in the last 24 hours", text(ui, R.id.receipt));
        var editor = picker(Purpose.FAVORITES);
        choose(editor, VOICE);
        assertEquals("Save 1 favorite", text(editor, R.id.picker_action));
        choose(editor, OTHER);
        assertEquals("Save 2 favorites", text(editor, R.id.picker_action));
    }

    @Test @Config(qualifiers = "es-rES")
    public void changingLanguageKeepsRoutingAndTranslatesTheLastCommand() {
        routing.select(false, ASSIST);
        routing.select(true, OTHER);
        routing.setAsks(true);
        routing.setFavorites(Set.of(VOICE.key(), OTHER.key()));
        long receipt = diagnostics.receive(Intent.ACTION_VOICE_COMMAND);
        diagnostics.update(receipt, Outcome.REQUESTED);
        var home = create(SetupActivity.class, new Intent(Intent.ACTION_MAIN)).setup();
        assertEquals("2 favoritos", text(home.get(), R.id.target));
        assertEquals("Apertura solicitada", text(home.get(), R.id.outcome));
        RuntimeEnvironment.setQualifiers("en-rGB");
        home.recreate();
        assertEquals("2 favorites", text(home.get(), R.id.target));
        assertEquals("Launch requested", text(home.get(), R.id.outcome));
        assertTrue(text(home.get(), R.id.receipt).startsWith("Voice command · "));
        assertEquals(receipt, diagnostics.last().time());
        assertEquals(ASSIST.key(), routing.destination());
        assertEquals(OTHER.key(), routing.assistOverride());
        assertEquals(Set.of(VOICE.key(), OTHER.key()), routing.favorites());
        var quick = picker(gesture());
        assertEquals("Your favorites", text(quick, R.id.title));
        choose(quick, OTHER);
        assertEquals(B, shadow.getNextStartedActivity().getComponent());
    }

    @Test public void bilingualPhoneUsesTheFirstSupportedLanguage() {
        Configuration config = new Configuration();
        config.setLocales(LocaleList.forLanguageTags("es-ES,en-US"));
        assertEquals("Automático", app.createConfigurationContext(config).getString(R.string.automatic));
        config.setLocales(LocaleList.forLanguageTags("en-GB,es-ES"));
        assertEquals("Automatic", app.createConfigurationContext(config).getString(R.string.automatic));
        config.setLocales(LocaleList.forLanguageTags("fr-FR,es-MX"));
        assertEquals("Automático", app.createConfigurationContext(config).getString(R.string.automatic));
    }

    @Test public void packagedManifestOffersEnglishAndSpanishToAndroid() throws Exception {
        // Robolectric's legacy PackageParser drops localeConfig. Check the compiled APK directly.
        String android = "http://schemas.android.com/apk/res/android";
        int configId = 0;
        try (var manifest = app.getAssets().openXmlResourceParser("AndroidManifest.xml")) {
            while (manifest.next() != XmlResourceParser.END_DOCUMENT) {
                if (manifest.getEventType() == XmlResourceParser.START_TAG
                        && "application".equals(manifest.getName())) {
                    configId = manifest.getAttributeResourceValue(android, "localeConfig", 0);
                    break;
                }
            }
        }
        assertEquals(R.xml.locales_config, configId);
        var languages = new ArrayList<String>();
        try (var config = app.getResources().getXml(configId)) {
            while (config.next() != XmlResourceParser.END_DOCUMENT) {
                if (config.getEventType() != XmlResourceParser.START_TAG) continue;
                if (config.getDepth() == 1) {
                    assertEquals("locale-config", config.getName());
                } else {
                    assertEquals("locale", config.getName());
                    languages.add(config.getAttributeValue(android, "name"));
                }
            }
        }
        assertEquals(List.of("en", "es"), languages);
    }

    @Test public void identityAndFiltersRemainCompatible() throws Exception {
        assertEquals("LibreAI", app.getString(R.string.app_name));
        assertEquals(APP, app.getPackageName());
        var pm = app.getPackageManager();
        for (String action : List.of(Intent.ACTION_VOICE_COMMAND, Intent.ACTION_ASSIST)) {
            var receivers = pm.queryIntentActivities(new Intent(action), PackageManager.MATCH_DEFAULT_ONLY);
            assertTrue(receivers.stream().anyMatch(a -> a.activityInfo.name.equals(RouteActivity.class.getName())));
        }
        for (Class<?> type : List.of(PickerActivity.class, SettingsActivity.class)) {
            assertFalse(pm.getActivityInfo(new ComponentName(app, type), 0).exported);
        }
    }

    @Test public void legacySelectionAndAutomaticModeSurviveUpgrade() {
        app.getSharedPreferences("routing", Context.MODE_PRIVATE).edit()
                .putString("destination", "ASSIST|test.first/test.first.Assistant").apply();
        assertFalse(routing.asks());
        assertEquals(ASSIST, destinations.resolve(routing.destination()));
        assertEquals(A, gesture().getComponent());
    }

    @Test public void everyModeUsesItsOwnActionCategoryAndFlags() {
        for (Target target : List.of(ASSIST, VOICE, LAUNCHER)) {
            assertEquals(target, destinations.resolve(target.key()));
            assertEquals(target, destinations.describe(target.key()).target());
            Intent intent = target.intent();
            assertEquals(A, intent.getComponent());
            assertEquals(target.mode().action, intent.getAction());
            boolean appLaunch = target.mode() == Mode.APP;
            assertEquals(appLaunch, intent.hasCategory(Intent.CATEGORY_LAUNCHER));
            assertEquals(Intent.FLAG_ACTIVITY_NEW_TASK | (appLaunch ? 0 : Intent.FLAG_ACTIVITY_SINGLE_TOP),
                    intent.getFlags());
        }
    }

    @Test public void rejectsSelfPrivateProtectedAndSiblingPreview() {
        Target hidden = new Target(Mode.ASSIST, new ComponentName("test.pkg", "test.pkg.Hidden"));
        Target gated = new Target(Mode.VOICE, new ComponentName("test.pkg", "test.pkg.Gated"));
        Target preview = new Target(Mode.ASSIST, new ComponentName(APP + ".preview", RouteActivity.class.getName()));
        install(hidden, "Private", false, null);
        install(gated, "Protected", true, "android.permission.BIND_VOICE_INTERACTION");
        install(preview, "LibreAI", true, null);
        for (Target denied : List.of(hidden, gated, preview,
                new Target(Mode.VOICE, new ComponentName(app, RouteActivity.class)))) {
            assertNull(destinations.resolve(denied.key()));
            assertTrue(destinations.installed().stream().noneMatch(entry -> entry.target().equals(denied)));
        }
    }

    @Test public void malformedOldOrWrongKeysCannotOpenAnything() {
        assertNull(destinations.resolve(null));
        for (String broken : List.of("", "BAD|p/p.A", "VOICE|", "APP|/b", "VOICE|broken",
                "VOICE|test.first/.Assistant", "APP|test.first/test.first.Other",
                "VOICE|test.first/test.first.Assistant|inject")) {
            assertNull(broken, destinations.resolve(broken));
        }
    }

    @Test public void missingVoiceFilterDoesNotFallBackToLauncher() {
        packages.clearIntentFilterForActivity(A);
        install(LAUNCHER, "Ámbar", true, null);
        assertNull(destinations.resolve(VOICE.key()));
        assertNotNull(destinations.resolve(LAUNCHER.key()));
        assertEquals(1, destinations.installed().stream().filter(e -> A.equals(e.target().component())).count());
    }

    @Test public void refusesUnknownActionsWithoutLogging() {
        RouteActivity ui = route(new Intent(Intent.ACTION_VIEW));
        ui.onWindowFocusChanged(true);
        assertTrue(ui.isFinishing());
        assertNull(shadow.getNextStartedActivity());
        assertNull(diagnostics.last());
    }

    @Test public void forwardsAtMostOnceWithFocusAndNoCallerData() {
        routing.select(false, ASSIST);
        RouteActivity ui = route(Diagnostics.voiceCommand().putExtra("destination", OTHER.key())
                .setData(Uri.parse("content://example.invalid/data"))
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
        ui.onWindowFocusChanged(false);
        assertNull(shadow.getNextStartedActivity());
        ui.onWindowFocusChanged(true);
        ui.onWindowFocusChanged(true);
        Intent sent = shadow.getNextStartedActivity();
        assertEquals(A, sent.getComponent());
        assertEquals(Intent.ACTION_ASSIST, sent.getAction());
        assertNull(sent.getData());
        assertNull(sent.getExtras());
        assertEquals(0, sent.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION);
        assertNull(shadow.getNextStartedActivity());
        assertEquals(Outcome.REQUESTED, diagnostics.last().outcome());
        assertTrue(ui.isFinishing());
    }

    @Test public void noLaunchOnLateFocus() {
        routing.select(false, ASSIST);
        RouteActivity ui = route(Diagnostics.voiceCommand());
        ShadowLooper.idleMainLooper(120, TimeUnit.SECONDS);
        ui.onWindowFocusChanged(true);
        assertTrue(ui.isFinishing());
        assertNull(shadow.getNextStartedActivity());
        assertEquals(Outcome.EXPIRED, diagnostics.last().outcome());
    }

    @Test public void screenOffCannotDeferLaunchUntilWakeUp() {
        ShadowPowerManager power = extract(app.getSystemService(PowerManager.class));
        routing.select(false, VOICE);
        power.turnScreenOn(false);
        RouteActivity ui = route(Diagnostics.voiceCommand());
        power.turnScreenOn(true);
        ui.onWindowFocusChanged(true);
        assertNull(shadow.getNextStartedActivity());
        assertEquals(Outcome.LOCKED, diagnostics.last().outcome());
    }

    @Test public void keyguardBetweenReceiptAndFocusCancelsCommand() {
        ShadowKeyguardManager lock = extract(app.getSystemService(KeyguardManager.class));
        routing.setAsks(true);
        RouteActivity ui = route(Diagnostics.voiceCommand());
        lock.setKeyguardLocked(true);
        ui.onWindowFocusChanged(true);
        lock.setKeyguardLocked(false);
        ui.onWindowFocusChanged(true);
        assertEquals(Outcome.LOCKED, diagnostics.last().outcome());
        assertNull(shadow.getNextStartedActivity());
    }

    @Test public void wakingDisplayIsNotYetReadyForVoice() {
        routing.select(false, VOICE);
        ShadowDisplay display = extract(ShadowDisplay.getDefaultDisplay());
        display.setState(Display.STATE_DOZE);
        RouteActivity ui = route(Diagnostics.voiceCommand());
        display.setState(Display.STATE_ON);
        ui.onWindowFocusChanged(true);
        assertNull(shadow.getNextStartedActivity());
        assertEquals(Outcome.LOCKED, diagnostics.last().outcome());
        assertEquals(A, gesture().getComponent());
    }

    @Test public void switchingAtoBtoADoesNotAcquireGlobalRole() {
        ShadowRoleManager.addRoleHolder(RoleManager.ROLE_ASSISTANT, "test.system", android.os.Process.myUserHandle());
        for (Target target : List.of(ASSIST, OTHER, VOICE)) {
            routing.select(false, target);
            Intent launch = gesture();
            assertEquals(target.component(), launch.getComponent());
            assertEquals(target.mode().action, launch.getAction());
            assertFalse(app.getSystemService(RoleManager.class).isRoleHeld(RoleManager.ROLE_ASSISTANT));
        }
    }

    @Test public void separateAssistOverrideDoesNotAffectAirPods() {
        routing.select(false, VOICE);
        routing.select(true, OTHER);
        assertEquals(A, gesture().getComponent());
        route(new Intent(Intent.ACTION_ASSIST)).onWindowFocusChanged(true);
        assertEquals(B, shadow.getNextStartedActivity().getComponent());
        routing.setAsks(true);
        assertFalse(routing.plan(Intent.ACTION_ASSIST).ask());
        assertTrue(routing.plan(Intent.ACTION_VOICE_COMMAND).ask());
        routing.select(true, null);
        assertTrue(routing.plan(Intent.ACTION_ASSIST).ask());
    }

    @Test public void localRecordExpiresAndCanBeCleared() {
        long time = diagnostics.receive(Intent.ACTION_ASSIST);
        diagnostics.update(time, Outcome.REJECTED);
        diagnostics.update(time - 1, Outcome.REQUESTED);
        assertEquals(Outcome.REJECTED, diagnostics.last().outcome());
        diagnostics.clear();
        assertNull(diagnostics.last());
        diagnostics.receive(Intent.ACTION_VOICE_COMMAND);
        app.getSharedPreferences("last_command", 0).edit()
                .putLong("time", System.currentTimeMillis() - TimeUnit.HOURS.toMillis(25)).apply();
        assertNull(diagnostics.last());
        assertTrue(app.getSharedPreferences("last_command", 0).getAll().isEmpty());
    }

    @Test public void setupCanSaveTestAndRemoveAutomaticTarget() {
        SetupActivity ui = setup();
        press(ui, R.id.choose);
        PickerActivity choices = picker(shadow.getNextStartedActivity());
        choose(choices, ASSIST);
        confirm(AlertDialog.BUTTON_NEUTRAL);
        assertEquals(A, shadow.getNextStartedActivity().getComponent());
        assertTrue(routing.destination().isEmpty());
        confirm(AlertDialog.BUTTON_POSITIVE);
        assertEquals(ASSIST.key(), routing.destination());
        assertNull(shadow.getNextStartedActivity());
        assertTrue(choices.isFinishing());
        press(picker(Purpose.AUTO), R.id.picker_action);
        assertTrue(routing.destination().isEmpty());
    }

    @Test public void cancelLeavesPreviousChoiceUntouched() {
        routing.select(false, OTHER);
        PickerActivity ui = picker(Purpose.AUTO);
        choose(ui, ASSIST);
        confirm(AlertDialog.BUTTON_NEGATIVE);
        press(ui, R.id.close);
        assertEquals(OTHER.key(), routing.destination());
        assertNull(shadow.getNextStartedActivity());
    }

    @Test public void firstGestureSavesAndOpensOnce() {
        PickerActivity choices = picker(gesture());
        assertEquals(Outcome.CHOOSING, diagnostics.last().outcome());
        choose(choices, OTHER);
        confirm(AlertDialog.BUTTON_POSITIVE);
        assertEquals(OTHER.key(), routing.destination());
        assertEquals(B, shadow.getNextStartedActivity().getComponent());
        assertNull(shadow.getNextStartedActivity());
        assertEquals(Outcome.REQUESTED, diagnostics.last().outcome());
    }

    @Test public void missingDestinationKeepsKeyUntilReplacement() {
        routing.select(false, VOICE);
        packages.removeActivity(A);
        PickerActivity ui = picker(gesture());
        assertEquals(Outcome.MISSING, diagnostics.last().outcome());
        assertEquals(VOICE.key(), routing.destination());
        choose(ui, OTHER);
        confirm(AlertDialog.BUTTON_POSITIVE);
        assertEquals(OTHER.key(), routing.destination());
        assertEquals(B, shadow.getNextStartedActivity().getComponent());
    }

    @Test public void directTestAndAndroidTestAreDistinct() {
        routing.select(false, ASSIST);
        var ui = setup();
        press(ui, R.id.try_selection);
        assertEquals(A, shadow.getNextStartedActivity().getComponent());
        assertNull(diagnostics.last());
        press(ui, R.id.test_command);
        assertNull(shadow.getNextStartedActivity());
        confirm(AlertDialog.BUTTON_POSITIVE);
        Intent voice = shadow.getNextStartedActivity();
        assertNull(voice.getPackage());
        assertNull(voice.getComponent());
        assertEquals(Intent.ACTION_VOICE_COMMAND, voice.getAction());
        assertEquals(Intent.FLAG_ACTIVITY_NEW_TASK, voice.getFlags());
        assertNull(diagnostics.last());
    }

    @Test public void selectorOpensFavoriteInOneTapWithoutChangingDefault() {
        routing.select(false, ASSIST);
        SetupActivity ui = setup();
        press(ui, R.id.selector);
        assertTrue(routing.asks());
        press(ui, R.id.choose);
        PickerActivity editor = picker(shadow.getNextStartedActivity());
        choose(editor, OTHER);
        choose(editor, VOICE);
        press(editor, R.id.picker_action);
        assertEquals(Set.of(OTHER.key(), VOICE.key()), routing.favorites());
        PickerActivity quick = picker(gesture());
        assertEquals(2, entries(quick).getCount());
        choose(quick, OTHER);
        assertEquals(B, shadow.getNextStartedActivity().getComponent());
        assertEquals(Outcome.REQUESTED, diagnostics.last().outcome());
        assertEquals(ASSIST.key(), routing.destination());
        press(ui, R.id.automatic);
        assertFalse(routing.asks());
        assertEquals(A, gesture().getComponent());
    }

    @Test public void favoritesDraftCanBeDiscardedAndSavedEmpty() {
        routing.setFavorites(Set.of(OTHER.key()));
        PickerActivity first = picker(Purpose.FAVORITES);
        choose(first, VOICE);
        press(first, R.id.close);
        assertEquals(Set.of(OTHER.key()), routing.favorites());
        PickerActivity second = picker(Purpose.FAVORITES);
        choose(second, OTHER);
        press(second, R.id.picker_action);
        assertTrue(routing.favorites().isEmpty());
    }

    @Test public void favoritesCanExpandToAllAndFilterAccents() {
        routing.setFavorites(Set.of(OTHER.key()));
        PickerActivity ui = picker(Purpose.ASK);
        assertEquals(1, entries(ui).getCount());
        press(ui, R.id.picker_action);
        await(() -> entries(ui).getCount() > 1);
        EditText search = ui.findViewById(R.id.search);
        search.setText("Ambar");
        assertTrue(position(ui, VOICE) >= 0);
        search.setText("test.first");
        assertTrue(position(ui, ASSIST) >= 0);
        search.setText("ZZ-not-present");
        assertEquals(0, entries(ui).getCount());
        search.setText("");
        choose(ui, LAUNCHER);
        assertEquals(Intent.ACTION_MAIN, shadow.getNextStartedActivity().getAction());
        assertNull(diagnostics.last());
        assertEquals(Set.of(OTHER.key()), routing.favorites());
    }

    @Test public void deletedFavoritesFallBackToAllWithoutAutoLaunch() {
        routing.setFavorites(Set.of(OTHER.key()));
        routing.setAsks(true);
        packages.removeActivity(B);
        var ui = picker(gesture());
        assertTrue(position(ui, VOICE) >= 0);
        assertEquals(View.VISIBLE, ui.findViewById(R.id.search).getVisibility());
        assertNull(shadow.getNextStartedActivity());
    }

    @Test public void aRemovedDestinationCannotBeLaunchedFromStaleRows() {
        PickerActivity ui = picker(Purpose.ASK);
        packages.removeActivity(B);
        choose(ui, OTHER);
        assertNull(shadow.getNextStartedActivity());
        assertFalse(ui.isFinishing());
    }

    @Test public void identicalNamesShowDifferentComponentIdentifiers() {
        Target twin = new Target(Mode.ASSIST, new ComponentName("test.first", "test.first.Twin"));
        install(twin, "Ámbar", true, null);
        var ui = picker(Purpose.AUTO);
        var list = entries(ui);
        for (Target choice : List.of(twin, ASSIST)) {
            var row = list.getAdapter().getView(position(ui, choice), null, list);
            TextView detail = row.findViewById(R.id.component);
            assertEquals(View.VISIBLE, detail.getVisibility());
            assertEquals(choice.component().flattenToShortString(), detail.getText().toString());
        }
    }

    @Test public void settingsAllowClearingOnlyReceiptAndResettingOnlyOverride() {
        routing.select(false, ASSIST);
        routing.select(true, OTHER);
        diagnostics.receive(Intent.ACTION_VOICE_COMMAND);
        SettingsActivity ui = create(SettingsActivity.class, new Intent()).setup().get();
        press(ui, R.id.clear_log);
        assertNull(diagnostics.last());
        assertEquals(OTHER.key(), routing.assistOverride());
        press(ui, R.id.follow);
        assertTrue(routing.assistOverride().isEmpty());
        assertEquals(ASSIST.key(), routing.destination());
        press(ui, R.id.defaults);
        assertEquals(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS, shadow.getNextStartedActivity().getAction());
    }

    @Test public void setupSelectorPreviewNeverWritesAReceipt() {
        routing.setAsks(true);
        routing.setFavorites(Set.of(OTHER.key()));
        SetupActivity ui = setup();
        press(ui, R.id.try_selection);
        PickerActivity quick = picker(shadow.getNextStartedActivity());
        choose(quick, OTHER);
        assertEquals(B, shadow.getNextStartedActivity().getComponent());
        assertNull(diagnostics.last());
    }

    @Test public void backgroundingAGestureMenuCancelsIt() {
        routing.setAsks(true);
        var picker = create(PickerActivity.class, gesture()).setup();
        picker.pause().stop();
        assertTrue(picker.get().isFinishing());
        assertEquals(Outcome.CANCELLED, diagnostics.last().outcome());
        assertNull(shadow.getNextStartedActivity());
    }

    @Test public void noLaunchIfAPreviouslyPublicEntryBecomesProtected() {
        routing.select(false, ASSIST);
        install(ASSIST, "Ámbar", true, "android.permission.BIND_VOICE_INTERACTION");
        assertNull(destinations.resolve(ASSIST.key()));
        assertEquals(new ComponentName(app, PickerActivity.class), gesture().getComponent());
        assertEquals(Outcome.MISSING, diagnostics.last().outcome());
    }

    @Test public void partialFavoriteLossDoesNotReplaceOrLaunchTheRemainingChoice() {
        routing.setFavorites(Set.of(OTHER.key(), VOICE.key()));
        routing.setAsks(true);
        packages.removeActivity(B);
        PickerActivity ui = picker(gesture());
        assertEquals(1, entries(ui).getCount());
        assertNull(shadow.getNextStartedActivity());
        choose(ui, VOICE);
        assertEquals(A, shadow.getNextStartedActivity().getComponent());
        assertTrue(routing.asks());
    }

    @Test public void cancellingAPickerDoesNotEraseARealFailure() {
        routing.setAsks(true);
        PickerActivity first = picker(gesture());
        press(first, R.id.close);
        assertEquals(Outcome.CANCELLED, diagnostics.last().outcome());
        PickerActivity second = picker(gesture());
        packages.removeActivity(B);
        choose(second, OTHER);
        press(second, R.id.close);
        assertEquals(Outcome.MISSING, diagnostics.last().outcome());
        assertNull(shadow.getNextStartedActivity());
    }

    @Test public void assistRecoveryCannotReplaceTheAutomaticDestination() {
        routing.select(false, ASSIST);
        routing.select(true, OTHER);
        packages.removeActivity(B);
        route(new Intent(Intent.ACTION_ASSIST)).onWindowFocusChanged(true);
        PickerActivity ui = picker(shadow.getNextStartedActivity());
        choose(ui, VOICE);
        confirm(AlertDialog.BUTTON_POSITIVE);
        assertEquals(Intent.ACTION_VOICE_COMMAND, shadow.getNextStartedActivity().getAction());
        assertEquals(VOICE.key(), routing.assistOverride());
        assertEquals(ASSIST.key(), routing.destination());
        assertEquals(Intent.ACTION_ASSIST, gesture().getAction());
    }

    @Test public void favoriteDraftAndQuerySurviveRotation() {
        ActivityController<PickerActivity> controller = create(PickerActivity.class,
                PickerActivity.intent(app, Purpose.FAVORITES)).setup();
        PickerActivity editor = controller.get();
        await(() -> entries(editor).getCount() > 0);
        EditText search = editor.findViewById(R.id.search);
        search.setText("norte");
        choose(editor, OTHER);
        controller.recreate();
        PickerActivity restored = controller.get();
        await(() -> entries(restored).getCount() > 0);
        EditText restoredSearch = restored.findViewById(R.id.search);
        assertEquals("norte", restoredSearch.getText().toString());
        assertTrue(routing.favorites().isEmpty());
        press(restored, R.id.picker_action);
        assertEquals(Set.of(OTHER.key()), routing.favorites());
    }

    @Test public void rotationAfterRoutingCannotStartTwice() {
        routing.select(false, ASSIST);
        Intent incoming = Diagnostics.voiceCommand();
        RouteActivity ui = route(incoming);
        ui.onWindowFocusChanged(true);
        assertEquals(A, shadow.getNextStartedActivity().getComponent());
        var saved = new android.os.Bundle();
        ui.onSaveInstanceState(saved);
        RouteActivity recreated = create(RouteActivity.class, incoming).create(saved).get();
        recreated.onWindowFocusChanged(true);
        assertTrue(recreated.isFinishing());
        assertNull(shadow.getNextStartedActivity());
    }

    @Test public void commandWithoutAnAutomaticChoiceCanStartSystemTest() {
        SetupActivity ui = setup();
        press(ui, R.id.test_command);
        confirm(AlertDialog.BUTTON_POSITIVE);
        Intent sent = shadow.getNextStartedActivity();
        assertNull(sent.getComponent());
        assertEquals(Intent.ACTION_VOICE_COMMAND, sent.getAction());
        assertTrue(routing.destination().isEmpty());
    }

    @Test public void onlyVoiceReceiverIsPredictedWithoutClaimingReceipt() {
        packages.clearIntentFilterForActivity(A);
        var receiver = diagnostics.receiver();
        assertEquals(Diagnostics.Status.LIBREAI, receiver.status());
        assertEquals("LibreAI", receiver.label());
        assertNull(diagnostics.last());
    }

    @Test public void diagnosticsShowAnotherReceiverWithItsOwnSettings() {
        packages.clearIntentFilterForActivity(new ComponentName(app, RouteActivity.class));
        var receiver = diagnostics.receiver();
        assertEquals(Diagnostics.Status.OTHER, receiver.status());
        assertEquals(A.getPackageName(), receiver.packageName());
        SettingsActivity ui = create(SettingsActivity.class, new Intent()).setup().get();
        press(ui, R.id.current_app);
        var intent = shadow.getNextStartedActivity();
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, intent.getAction());
        assertEquals("package:" + A.getPackageName(), intent.getDataString());
    }

    @Test public void missingReceiverIsNotReportedAsAnAndroidPicker() {
        packages.clearIntentFilterForActivity(new ComponentName(app, RouteActivity.class));
        packages.clearIntentFilterForActivity(A);
        assertEquals(Diagnostics.Status.NONE, diagnostics.receiver().status());
    }
}
