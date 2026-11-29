package com.google.android.settings.update

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.SystemProperties
import android.os.SystemUpdateManager
import android.provider.Settings
import android.text.TextUtils
import android.util.Log
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.preference.Preference
import androidx.preference.PreferenceScreen
import com.android.settings.core.BasePreferenceController
import com.android.settingslib.DeviceInfoUtils
import com.android.settingslib.widget.SettingsThemeHelper
import com.android.settingslib.widget.StatusBannerPreference
import com.android.settingslib.widget.theme.R as SLR
import com.google.android.settings.R

class SystemUpdatePreferenceController(context: Context, preferenceKey: String) :
    BasePreferenceController(context, preferenceKey), DefaultLifecycleObserver {

    private var mPreferenceScreen: PreferenceScreen? = null

    override fun getAvailabilityStatus(): Int =
        if (SettingsThemeHelper.isExpressiveTheme(mContext)) {
            AVAILABLE
        } else {
            CONDITIONALLY_UNAVAILABLE
        }

    override fun displayPreference(screen: PreferenceScreen) {
        super.displayPreference(screen)
        updateUi(screen)
    }

    override fun onResume(owner: LifecycleOwner) {
        updateUi(mPreferenceScreen)
    }

    override fun handlePreferenceTreeClick(preference: Preference): Boolean {
        if (!TextUtils.equals(preference.key, KEY_SYSTEM_UPDATE_PREFERENCE)) {
            return false
        }
        val intent = resolveExpressiveUpdaterIntent(mContext) ?: return false
        return try {
            mContext.startActivity(intent)
            true
        } catch (e: ActivityNotFoundException) {
            Log.w(TAG, "Unable to launch system update activity", e)
            false
        } catch (e: SecurityException) {
            Log.w(TAG, "Unable to launch system update activity", e)
            false
        }
    }

    private fun updateUi(preferenceScreen: PreferenceScreen?) {
        if (preferenceScreen == null) {
            Log.d(TAG, "No PreferenceScreen.")
            return
        }
        mPreferenceScreen = preferenceScreen
        updateSystemPreference(preferenceScreen.findPreference(KEY_SYSTEM_UPDATE_PREFERENCE))
        updateStatusBanner(preferenceScreen.findPreference(KEY_STATUS_BANNER))
    }

    private fun updateStatusBanner(preference: Preference?) {
        if (preference == null) {
            Log.d(TAG, "Can not update banner due to no preference.")
            return
        }
        val status = getSystemUpdateStatus(preference.context)
        val title: Int
        val icon: Int
        val bannerStatus: StatusBannerPreference.BannerStatus
        when {
            isPendingUpdateStatus(status) -> {
                title = R.string.software_update_banner_update_available
                icon = R.drawable.software_update_banner_pending_update
                bannerStatus = StatusBannerPreference.BannerStatus.MEDIUM
            }
            status == SystemUpdateManager.STATUS_IDLE -> {
                title = R.string.software_update_banner_up_to_date
                icon = R.drawable.software_update_banner_up_to_date
                bannerStatus = StatusBannerPreference.BannerStatus.LOW
            }
            else -> {
                title = R.string.software_update_banner_check_updates
                icon = R.drawable.software_update_system_update
                bannerStatus = StatusBannerPreference.BannerStatus.GENERIC
            }
        }
        preference.setTitle(title)
        preference.setIcon(icon)
        (preference as? StatusBannerPreference)?.iconLevel = bannerStatus
    }

    private fun updateSystemPreference(preference: Preference?) {
        if (preference == null) {
            Log.d(TAG, "Can not update system preference due to no preference.")
            return
        }
        val status = getSystemUpdateStatus(preference.context)
        val summary: String
        val icon: Int
        when {
            isPendingUpdateStatus(status) -> {
                summary = preference.context.getString(R.string.software_update_pending_update_summary)
                icon = SLR.drawable.settingslib_expressive_icon_level_medium
            }
            status == SystemUpdateManager.STATUS_IDLE -> {
                val securityPatch = DeviceInfoUtils.getSecurityPatch()
                summary =
                    if (securityPatch != null) {
                        preference.context.getString(
                            R.string.software_update_up_to_specific_date_summary,
                            securityPatch,
                        )
                    } else {
                        getCheckUpdatesSummary(preference.context)
                    }
                icon = SLR.drawable.settingslib_expressive_icon_level_low
            }
            else -> {
                summary = getCheckUpdatesSummary(preference.context)
                icon = SLR.drawable.settingslib_expressive_icon_level_normal
            }
        }
        preference.setIcon(icon)
        preference.summary = summary
    }

    companion object {
        const val KEY_STATUS_BANNER = "key_status_banner"
        const val KEY_SYSTEM_UPDATE_PREFERENCE = "key_system_update_preference"
        private const val EOS_UPDATER_PACKAGE = "org.expressiveos.updater"
        private const val EOS_VERSION_PROP = "ro.expressiveos.version"
        private const val TAG = "SoftwareUpdatePreferencesController"

        fun getSystemUpdateStatus(context: Context): Int {
            val systemUpdateManager = context.getSystemService(SystemUpdateManager::class.java)
            if (systemUpdateManager == null) {
                Log.d(TAG, "Can not get SystemUpdateManager.")
                return SystemUpdateManager.STATUS_UNKNOWN
            }
            return try {
                systemUpdateManager
                    .retrieveSystemUpdateInfo()
                    .getInt(SystemUpdateManager.KEY_STATUS, SystemUpdateManager.STATUS_UNKNOWN)
            } catch (e: Exception) {
                Log.w(TAG, "Error getting system update info. $e")
                SystemUpdateManager.STATUS_UNKNOWN
            }
        }

        fun isPendingUpdateStatus(status: Int): Boolean =
            status in
                SystemUpdateManager.STATUS_WAITING_DOWNLOAD..SystemUpdateManager
                    .STATUS_WAITING_REBOOT

        fun isSystemUpdatable(context: Context): Boolean =
            isPendingUpdateStatus(getSystemUpdateStatus(context))

        fun getCheckUpdatesSummary(context: Context): String {
            val eosVersion = SystemProperties.get(EOS_VERSION_PROP, "").trim()
            return if (eosVersion.isNotEmpty()) {
                context.getString(R.string.software_update_check_for_updates_summary, eosVersion)
            } else {
                context.getString(R.string.software_update_banner_check_updates)
            }
        }

        fun resolveExpressiveUpdaterIntent(context: Context): Intent? {
            val pm = context.packageManager
            val eosIntent =
                Intent(Settings.ACTION_SYSTEM_UPDATE_SETTINGS).setPackage(EOS_UPDATER_PACKAGE)
            if (pm.resolveActivity(eosIntent, PackageManager.MATCH_SYSTEM_ONLY) != null) {
                return eosIntent
            }
            val fallback = Intent(Settings.ACTION_SYSTEM_UPDATE_SETTINGS)
            return pm.resolveActivity(fallback, PackageManager.MATCH_SYSTEM_ONLY)
                ?.activityInfo
                ?.let { Intent().setClassName(it.packageName, it.name) }
        }
    }
}
