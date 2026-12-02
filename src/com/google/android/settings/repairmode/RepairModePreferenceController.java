package com.google.android.settings.repairmode;

import android.content.Context;
import android.content.Intent;
import android.content.pm.UserInfo;
import android.os.UserHandle;
import android.os.UserManager;

import com.android.internal.widget.LockPatternUtils;
import com.android.settings.core.BasePreferenceController;

import com.google.android.settings.R;

public class RepairModePreferenceController extends BasePreferenceController {
    private static final String ACTION_REPAIR_MODE_SETTINGS =
            "com.google.android.intent.action.REPAIR_MODE_SETTINGS";
    private static final String PACKAGE_REPAIR_MODE = "com.google.android.repairmode";

    public RepairModePreferenceController(Context context, String preferenceKey) {
        super(context, preferenceKey);
    }

    @Override
    public int getAvailabilityStatus() {
        if (!LockPatternUtils.isRepairModeSupported(mContext)) {
            return UNSUPPORTED_ON_DEVICE;
        }
        final Intent repairModeIntent =
                new Intent(ACTION_REPAIR_MODE_SETTINGS).setPackage(PACKAGE_REPAIR_MODE);
        if (mContext.getPackageManager().resolveActivity(repairModeIntent, 0) == null) {
            return UNSUPPORTED_ON_DEVICE;
        }
        final UserManager userManager = mContext.getSystemService(UserManager.class);
        if (userManager == null) {
            return UNSUPPORTED_ON_DEVICE;
        }
        if (userManager.hasUserRestriction(UserManager.DISALLOW_SAFE_BOOT)) {
            return DISABLED_FOR_USER;
        }
        final UserInfo currentUserInfo = getCurrentUserInfo(userManager);
        return LockPatternUtils.isRepairModeActive(mContext)
                || (currentUserInfo != null
                        && LockPatternUtils.canUserEnterRepairMode(mContext, currentUserInfo))
                ? AVAILABLE
                : DISABLED_FOR_USER;
    }

    @Override
    public CharSequence getSummary() {
        final boolean repairModeActive = LockPatternUtils.isRepairModeActive(mContext);
        if (repairModeActive) {
            return mContext.getString(R.string.repair_mode_active_summary);
        }
        return mContext.getString(R.string.repair_mode_summary);
    }

    private UserInfo getCurrentUserInfo(UserManager userManager) {
        return userManager != null ? userManager.getUserInfo(UserHandle.myUserId()) : null;
    }
}
