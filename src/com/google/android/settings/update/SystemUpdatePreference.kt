package com.google.android.settings.update

import android.content.ActivityNotFoundException
import android.content.Context
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import com.android.settings.system.ClientInitiatedActionRepository
import com.android.settings.system.SystemUpdateRepository
import com.android.settingslib.DeviceInfoUtils
import com.google.android.settings.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TAG = "SystemUpdatePreference"

@Composable
fun SystemUpdatePreference(status: Int) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    PreferenceItem(
        title = stringResource(R.string.system_update_entry_title),
        summary = { updateInfo(context, status) },
        imageVector = ImageVector.vectorResource(R.drawable.software_update_system_update),
        status = status,
        onClick = { coroutineScope.launch { onSystemUpdateClick(context) } },
    )
}

private suspend fun onSystemUpdateClick(context: Context) {
    val intent =
        withContext(Dispatchers.Default) {
            ClientInitiatedActionRepository(context).onSystemUpdate()
            SystemUpdatePreferenceController.resolveExpressiveUpdaterIntent(context)
                ?: SystemUpdateRepository(context).getSystemUpdateIntent()
        }
    if (intent != null) {
        withContext(Dispatchers.Main) {
            try {
                context.startActivity(intent)
            } catch (e: ActivityNotFoundException) {
                Log.w(TAG, "Unable to launch system update activity", e)
            } catch (e: SecurityException) {
                Log.w(TAG, "Unable to launch system update activity", e)
            }
        }
    }
}

private fun updateInfo(context: Context, status: Int): String =
    when (status) {
        STATUS_UP_TO_DATE -> {
            val securityPatch = DeviceInfoUtils.getSecurityPatch()
            if (securityPatch != null) {
                context.getString(
                    R.string.software_update_up_to_specific_date_summary,
                    securityPatch,
                )
            } else {
                SystemUpdatePreferenceController.getCheckUpdatesSummary(context)
            }
        }
        STATUS_PENDING_UPDATE ->
            context.getString(R.string.software_update_pending_update_summary)
        else -> SystemUpdatePreferenceController.getCheckUpdatesSummary(context)
    }
