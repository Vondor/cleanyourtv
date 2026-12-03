package com.vondor.dnstoggle;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** One screen: shows whether Private DNS points at AdGuard, and one button switches it. */
public class MainActivity extends Activity {
    static final String HOST = "dns.adguard-dns.com";
    private TextView state;
    private Button toggle;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        float dp = getResources().getDisplayMetrics().density;
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setBackgroundColor(Color.rgb(11, 26, 80));
        TextView title = new TextView(this);
        title.setText(R.string.app_name);
        title.setTextColor(Color.WHITE);
        title.setTextSize(34);
        state = new TextView(this);
        state.setTextColor(Color.rgb(220, 225, 240));
        state.setTextSize(22);
        state.setGravity(Gravity.CENTER);
        state.setPadding(0, (int) (20 * dp), 0, (int) (30 * dp));
        toggle = new Button(this);
        toggle.setTextSize(22);
        toggle.setAllCaps(false);
        toggle.setTextColor(Color.WHITE);
        GradientDrawable pill = new GradientDrawable();
        pill.setCornerRadius(28 * dp);
        pill.setColor(Color.rgb(104, 188, 113));
        toggle.setBackground(pill);
        toggle.setPadding((int) (40 * dp), (int) (12 * dp), (int) (40 * dp), (int) (12 * dp));
        toggle.setOnClickListener(v -> flip());
        for (android.view.View child : new android.view.View[] {title, state, toggle}) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.gravity = Gravity.CENTER_HORIZONTAL;
            root.addView(child, lp);
        }
        setContentView(root);
        toggle.requestFocus();
    }

    @Override
    protected void onResume() {
        super.onResume();
        show();
    }

    private boolean isOn() {
        String mode = Settings.Global.getString(getContentResolver(), "private_dns_mode");
        String host = Settings.Global.getString(getContentResolver(), "private_dns_specifier");
        return "hostname".equals(mode) && HOST.equals(host);
    }

    private void show() {
        boolean on = isOn();
        state.setText(on ? R.string.state_on : R.string.state_off);
        toggle.setText(on ? R.string.turn_off : R.string.turn_on);
        ((GradientDrawable) toggle.getBackground()).setColor(on ? Color.rgb(200, 70, 70) : Color.rgb(104, 188, 113));
    }

    private void flip() {
        try {
            if (isOn()) {
                Settings.Global.putString(getContentResolver(), "private_dns_mode", "opportunistic");
            } else {
                Settings.Global.putString(getContentResolver(), "private_dns_specifier", HOST);
                Settings.Global.putString(getContentResolver(), "private_dns_mode", "hostname");
            }
            show();
        } catch (SecurityException e) {
            state.setText(R.string.no_permission);
        }
    }
}
