package com.adfreetube.app;

import java.util.Locale;

public class Util {

    public static String compact(long n) {
        if (n < 1000) return String.valueOf(n);
        double v;
        String s;
        if (n >= 1000000000L) { v = n / 1e9; s = "B"; }
        else if (n >= 1000000L) { v = n / 1e6; s = "M"; }
        else { v = n / 1e3; s = "K"; }
        String t = v >= 100 ? String.format(Locale.US, "%.0f", v) : String.format(Locale.US, "%.1f", v);
        if (t.endsWith(".0")) t = t.substring(0, t.length() - 2);
        return t + s;
    }

    public static String duration(long sec) {
        if (sec < 0) sec = 0;
        long h = sec / 3600;
        long mi = (sec % 3600) / 60;
        long s = sec % 60;
        if (h > 0) return String.format(Locale.US, "%d:%02d:%02d", h, mi, s);
        return String.format(Locale.US, "%d:%02d", mi, s);
    }

    public static String ago(long ms) {
        if (ms <= 0) return "";
        long secs = (System.currentTimeMillis() - ms) / 1000;
        if (secs < 60) return "just now";
        long mins = secs / 60;
        if (mins < 60) return mins + (mins == 1 ? " minute ago" : " minutes ago");
        long hours = mins / 60;
        if (hours < 24) return hours + (hours == 1 ? " hour ago" : " hours ago");
        long days = hours / 24;
        if (days < 30) return days + (days == 1 ? " day ago" : " days ago");
        long months = days / 30;
        if (months < 12) return months + (months == 1 ? " month ago" : " months ago");
        long years = days / 365;
        if (years < 1) years = 1;
        return years + (years == 1 ? " year ago" : " years ago");
    }

    public static long parseLong(String s) {
        try { return Long.parseLong(s.trim()); } catch (Exception e) { return 0; }
    }

    public static int parseInt(String s) {
        try { return Integer.parseInt(s.trim()); } catch (Exception e) { return 0; }
    }

    /** first non-empty string */
    public static String nz(String a, String b) {
        if (a != null && !a.isEmpty()) return a;
        return b == null ? "" : b;
    }
}
