package com.google.android.settings.simplemode;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.res.Resources;
import android.database.Cursor;
import android.net.Uri;
import android.os.Binder;
import android.os.Bundle;
import android.os.FileUtils;
import android.os.ParcelFileDescriptor;
import android.os.Process;
import android.os.UserHandle;
import android.util.Log;

import androidx.datastore.preferences.core.Preferences;

import com.google.android.settings.R;
import com.google.common.base.Strings;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Objects;

public class AccessibilityAppearanceProvider extends ContentProvider {
    private static final String TAG = "AccessibilityAppearanceProvider";
    private static final String PACKAGE_PIXEL_SETUP_WIZARD = "com.google.android.pixel.setupwizard";
    private static final String PACKAGE_SETTINGS = "com.android.settings";
    private static final String PACKAGE_NEXUS_LAUNCHER = "com.google.android.apps.nexuslauncher";

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public Cursor query(
            Uri uri,
            String[] projection,
            String selection,
            String[] selectionArgs,
            String sortOrder) {
        throw new UnsupportedOperationException();
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        throw new UnsupportedOperationException();
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException();
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException();
    }

    @Override
    public String getType(Uri uri) {
        throw new UnsupportedOperationException();
    }

    private boolean isTrustedPrivilegedPackage(Context context, String callingPackage) {
        if (context == null || callingPackage == null) {
            return false;
        }
        int callingUid = Binder.getCallingUid();
        PackageManager packageManager = context.getPackageManager();
        if (Objects.equals(callingPackage, PACKAGE_SETTINGS)) {
            return UserHandle.getAppId(callingUid) == Process.SYSTEM_UID
                    || packageManager.checkSignatures(Process.myUid(), callingUid)
                            == PackageManager.SIGNATURE_MATCH;
        }
        try {
            ApplicationInfo appInfo = packageManager.getApplicationInfo(callingPackage, 0);
            boolean uidMatches =
                    UserHandle.getAppId(appInfo.uid) == UserHandle.getAppId(callingUid);
            boolean isSystemPriv =
                    (appInfo.flags & ApplicationInfo.FLAG_SYSTEM) != 0
                            && appInfo.isPrivilegedApp();
            return uidMatches && isSystemPriv;
        } catch (PackageManager.NameNotFoundException e) {
            Log.w(TAG, "Unable to resolve calling package: " + callingPackage, e);
            return false;
        }
    }

    private boolean isAllowedCallCaller(Context context, String callingPackage) {
        if (!Objects.equals(callingPackage, PACKAGE_PIXEL_SETUP_WIZARD)
                && !Objects.equals(callingPackage, PACKAGE_SETTINGS)) {
            return false;
        }
        return isTrustedPrivilegedPackage(context, callingPackage);
    }

    private boolean isAllowedOpenFileCaller(Context context, String callingPackage) {
        if (!Objects.equals(callingPackage, PACKAGE_NEXUS_LAUNCHER)) {
            return false;
        }
        return isTrustedPrivilegedPackage(context, callingPackage);
    }

    @Override
    public Bundle call(String method, String arg, Bundle extras) {
        Context context = getContext();
        String callingPackage = getCallingPackage();
        Log.d(TAG, "getCallingPackage():" + callingPackage);
        if (context == null || method == null || !isAllowedCallCaller(context, callingPackage)) {
            Log.w(TAG, "Rejected call from unauthorized caller: " + callingPackage);
            return null;
        }
        Log.d(TAG, "Method: " + method);
        Bundle bundle = new Bundle();
        switch (method) {
            case "METHOD_SET_ACCESSIBILITY_APPEARANCE_CONFIGS":
                if (extras == null) {
                    Log.w(TAG, "Missing extras for METHOD_SET_ACCESSIBILITY_APPEARANCE_CONFIGS");
                    return bundle;
                }
                SimpleModeUtils.overrideDataStore(
                        context,
                        extras.getString(
                                "MATCHA_OVERRIDE_PREVIOUS_ACCESSIBILITY_APPEARANCE_SETTINGS"));
                return bundle;
            case "METHOD_GET_PREVIOUS_DEVICES_MATCHA_STATUS":
                String previousDeviceSettings =
                        SimpleModeUtils.getPreviousDeviceSettings(context);
                if (Strings.isNullOrEmpty(previousDeviceSettings)) {
                    Log.d(TAG, "no any backup data");
                    return bundle;
                }
                bundle.putBoolean(
                        "MATCHA_IS_PREVIOUSLY_ENABLED",
                        Boolean.parseBoolean(previousDeviceSettings.split(",")[0]));
                return bundle;
            case "METHOD_GET_PREVIOUS_ACCESSIBILITY_APPEARANCE_CONFIGS":
                boolean isSimpleViewEnabled = SimpleModeUtils.isSimpleViewEnabled(context);
                bundle.putString(
                        "MATCHA_BACKUP_FEATURE_SWITCH_STATUS", String.valueOf(isSimpleViewEnabled));
                if (isSimpleViewEnabled) {
                    Preferences preferences = null;
                    try {
                        preferences =
                                SimpleModeUtils.getFeatureToggleDataStore(context)
                                        .data()
                                        .blockingFirst();
                    } catch (RuntimeException e) {
                        Log.w(TAG, "Failed to read feature toggle DataStore", e);
                    }
                    Integer storedDisplaySize =
                            preferences != null
                                    ? preferences.get(SimpleModeUtils.KEY_USER_DISPLAY_SIZE)
                                    : null;
                    Float storedFontSize =
                            preferences != null
                                    ? preferences.get(SimpleModeUtils.KEY_USER_FONT_SIZE)
                                    : null;
                    String storedNavMode =
                            preferences != null
                                    ? preferences.get(SimpleModeUtils.KEY_USER_NAVIGATION_MODE)
                                    : null;
                    Integer storedNavModeConfig =
                            preferences != null
                                    ? preferences.get(
                                            SimpleModeUtils.KEY_USER_NAVIGATION_MODE_CONFIG)
                                    : null;
                    Integer storedTouchTime =
                            preferences != null
                                    ? preferences.get(SimpleModeUtils.KEY_USER_TOUCH_TIME)
                                    : null;
                    String storedGridOption =
                            preferences != null
                                    ? preferences.get(SimpleModeUtils.KEY_USER_GRID_OPTION)
                                    : null;
                    Long storedInitTime =
                            preferences != null
                                    ? preferences.get(SimpleModeUtils.KEY_INIT_TIME)
                                    : null;

                    int displaySize =
                            storedDisplaySize != null
                                    ? storedDisplaySize
                                    : SimpleModeUtils.getDefaultDisplaySizeIndex(context);
                    float fontSize =
                            storedFontSize != null
                                    ? storedFontSize
                                    : SimpleModeUtils.getDefaultFontSize(context);
                    String navMode =
                            storedNavMode != null
                                    ? storedNavMode
                                    : SimpleModeUtils.getNavigationMode(context);
                    int navModeConfig =
                            storedNavModeConfig != null
                                    ? storedNavModeConfig
                                    : SimpleModeUtils.getNavigationModeConfig(context);
                    int touchTime =
                            storedTouchTime != null
                                    ? storedTouchTime
                                    : SimpleModeUtils.getDefaultTouchTime(context);
                    String gridOption =
                            storedGridOption != null
                                    ? storedGridOption
                                    : SimpleModeUtils.getGridOption(context);
                    long initTime = storedInitTime != null ? storedInitTime : 0L;

                    bundle.putString("MATCHA_BACKUP_DISPLAY_SIZE", String.valueOf(displaySize));
                    bundle.putString("MATCHA_BACKUP_FONT_SIZE", String.valueOf(fontSize));
                    bundle.putString("MATCHA_BACKUP_NAVIGATION_MODE", String.valueOf(navMode));
                    bundle.putString(
                            "MATCHA_BACKUP_NAVIGATION_MODE_CONFIG", String.valueOf(navModeConfig));
                    bundle.putString("MATCHA_BACKUP_TOUCH_TIME", String.valueOf(touchTime));
                    bundle.putString("MATCHA_BACKUP_GRID_OPTION", String.valueOf(gridOption));
                    bundle.putString("MATCHA_BACKUP_INIT_TIME", String.valueOf(initTime));
                }
                return bundle;
            case "METHOD_GET_CURRENT_ACCESSIBILITY_APPEARANCE_CONFIGS":
                bundle.putString(
                        "MATCHA_BACKUP_CURRENT_ACCESSIBILITY_APPEARANCE_CONFIGS",
                        SimpleModeUtils.getCurrentAccessibilityAppearanceConfigs(context));
                return bundle;
            case "METHOD_IS_MATCHA_SUPPORTED":
                boolean isSupportedDevice = SimpleModeUtils.isSupportedDevice(context);
                Log.d(TAG, "isSupported:" + isSupportedDevice);
                bundle.putBoolean("MATCHA_IS_FEATURE_SUPPORTED", isSupportedDevice);
                return bundle;
            case "METHOD_RESTORE_ACCESSIBILITY_APPEARANCE_CONFIGS":
                if (extras == null) {
                    Log.w(
                            TAG,
                            "Missing extras for METHOD_RESTORE_ACCESSIBILITY_APPEARANCE_CONFIGS");
                    return bundle;
                }
                SimpleModeUtils.restoreCurrentAccessibilityAppearance(
                        context,
                        extras.getString(
                                "MATCHA_RESTORE_CURRENT_ACCESSIBILITY_APPEARANCE_SETTINGS"));
                return bundle;
            default:
                return null;
        }
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        Context context = getContext();
        String callingPackage = getCallingPackage();
        if (context == null
                || !isAllowedOpenFileCaller(context, callingPackage)
                || !SimpleModeUtils.isSimpleViewEnabled(context)) {
            return null;
        }
        SimpleModeUtils.setWallpaper(context);
        try (InputStream inputStream =
                context.getResources().openRawResource(R.raw.simple_mode_launcher_layout)) {
            File file = new File(context.getCacheDir(), "launcher_layout");
            if (file.exists()) {
                file.delete();
            }
            file.createNewFile();
            try (FileOutputStream fos = new FileOutputStream(file)) {
                FileUtils.copy(inputStream, fos);
            }
            return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
        } catch (Resources.NotFoundException | IOException e) {
            Log.e(TAG, "Failed to open launcher layout", e);
            throw new FileNotFoundException();
        }
    }
}
