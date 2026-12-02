package com.google.android.settings.simplemode;

import android.app.Activity;
import android.app.WallpaperManager;
import android.app.settings.SettingsEnums;
import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.om.IOverlayManager;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.database.Cursor;
import android.net.Uri;
import android.os.RemoteException;
import android.os.ServiceManager;
import android.os.SystemProperties;
import android.os.Trace;
import android.os.UserHandle;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.Log;
import android.view.IWindowManager;
import android.view.WindowManagerGlobal;
import android.view.WindowManagerPolicyConstants;
import android.window.ConfigurationChangeSetting;

import androidx.datastore.preferences.core.MutablePreferences;
import androidx.datastore.preferences.core.Preferences;
import androidx.datastore.preferences.core.PreferencesKeys;
import androidx.datastore.preferences.rxjava2.RxPreferenceDataStoreBuilder;
import androidx.datastore.rxjava2.RxDataStore;

import com.android.settings.R;
import com.android.settings.overlay.FeatureFactory;
import com.android.settingslib.display.DisplayDensityUtils;

import com.google.common.base.Strings;
import com.google.common.collect.ImmutableList;

import io.reactivex.Single;

import java.io.IOException;
import java.time.Duration;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

public abstract class SimpleModeUtils {
    private static final String TAG = "SimpleModeUtils";
    private static final String SETTING_SIMPLE_VIEW_ENABLED = "matcha_enable";
    private static final String SETTING_LAUNCHER_LAYOUT_PROVIDER = "launcher3.layout.provider";
    private static final String SIMPLE_VIEW_LAUNCHER_AUTHORITY =
            "com.android.settings.matcha.accessibilityappearanceprovider";
    private static final String DATA_STORE_FEATURE_TOGGLE =
            "simple_mode_data_store_data_for_feature_toggle";
    private static final String DATA_STORE_BACKUP_RESTORE =
            "simple_mode_data_store_data_for_backup_restore";
    // Launcher3 names its grid provider in this Home activity meta-data
    private static final String GRID_CONTROL_METADATA = "com.android.launcher3.grid.control";
    private static final String DEFAULT_GRID_CONTROL_AUTHORITY =
            "com.google.android.apps.nexuslauncher.grid_control";
    private static final Executor sExecutor = createExecutor();
    private static final Object sDataStoreLock = new Object();
    private static final Map<String, RxDataStore<Preferences>> sDataStores = new HashMap<>();
    private static final ImmutableList<String> ONE_GRID_OPTION =
            ImmutableList.of("small", "medium", "large", "xl");
    protected static final Preferences.Key<Integer> KEY_USER_DISPLAY_SIZE =
            PreferencesKeys.intKey("user_display_size");
    protected static final Preferences.Key<Float> KEY_USER_FONT_SIZE =
            PreferencesKeys.floatKey("user_font_size");
    protected static final Preferences.Key<String> KEY_USER_NAVIGATION_MODE =
            PreferencesKeys.stringKey("user_navigation_mode");
    protected static final Preferences.Key<Integer> KEY_USER_NAVIGATION_MODE_CONFIG =
            PreferencesKeys.intKey("user_navigation_mode_config");
    protected static final Preferences.Key<Integer> KEY_USER_TOUCH_TIME =
            PreferencesKeys.intKey("user_touch_time");
    protected static final Preferences.Key<String> KEY_USER_GRID_OPTION =
            PreferencesKeys.stringKey("user_grid_option");
    protected static final Preferences.Key<String> KEY_PREVIOUS_DEVICE_SETTINGS =
            PreferencesKeys.stringKey("previous_device_settings");
    protected static final Preferences.Key<Long> KEY_INIT_TIME =
            PreferencesKeys.longKey("init_time");
    private static final Preferences.Key<String> KEY_DEVICE_LAUNCHER_AUTHORITY =
            PreferencesKeys.stringKey("device_launcher_authority");
    private static final long FIVE_MINUTES = Duration.ofMinutes(5).getSeconds();
    private static final long ONE_HOUR = Duration.ofHours(1).getSeconds();
    private static final long ONE_DAY = Duration.ofDays(1).getSeconds();
    private static final long ONE_WEEK = Duration.ofDays(7).getSeconds();

    private static Executor createExecutor() {
        ThreadPoolExecutor executor =
                new ThreadPoolExecutor(
                        /* corePoolSize= */ 1,
                        /* maximumPoolSize= */ 1,
                        /* keepAliveTime= */ 30L,
                        TimeUnit.SECONDS,
                        new LinkedBlockingQueue<>(),
                        runnable -> {
                            Thread thread = new Thread(runnable, "SimpleModeUtils");
                            thread.setDaemon(true);
                            return thread;
                        });
        executor.allowCoreThreadTimeOut(true);
        return executor;
    }

    protected static RxDataStore<Preferences> getDataStore(Context context, String name) {
        synchronized (sDataStoreLock) {
            RxDataStore<Preferences> store = sDataStores.get(name);
            if (store == null) {
                store =
                        new RxPreferenceDataStoreBuilder(context.getApplicationContext(), name)
                                .build();
                sDataStores.put(name, store);
            }
            return store;
        }
    }

    protected static RxDataStore<Preferences> getFeatureToggleDataStore(Context context) {
        return getDataStore(context, DATA_STORE_FEATURE_TOGGLE);
    }

    protected static RxDataStore<Preferences> getBackupRestoreDataStore(Context context) {
        return getDataStore(context, DATA_STORE_BACKUP_RESTORE);
    }

    private static int getSimpleViewDisplaySizeIndex() {
        return 2;
    }

    private static int getSimpleViewNavigationModeConfig() {
        return WindowManagerPolicyConstants.NAV_BAR_MODE_3BUTTON;
    }

    private static boolean isFoldable(Context context) {
        return context.getResources()
                        .getIntArray(com.android.internal.R.array.config_foldedDeviceStates)
                        .length
                > 0;
    }

    private static boolean isTablet() {
        return Arrays.asList(SystemProperties.get("ro.build.characteristics").split(","))
                .contains("tablet");
    }

    private static boolean isDesktop() {
        return Arrays.asList(SystemProperties.get("ro.build.characteristics").split(","))
                .contains("desktop");
    }

    protected static int getNavigationModeConfig(Context context) {
        return context.getResources()
                .getInteger(com.android.internal.R.integer.config_navBarInteractionMode);
    }

    protected static String getNavigationMode(Context context) {
        if (getNavigationModeConfig(context) == WindowManagerPolicyConstants.NAV_BAR_MODE_3BUTTON) {
            return WindowManagerPolicyConstants.NAV_BAR_MODE_3BUTTON_OVERLAY;
        }
        return WindowManagerPolicyConstants.NAV_BAR_MODE_GESTURAL_OVERLAY;
    }

    protected static float getDefaultFontSize(Context context) {
        String[] fontSizeArray =
                context.getResources()
                        .getStringArray(com.android.settingslib.R.array.entryvalues_font_size);
        return fontSizeArray.length > 1 ? Float.parseFloat(fontSizeArray[1]) : 1.0f;
    }

    protected static int getDefaultTouchTime(Context context) {
        int[] touchTimeArray =
                context.getResources().getIntArray(R.array.long_press_timeout_selector_int_values);
        return touchTimeArray.length > 0 ? touchTimeArray[0] : 400;
    }

    protected static int getDefaultDisplaySizeIndex(Context context) {
        return new DisplayDensityUtils(context).getCurrentIndex();
    }

    private static String getGridControlAuthority(ActivityInfo activityInfo) {
        if (activityInfo == null || activityInfo.metaData == null) {
            return null;
        }
        String authority = activityInfo.metaData.getString(GRID_CONTROL_METADATA);
        return TextUtils.isEmpty(authority) ? null : authority;
    }

    // The Home app's grid provider; during setup, the first built-in launcher's
    private static String getGridControlAuthority(Context context) {
        PackageManager packageManager = context.getPackageManager();
        Intent homeIntent = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
        ResolveInfo home =
                packageManager.resolveActivity(
                        homeIntent,
                        PackageManager.MATCH_DEFAULT_ONLY | PackageManager.GET_META_DATA);
        String authority = home != null ? getGridControlAuthority(home.activityInfo) : null;
        if (authority != null) {
            return authority;
        }
        for (ResolveInfo info :
                packageManager.queryIntentActivities(
                        homeIntent,
                        PackageManager.MATCH_DEFAULT_ONLY
                                | PackageManager.MATCH_SYSTEM_ONLY
                                | PackageManager.GET_META_DATA)) {
            authority = getGridControlAuthority(info.activityInfo);
            if (authority != null) {
                return authority;
            }
        }
        return DEFAULT_GRID_CONTROL_AUTHORITY;
    }

    private static Uri getUriForGridOption(Context context, String path) {
        return new Uri.Builder()
                .scheme("content")
                .authority(getGridControlAuthority(context))
                .appendPath(path)
                .build();
    }

    private static String getSimpleViewGridOption() {
        return "medium";
    }

    private static String getSimpleViewNavigationMode() {
        return WindowManagerPolicyConstants.NAV_BAR_MODE_3BUTTON_OVERLAY;
    }

    private static float getSimpleViewFontSize(Context context) {
        return Float.parseFloat(
                context.getResources()
                        .getStringArray(com.android.settingslib.R.array.entryvalues_font_size)[2]);
    }

    private static int getSimpleViewTouchTime(Context context) {
        int[] touchTimeArray =
                context.getResources().getIntArray(R.array.long_press_timeout_selector_int_values);
        return touchTimeArray.length > 1 ? touchTimeArray[1] : 1000;
    }

    private static Uri getUriForSetDefaultGrid(Context context) {
        return getUriForGridOption(context, "default_grid");
    }

    protected static void setFeatureToggleStatus(Context context, int status) {
        Settings.Secure.putInt(context.getContentResolver(), SETTING_SIMPLE_VIEW_ENABLED, status);
    }

    protected static String getGridOption(Context context) {
        String gridOption = "small";
        try (Cursor cursor =
                context.getContentResolver()
                        .query(
                                getUriForGridOption(context, "list_options"),
                                null,
                                null,
                                null,
                                null)) {
            if (cursor == null) {
                return gridOption;
            }
            int nameIndex = cursor.getColumnIndex("name");
            int defaultIndex = cursor.getColumnIndex("is_default");
            if (nameIndex < 0 || defaultIndex < 0) {
                return gridOption;
            }
            while (cursor.moveToNext()) {
                String name = cursor.getString(nameIndex);
                if (Boolean.parseBoolean(cursor.getString(defaultIndex)) && name != null) {
                    gridOption = name;
                    break;
                }
            }
            return gridOption;
        } catch (Exception e) {
            Log.e(TAG, "Failed to get list options", e);
            return "small";
        }
    }

    private static ContentValues getGridOptionContentValue(String gridOption) {
        ContentValues contentValues = new ContentValues();
        contentValues.put("name", gridOption);
        contentValues.put("enable_apply_button", Boolean.FALSE);
        return contentValues;
    }

    protected static void setSimpleViewConfigsWithoutGridSize(Context context) {
        setupAccessibilityAppearance(
                context,
                getSimpleViewDisplaySizeIndex(),
                getSimpleViewFontSize(context),
                null,
                -1,
                getSimpleViewTouchTime(context),
                null);
    }

    private static void setSimpleViewConfigs(Context context) {
        setupAccessibilityAppearance(
                context,
                getSimpleViewDisplaySizeIndex(),
                getSimpleViewFontSize(context),
                getSimpleViewNavigationMode(),
                getSimpleViewNavigationModeConfig(),
                getSimpleViewTouchTime(context),
                getSimpleViewGridOption());
    }

    protected static String getDataForFeatureToggle(Context context) {
        Preferences preferences = null;
        try {
            preferences = getFeatureToggleDataStore(context).data().blockingFirst();
        } catch (RuntimeException e) {
            Log.w(TAG, "Failed to read feature toggle DataStore; using defaults", e);
        }
        Integer storedDisplaySize =
                preferences != null ? preferences.get(KEY_USER_DISPLAY_SIZE) : null;
        Float storedFontSize = preferences != null ? preferences.get(KEY_USER_FONT_SIZE) : null;
        String storedNavMode =
                preferences != null ? preferences.get(KEY_USER_NAVIGATION_MODE) : null;
        Integer storedNavModeConfig =
                preferences != null ? preferences.get(KEY_USER_NAVIGATION_MODE_CONFIG) : null;
        Integer storedTouchTime =
                preferences != null ? preferences.get(KEY_USER_TOUCH_TIME) : null;
        String storedGridOption =
                preferences != null ? preferences.get(KEY_USER_GRID_OPTION) : null;
        Long storedInitTime = preferences != null ? preferences.get(KEY_INIT_TIME) : null;

        int displaySize =
                storedDisplaySize != null
                        ? storedDisplaySize
                        : getDefaultDisplaySizeIndex(context);
        float fontSize = storedFontSize != null ? storedFontSize : getDefaultFontSize(context);
        String navMode = storedNavMode != null ? storedNavMode : getNavigationMode(context);
        int navModeConfig =
                storedNavModeConfig != null
                        ? storedNavModeConfig
                        : getNavigationModeConfig(context);
        int touchTime = storedTouchTime != null ? storedTouchTime : getDefaultTouchTime(context);
        String gridOption = storedGridOption != null ? storedGridOption : getGridOption(context);
        long initTime = storedInitTime != null ? storedInitTime : 0L;

        return String.valueOf(displaySize)
                + ","
                + String.valueOf(fontSize)
                + ","
                + navMode
                + ","
                + String.valueOf(navModeConfig)
                + ","
                + String.valueOf(touchTime)
                + ","
                + gridOption
                + ","
                + String.valueOf(initTime);
    }

    private static void restoreUserConfigs(Context context, String[] configs) {
        if (configs == null || configs.length < 6) {
            Log.w(TAG, "Skipping restoreUserConfigs: incomplete backup data");
            return;
        }
        try {
            setupAccessibilityAppearance(
                    context,
                    Integer.parseInt(configs[0]),
                    Float.parseFloat(configs[1]),
                    configs[2],
                    Integer.parseInt(configs[3]),
                    Integer.parseInt(configs[4]),
                    configs[5]);
        } catch (NumberFormatException e) {
            Log.w(TAG, "Skipping restoreUserConfigs: malformed backup data", e);
        }
    }

    private static void backupDeviceLauncherAuthority(Context context, String authority) {
        try {
            getFeatureToggleDataStore(context)
                    .updateDataAsync(
                            preferences -> {
                                MutablePreferences mutablePreferences =
                                        preferences.toMutablePreferences();
                                if (authority == null) {
                                    mutablePreferences.remove(KEY_DEVICE_LAUNCHER_AUTHORITY);
                                } else {
                                    mutablePreferences.set(
                                            KEY_DEVICE_LAUNCHER_AUTHORITY, authority);
                                }
                                return Single.just(mutablePreferences);
                            })
                    .blockingGet();
        } catch (RuntimeException e) {
            Log.w(TAG, "Failed to backup launcher authority", e);
        }
    }

    private static void backupUserConfigs(Context context) {
        DisplayDensityUtils displayDensityUtils = new DisplayDensityUtils(context);
        ContentResolver contentResolver = context.getContentResolver();
        final int displaySize = displayDensityUtils.getCurrentIndex();
        final float fontSize =
                Settings.System.getFloat(
                        contentResolver,
                        Settings.System.FONT_SCALE,
                        getDefaultFontSize(context));
        final String navMode = getNavigationMode(context);
        final int navModeConfig = getNavigationModeConfig(context);
        final int touchTime =
                Settings.Secure.getInt(
                        contentResolver,
                        Settings.Secure.LONG_PRESS_TIMEOUT,
                        getDefaultTouchTime(context));
        final String gridOption = getGridOption(context);
        final long initTime = System.currentTimeMillis();
        try {
            getFeatureToggleDataStore(context)
                    .updateDataAsync(
                            preferences -> {
                                MutablePreferences mutablePreferences =
                                        preferences.toMutablePreferences();
                                mutablePreferences.set(
                                        KEY_USER_DISPLAY_SIZE, Integer.valueOf(displaySize));
                                mutablePreferences.set(
                                        KEY_USER_FONT_SIZE, Float.valueOf(fontSize));
                                mutablePreferences.set(KEY_USER_NAVIGATION_MODE, navMode);
                                mutablePreferences.set(
                                        KEY_USER_NAVIGATION_MODE_CONFIG,
                                        Integer.valueOf(navModeConfig));
                                mutablePreferences.set(
                                        KEY_USER_TOUCH_TIME, Integer.valueOf(touchTime));
                                mutablePreferences.set(KEY_USER_GRID_OPTION, gridOption);
                                mutablePreferences.set(KEY_INIT_TIME, Long.valueOf(initTime));
                                return Single.just(mutablePreferences);
                            })
                    .blockingGet();
        } catch (RuntimeException e) {
            Log.w(TAG, "Failed to backup user configs", e);
        }
    }

    protected static boolean isSupportedDevice(Context context) {
        return !isFoldable(context) && !isTablet() && !isDesktop();
    }

    protected static void enableSimpleView(final Context context, final boolean isFromSuw) {
        final Context appContext = context.getApplicationContext();
        setFeatureToggleStatus(appContext, 1);
        sExecutor.execute(
                () -> {
                    Trace.beginSection("enableSimpleView");
                    try {
                        backupUserConfigs(appContext);
                        setSimpleViewConfigs(appContext);
                        if (isFromSuw) {
                            setComponentsStatusForSuw(appContext, false);
                            String authority =
                                    Settings.Secure.getString(
                                            appContext.getContentResolver(),
                                            SETTING_LAUNCHER_LAYOUT_PROVIDER);
                            if (!SIMPLE_VIEW_LAUNCHER_AUTHORITY.equals(authority)) {
                                backupDeviceLauncherAuthority(appContext, authority);
                            }
                            setLauncherLayout(appContext, SIMPLE_VIEW_LAUNCHER_AUTHORITY);
                        }
                    } finally {
                        Trace.endSection();
                    }
                    Log.d(TAG, "enableSimpleViewFromSetupWizard:" + isFromSuw);
                    FeatureFactory.getFeatureFactory()
                            .getMetricsFeatureProvider()
                            .action(
                                    appContext,
                                    isFromSuw
                                            ? SettingsEnums.ACTION_EASY_MODE_CHANGED_VIA_SETUPWIZARD
                                            : SettingsEnums.ACTION_EASY_MODE_CHANGED,
                                    0);
                });
    }

    protected static void disableSimpleView(final Context context, final boolean isFromSuw) {
        final Context appContext = context.getApplicationContext();
        setFeatureToggleStatus(appContext, 0);
        sExecutor.execute(
                () -> {
                    long initTime = 0L;
                    Trace.beginSection("disableSimpleView");
                    try {
                        String[] configs = getDataForFeatureToggle(appContext).split(",");
                        restoreUserConfigs(appContext, configs);
                        if (configs.length >= 7) {
                            try {
                                initTime = Long.parseLong(configs[6]);
                            } catch (NumberFormatException e) {
                                Log.w(TAG, "Malformed initTime in feature toggle backup", e);
                            }
                        }
                        if (isFromSuw) {
                            setComponentsStatusForSuw(appContext, true);
                            String authority =
                                    Settings.Secure.getString(
                                            appContext.getContentResolver(),
                                            SETTING_LAUNCHER_LAYOUT_PROVIDER);
                            String launcherAuthority = null;
                            try {
                                launcherAuthority =
                                        getFeatureToggleDataStore(appContext)
                                                .data()
                                                .blockingFirst()
                                                .get(KEY_DEVICE_LAUNCHER_AUTHORITY);
                            } catch (RuntimeException e) {
                                Log.w(TAG, "Failed to read launcher authority", e);
                            }
                            if (SIMPLE_VIEW_LAUNCHER_AUTHORITY.equals(authority)) {
                                setLauncherLayout(appContext, launcherAuthority);
                            }
                        }
                    } finally {
                        Trace.endSection();
                    }
                    Log.d(TAG, "disableSimpleViewFromSetupWizard:" + isFromSuw);
                    FeatureFactory.getFeatureFactory()
                            .getMetricsFeatureProvider()
                            .action(
                                    appContext,
                                    isFromSuw
                                            ? SettingsEnums.ACTION_EASY_MODE_CHANGED_VIA_SETUPWIZARD
                                            : SettingsEnums.ACTION_EASY_MODE_CHANGED,
                                    isFromSuw ? 1 : getAccumulatedTimeLevel(initTime));
                });
    }

    protected static void setLauncherLayout(Context context, String authority) {
        Settings.Secure.putString(
                context.getContentResolver(), SETTING_LAUNCHER_LAYOUT_PROVIDER, authority);
    }

    protected static boolean isFontOrDisplaySmaller(Context context) {
        ContentResolver contentResolver = context.getContentResolver();
        return new DisplayDensityUtils(context).getCurrentIndex() > getSimpleViewDisplaySizeIndex()
                || Settings.System.getFloat(
                                contentResolver,
                                Settings.System.FONT_SCALE,
                                getDefaultFontSize(context))
                        > getSimpleViewFontSize(context);
    }

    protected static boolean isSimpleViewEnabled(Context context) {
        return Settings.Secure.getInt(context.getContentResolver(), SETTING_SIMPLE_VIEW_ENABLED, 0)
                == 1;
    }

    protected static boolean isCallingFromSUWEntryPoint(Activity activity) {
        if (activity == null) {
            return false;
        }
        String callingPackage = activity.getCallingPackage();
        return "com.google.android.pixel.setupwizard".equals(callingPackage);
    }

    protected static void setComponentsStatusForSuw(Context context, boolean enabled) {
        setTextReadingPackageComponent(context, enabled);
        setWallpaperSuggestionPackageComponent(context, enabled);
    }

    private static void setTextReadingPackageComponent(Context context, boolean enabled) {
        setComponentEnabledSetting(
                context,
                new ComponentName(
                        "com.android.settings",
                        "com.android.settings.TextReadingForSetupWizardActivity"),
                enabled);
    }

    private static void setWallpaperSuggestionPackageComponent(Context context, boolean enabled) {
        setComponentEnabledSetting(
                context,
                new ComponentName(
                        "com.android.settings",
                        "com.android.settings.wallpaper.WallpaperSuggestionActivity"),
                enabled);
    }

    private static void setComponentEnabledSetting(
            Context context, ComponentName componentName, boolean enabled) {
        context.getPackageManager()
                .setComponentEnabledSetting(
                        componentName,
                        enabled
                                ? PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                                : PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                        PackageManager.DONT_KILL_APP);
    }

    protected static void setWallpaper(Context context) {
        try {
            WallpaperManager.getInstance(context)
                    .setResource(com.google.android.settings.R.raw.simple_mode_wallpaper);
        } catch (IOException e) {
            Log.e(TAG, "exception: ", e);
        }
    }

    protected static void overrideDataStore(Context context, String data) {
        if (Strings.isNullOrEmpty(data)) {
            Log.d(TAG, "Skipping overrideDataStore: empty data");
            return;
        }
        String[] configs = data.split(",");
        if (configs.length == 8 && "true".equals(configs[0])) {
            final int displaySize;
            final float fontSize;
            final String navMode = configs[3];
            final int navModeConfig;
            final int touchTime;
            final String gridOption = configs[6];
            final long initTime;
            try {
                displaySize = Integer.parseInt(configs[1]);
                fontSize = Float.parseFloat(configs[2]);
                navModeConfig = Integer.parseInt(configs[4]);
                touchTime = Integer.parseInt(configs[5]);
                initTime = Long.parseLong(configs[7]);
            } catch (NumberFormatException e) {
                Log.w(TAG, "Skipping overrideDataStore: malformed numeric fields", e);
                return;
            }
            Log.d(TAG, "overrideDataStore");
            Log.d(TAG, "overrideDataStore-initTimeFromBackup:" + initTime);
            try {
                getFeatureToggleDataStore(context)
                        .updateDataAsync(
                                preferences -> {
                                    MutablePreferences mutablePreferences =
                                            preferences.toMutablePreferences();
                                    mutablePreferences.set(
                                            KEY_USER_DISPLAY_SIZE, Integer.valueOf(displaySize));
                                    mutablePreferences.set(
                                            KEY_USER_FONT_SIZE, Float.valueOf(fontSize));
                                    mutablePreferences.set(KEY_USER_NAVIGATION_MODE, navMode);
                                    mutablePreferences.set(
                                            KEY_USER_NAVIGATION_MODE_CONFIG,
                                            Integer.valueOf(navModeConfig));
                                    mutablePreferences.set(
                                            KEY_USER_TOUCH_TIME, Integer.valueOf(touchTime));
                                    mutablePreferences.set(KEY_USER_GRID_OPTION, gridOption);
                                    mutablePreferences.set(
                                            KEY_INIT_TIME, Long.valueOf(initTime));
                                    return Single.just(mutablePreferences);
                                })
                        .blockingGet();
            } catch (RuntimeException e) {
                Log.w(TAG, "Failed to update feature toggle DataStore", e);
            }
        }
    }

    protected static String getCurrentAccessibilityAppearanceConfigs(Context context) {
        DisplayDensityUtils displayDensityUtils = new DisplayDensityUtils(context);
        ContentResolver contentResolver = context.getContentResolver();
        boolean isSimpleViewEnabled = isSimpleViewEnabled(context);
        int displaySize = displayDensityUtils.getCurrentIndex();
        float fontSize =
                Settings.System.getFloat(
                        contentResolver,
                        Settings.System.FONT_SCALE,
                        getDefaultFontSize(context));
        String navMode = getNavigationMode(context);
        int navModeConfig = getNavigationModeConfig(context);
        int touchTime =
                Settings.Secure.getInt(
                        contentResolver,
                        Settings.Secure.LONG_PRESS_TIMEOUT,
                        getDefaultTouchTime(context));
        return String.valueOf(isSimpleViewEnabled)
                + ","
                + String.valueOf(displaySize)
                + ","
                + String.valueOf(fontSize)
                + ","
                + navMode
                + ","
                + String.valueOf(navModeConfig)
                + ","
                + String.valueOf(touchTime)
                + ","
                + getGridOption(context);
    }

    protected static void restoreCurrentAccessibilityAppearance(Context context, String data) {
        if (Strings.isNullOrEmpty(data)) {
            Log.d(TAG, "Skipping restore: no any backup data");
            return;
        }
        String[] configs = data.split(",");
        if (configs.length != 7) {
            Log.d(TAG, "Skipping restore: data loss");
            return;
        }
        FeatureFactory.getFeatureFactory()
                .getMetricsFeatureProvider()
                .action(
                        context,
                        SettingsEnums.ACTION_RESTORE_SIMPLE_VIEW_RESULT_IN_SUW,
                        Boolean.parseBoolean(configs[0]));
        try {
            getBackupRestoreDataStore(context)
                    .updateDataAsync(
                            preferences -> {
                                MutablePreferences mutablePreferences =
                                        preferences.toMutablePreferences();
                                mutablePreferences.set(KEY_PREVIOUS_DEVICE_SETTINGS, data);
                                return Single.just(mutablePreferences);
                            })
                    .blockingGet();
        } catch (RuntimeException e) {
            Log.w(TAG, "Failed to persist backup restore DataStore", e);
        }
    }

    protected static void setupAccessibilityAppearance(
            Context context,
            int displaySize,
            float fontScale,
            String navMode,
            int navModeConfig,
            int touchTime,
            String gridOption) {
        DisplayDensityUtils displayDensityUtils = new DisplayDensityUtils(context);
        ContentResolver contentResolver = context.getContentResolver();
        IOverlayManager overlayManager =
                IOverlayManager.Stub.asInterface(ServiceManager.getService("overlay"));
        List<ConfigurationChangeSetting> forcedDisplayDensitySetting =
                displayDensityUtils.getForcedDisplayDensitySetting(displaySize);
        forcedDisplayDensitySetting.add(new ConfigurationChangeSetting.FontScaleSetting(fontScale));
        IWindowManager windowManager = WindowManagerGlobal.getWindowManagerService();
        if (windowManager != null) {
            try {
                windowManager.setConfigurationChangeSettingsForUser(
                        forcedDisplayDensitySetting, UserHandle.myUserId());
            } catch (RemoteException unused) {
                Log.w(TAG, "Unable to save forced display density and font size settings");
            }
        } else {
            Log.w(TAG, "WindowManagerService unavailable; skipping display/font config update");
        }
        if (navMode != null && navModeConfig != -1) {
            if (overlayManager != null) {
                try {
                    overlayManager.setEnabledExclusiveInCategory(navMode, UserHandle.USER_CURRENT);
                    Settings.Secure.putInt(
                            contentResolver, Settings.Secure.NAVIGATION_MODE, navModeConfig);
                } catch (RemoteException e) {
                    throw e.rethrowFromSystemServer();
                }
            } else {
                Log.w(TAG, "OverlayManager service unavailable; skipping navigation mode update");
            }
        }
        Settings.Secure.putInt(contentResolver, Settings.Secure.LONG_PRESS_TIMEOUT, touchTime);
        if (gridOption != null) {
            if (!isOneGridOption(gridOption)) {
                gridOption = remapToOneGridOption(gridOption);
                Log.d(TAG, "remapToOneGridOption: " + gridOption);
            }
            // A Home app without this provider must not crash Settings
            try {
                contentResolver.update(
                        getUriForSetDefaultGrid(context),
                        getGridOptionContentValue(gridOption),
                        null,
                        null);
            } catch (RuntimeException e) {
                Log.w(TAG, "Failed to set the launcher grid to " + gridOption, e);
            }
        }
    }

    protected static String getPreviousDeviceSettings(Context context) {
        try {
            return getBackupRestoreDataStore(context)
                    .data()
                    .blockingFirst()
                    .get(KEY_PREVIOUS_DEVICE_SETTINGS);
        } catch (RuntimeException e) {
            Log.w(TAG, "Failed to read backup restore DataStore", e);
            return null;
        }
    }

    protected static int getAccumulatedTimeLevel(long initTime) {
        long duration = (System.currentTimeMillis() - initTime) / 1000;
        Log.d(TAG, "getAccumulatedTime:" + duration);
        if (duration > ONE_WEEK) {
            return 5;
        }
        if (duration > ONE_DAY) {
            return 4;
        }
        if (duration > ONE_HOUR) {
            return 3;
        }
        return duration > FIVE_MINUTES ? 2 : 1;
    }

    private static boolean isOneGridOption(String gridOption) {
        return ONE_GRID_OPTION.contains(gridOption);
    }

    private static String remapToOneGridOption(String gridOption) {
        switch (gridOption) {
            case "practical":
            case "reasonable":
                return "medium";
            case "big":
                return "large";
            case "crazy_big":
                return "xl";
            case "normal":
            default:
                return "small";
        }
    }
}
