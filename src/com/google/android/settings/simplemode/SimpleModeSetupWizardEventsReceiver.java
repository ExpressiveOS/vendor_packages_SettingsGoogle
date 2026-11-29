package com.google.android.settings.simplemode;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

import com.google.common.base.Strings;

import java.util.Objects;

public final class SimpleModeSetupWizardEventsReceiver extends BroadcastReceiver {
    private static final String TAG = "SetupWizardEventsReceiver";

    private static int getRestoreOption(boolean isPreviouslyEnabled, boolean isSimpleViewEnabled) {
        if (isPreviouslyEnabled) {
            return 1;
        }
        return isSimpleViewEnabled ? 2 : 0;
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null
                || !Objects.equals(
                        intent.getAction(), "com.google.android.setupwizard.SETUP_WIZARD_FINISHED")) {
            return;
        }
        String previousDeviceSettings = SimpleModeUtils.getPreviousDeviceSettings(context);
        if (Strings.isNullOrEmpty(previousDeviceSettings)) {
            Log.d(TAG, "Skipping restore: no any backup data");
            return;
        }
        String[] configs = previousDeviceSettings.split(",");
        if (configs.length != 7) {
            Log.d(TAG, "Skipping restore: data loss");
            return;
        }
        boolean isSimpleViewEnabled = SimpleModeUtils.isSimpleViewEnabled(context);
        boolean isPreviouslyEnabled = Boolean.parseBoolean(configs[0]);
        final int displaySize;
        final float fontSize;
        final int touchTime;
        try {
            displaySize = Integer.parseInt(configs[1]);
            fontSize = Float.parseFloat(configs[2]);
            // Navigation mode is not restored, but validate its config format.
            Integer.parseInt(configs[4]);
            touchTime = Integer.parseInt(configs[5]);
        } catch (NumberFormatException e) {
            Log.w(TAG, "Skipping restore: malformed backup data", e);
            return;
        }
        String gridOption = configs[6];
        int restoreOption = getRestoreOption(isPreviouslyEnabled, isSimpleViewEnabled);
        Log.d(TAG, "restoreOption: " + restoreOption);
        if (restoreOption == 1) {
            SimpleModeUtils.setFeatureToggleStatus(context, 1);
            SimpleModeUtils.setupAccessibilityAppearance(
                    context, displaySize, fontSize, null, -1, touchTime, gridOption);
        } else if (restoreOption == 2) {
            SimpleModeUtils.setSimpleViewConfigsWithoutGridSize(context);
        }
    }
}
