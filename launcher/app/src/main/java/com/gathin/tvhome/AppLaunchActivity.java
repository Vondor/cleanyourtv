package com.gathin.tvhome;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;

/** Handles market://launch?id=<package> (Android TV Remote "launch app" by package name), which the
 *  stock launcher normally serves: opens the app's TV launch intent, then the phone launch intent. */
public class AppLaunchActivity extends Activity {
    /** Fork: ids the tv-remote phone app sends for its Settings and Source buttons. */
    static final String SETTINGS_ID = "com.android.tv.settings", INPUTS_ID = "com.gathin.tvhome.inputs";

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        try {
            Uri data = getIntent().getData();
            String pkg = data == null ? null : data.getQueryParameter("id");
            if (SETTINGS_ID.equals(pkg)) {
                // Fork: the phone remote's Settings button. The remote's Settings key only opens the quick picture
                // and sound panel on some sets, so open the full system settings, as the Settings pill does.
                startActivity(SystemSettings.intent(this, android.provider.Settings.ACTION_SETTINGS)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } else if (INPUTS_ID.equals(pkg)) {
                // Fork: the phone remote's Source button. The injected Input key reaches nothing on some sets,
                // so bring Home forward with its Inputs list open, as the Inputs pill does.
                startActivity(new Intent(this, MainActivity.class).setAction(MainActivity.ACTION_VIEW_INPUTS)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } else if (pkg != null) {
                Intent launch = getPackageManager().getLeanbackLaunchIntentForPackage(pkg);
                if (launch == null) launch = getPackageManager().getLaunchIntentForPackage(pkg);
                if (launch != null) startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            }
        } catch (ActivityNotFoundException | SecurityException ignored) {
        } finally {
            finish();
        }
    }
}
