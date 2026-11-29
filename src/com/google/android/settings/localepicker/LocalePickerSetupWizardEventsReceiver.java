package com.google.android.settings.localepicker;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.LocaleList;
import android.util.Log;

import com.android.internal.app.LocalePicker;
import com.android.internal.app.LocaleStore;

import java.util.HashSet;
import java.util.Iterator;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

public class LocalePickerSetupWizardEventsReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null
                || !Objects.equals(
                        intent.getAction(),
                        "com.google.android.setupwizard.SETUP_WIZARD_FINISHED")) {
            return;
        }
        LocaleList defaultLocales = LocaleList.getDefault();
        if (defaultLocales.isEmpty()) {
            return;
        }
        Locale locale = defaultLocales.get(0);
        if (locale != null && locale.getCountry().isEmpty()) {
            Set<LocaleStore.LocaleInfo> levelLocales =
                    LocaleStore.getLevelLocales(context, new HashSet<>(), null, true);
            if (levelLocales == null) {
                return;
            }
            for (LocaleStore.LocaleInfo localeInfo : levelLocales) {
                if (localeInfo != null
                        && localeInfo.getLocale() != null
                        && sameLanguageAndScript(localeInfo.getLocale(), locale)) {
                    Set<LocaleStore.LocaleInfo> regionLocales =
                            LocaleStore.getLevelLocales(
                                    context, new HashSet<>(), localeInfo, true);
                    if (regionLocales != null) {
                        Iterator<LocaleStore.LocaleInfo> iterator = regionLocales.iterator();
                        if (iterator.hasNext()) {
                            LocaleStore.LocaleInfo region = iterator.next();
                            if (region != null && region.getLocale() != null) {
                                LocalePicker.updateLocales(new LocaleList(region.getLocale()));
                                Log.d("SetupWizardEventsReceiver", "Update region");
                            }
                        }
                    }
                    return;
                }
            }
        }
    }

    private static boolean sameLanguageAndScript(Locale locale, Locale locale2) {
        String language = locale.getLanguage();
        String language2 = locale2.getLanguage();
        String script = locale.getScript();
        String script2 = locale2.getScript();
        if (!language.equals(language2)) {
            return false;
        }
        if (script.isEmpty() || script2.isEmpty()) {
            return true;
        }
        return script.equals(script2);
    }
}
