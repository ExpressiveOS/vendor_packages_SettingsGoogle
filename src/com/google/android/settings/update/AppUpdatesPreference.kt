package com.google.android.settings.update

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import com.google.android.settings.R

private const val TAG = "AppUpdatesPreference"

@Composable
fun AppUpdatesPreference() {
    val context = LocalContext.current
    val summary = stringResource(R.string.play_application_detail_indication_summary)
    PreferenceItem(
        title = stringResource(R.string.play_application_update_entry_title),
        summary = { summary },
        imageVector = ImageVector.vectorResource(R.drawable.software_update_app_update),
        onClick = { onAppUpdateClick(context) },
    )
}

private fun onAppUpdateClick(context: Context) {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/apps"))
    try {
        context.startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        Log.w(TAG, "Unable to open app updates page", e)
    } catch (e: SecurityException) {
        Log.w(TAG, "Unable to open app updates page", e)
    }
}
