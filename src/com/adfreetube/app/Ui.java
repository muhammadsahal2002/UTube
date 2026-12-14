package com.adfreetube.app;

import android.app.Activity;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.PorterDuff;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

/** Colors (YouTube dark / light) and small view builders. */
public class Ui {
    public static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    public static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;
    public static final int RED = 0xFFFF0000;

    public static boolean dark = true;
    public static int BG, FG, FG2, CHIP, CHIP_SEL_BG, CHIP_SEL_FG, DIV, SURFACE;

    public static void init(Context c) {
        int m = c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        dark = m == Configuration.UI_MODE_NIGHT_YES;
        if (dark) {
            BG = 0xFF0F0F0F; FG = 0xFFF1F1F1; FG2 = 0xFFAAAAAA; CHIP = 0xFF272727;
            CHIP_SEL_BG = 0xFFF1F1F1; CHIP_SEL_FG = 0xFF0F0F0F; DIV = 0xFF303030; SURFACE = 0xFF272727;
        } else {
            BG = 0xFFFFFFFF; FG = 0xFF0F0F0F; FG2 = 0xFF606060; CHIP = 0xFFF2F2F2;
            CHIP_SEL_BG = 0xFF0F0F0F; CHIP_SEL_FG = 0xFFFFFFFF; DIV = 0xFFE5E5E5; SURFACE = 0xFFF2F2F2;
        }
    }

    @SuppressWarnings("deprecation")
    public static void bars(Activity a) {
        Window w = a.getWindow();
        w.setStatusBarColor(BG);
        w.setNavigationBarColor(BG);
        if (!dark) {
            int f = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            if (Build.VERSION.SDK_INT >= 26) f |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            w.getDecorView().setSystemUiVisibility(f);
        }
    }

    public static int dp(Context c, float v) {
        return (int) (v * c.getResources().getDisplayMetrics().density + 0.5f);
    }

    public static Typeface medium() {
        return Typeface.create("sans-serif-medium", Typeface.NORMAL);
    }

    public static TextView text(Context c, String s, float sp, int color, boolean medium) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (medium) t.setTypeface(medium());
        return t;
    }

    public static GradientDrawable rounded(Context c, int color, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(c, radiusDp));
        return g;
    }

    public static ImageView icon(Context c, int res, int sizeDp, int tint) {
        ImageView iv = new ImageView(c);
        iv.setImageResource(res);
        iv.setColorFilter(tint, PorterDuff.Mode.SRC_IN);
        int p = dp(c, 12);
        iv.setPadding(p, p, p, p);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setMinimumWidth(dp(c, sizeDp));
        iv.setMinimumHeight(dp(c, sizeDp));
        return iv;
    }

    public static TextView chip(Context c, String label, boolean sel) {
        TextView t = new TextView(c);
        t.setText(label);
        t.setTextSize(14);
        t.setTypeface(medium());
        t.setPadding(dp(c, 12), dp(c, 7), dp(c, 12), dp(c, 7));
        styleChip(t, sel);
        return t;
    }

    public static void styleChip(TextView t, boolean sel) {
        t.setTextColor(sel ? CHIP_SEL_FG : FG);
        t.setBackground(rounded(t.getContext(), sel ? CHIP_SEL_BG : CHIP, 8));
    }

    public static TextView pill(Context c, String label) {
        TextView t = new TextView(c);
        t.setText(label);
        t.setTextSize(14);
        t.setTypeface(medium());
        t.setTextColor(FG);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(c, 14), 0, dp(c, 14), 0);
        t.setMinHeight(dp(c, 36));
        t.setBackground(rounded(c, CHIP, 18));
        return t;
    }

    public static void stylePill(TextView t, boolean active, String label) {
        t.setText(label);
        t.setTextColor(active ? FG : CHIP_SEL_FG);
        t.setBackground(rounded(t.getContext(), active ? CHIP : CHIP_SEL_BG, 18));
    }

    public static View divider(Context c) {
        View v = new View(c);
        v.setBackgroundColor(DIV);
        v.setLayoutParams(new ViewGroup.LayoutParams(MATCH, Math.max(1, dp(c, 0.5f))));
        return v;
    }

    /** Round avatar: colored letter underneath, image on top once loaded. */
    public static FrameLayout avatar(Context c, int sizeDp) {
        FrameLayout f = new FrameLayout(c);
        int s = dp(c, sizeDp);
        TextView t = new TextView(c);
        t.setGravity(Gravity.CENTER);
        t.setTextColor(Color.WHITE);
        t.setTextSize(sizeDp * 0.38f);
        t.setTypeface(medium());
        ImageView iv = new ImageView(c);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        f.addView(t, new FrameLayout.LayoutParams(s, s));
        f.addView(iv, new FrameLayout.LayoutParams(s, s));
        f.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) {
                o.setOval(0, 0, v.getWidth(), v.getHeight());
            }
        });
        f.setClipToOutline(true);
        return f;
    }

    public static void setAvatar(FrameLayout f, String name, String url) {
        TextView t = (TextView) f.getChildAt(0);
        ImageView iv = (ImageView) f.getChildAt(1);
        String n = name == null ? "" : name.trim();
        t.setText(n.isEmpty() ? "?" : n.substring(0, 1).toUpperCase());
        int[] pal = { 0xFFE53935, 0xFF8E24AA, 0xFF3949AB, 0xFF00897B, 0xFFF4511E, 0xFF6D4C41, 0xFF039BE5 };
        t.setBackgroundColor(pal[(n.hashCode() & 0x7fffffff) % pal.length]);
        Net.loadImage(iv, url, 128);
    }

    public static void toast(Context c, String s) {
        Toast.makeText(c, s, Toast.LENGTH_SHORT).show();
    }
}
