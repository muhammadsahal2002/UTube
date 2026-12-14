package com.adfreetube.app;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Local data: history, likes, subscriptions, search history. Nothing leaves the phone. */
public class Store {
    public static boolean subsDirty = false;

    private final SharedPreferences sp;

    public Store(Context c) {
        sp = c.getApplicationContext().getSharedPreferences("adfreetube", Context.MODE_PRIVATE);
    }

    // ---------- videos (history / liked) ----------

    private List<Video> readVideos(String key) {
        List<Video> out = new ArrayList<Video>();
        try {
            JSONArray a = new JSONArray(sp.getString(key, "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o != null) out.add(Video.fromJson(o));
            }
        } catch (Exception e) {
            // ignore
        }
        return out;
    }

    private void writeVideos(String key, List<Video> list) {
        JSONArray a = new JSONArray();
        for (Video v : list) a.put(v.toJson());
        sp.edit().putString(key, a.toString()).apply();
    }

    public List<Video> history() { return readVideos("history"); }

    public void addHistory(Video v) {
        if (v == null || v.id.isEmpty()) return;
        List<Video> l = readVideos("history");
        for (int i = l.size() - 1; i >= 0; i--) if (l.get(i).id.equals(v.id)) l.remove(i);
        l.add(0, v);
        while (l.size() > 300) l.remove(l.size() - 1);
        writeVideos("history", l);
    }

    public void removeHistory(String id) {
        List<Video> l = readVideos("history");
        for (int i = l.size() - 1; i >= 0; i--) if (l.get(i).id.equals(id)) l.remove(i);
        writeVideos("history", l);
    }

    public void clearHistory() { sp.edit().remove("history").apply(); }

    public List<Video> liked() { return readVideos("liked"); }

    public boolean isLiked(String id) {
        for (Video v : readVideos("liked")) if (v.id.equals(id)) return true;
        return false;
    }

    /** @return new liked state */
    public boolean toggleLike(Video v) {
        List<Video> l = readVideos("liked");
        for (int i = l.size() - 1; i >= 0; i--) {
            if (l.get(i).id.equals(v.id)) {
                l.remove(i);
                writeVideos("liked", l);
                return false;
            }
        }
        l.add(0, v);
        writeVideos("liked", l);
        return true;
    }

    // ---------- subscriptions ----------

    public List<Channel> subs() {
        List<Channel> out = new ArrayList<Channel>();
        try {
            JSONArray a = new JSONArray(sp.getString("subs", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o != null) out.add(Channel.fromJson(o));
            }
        } catch (Exception e) {
            // ignore
        }
        return out;
    }

    public boolean isSubscribed(String channelId) {
        if (channelId == null || channelId.isEmpty()) return false;
        for (Channel c : subs()) if (c.id.equals(channelId)) return true;
        return false;
    }

    /** @return new subscribed state */
    public boolean toggleSub(Channel ch) {
        List<Channel> l = subs();
        boolean now = true;
        for (int i = l.size() - 1; i >= 0; i--) {
            if (l.get(i).id.equals(ch.id)) { l.remove(i); now = false; }
        }
        if (now) l.add(0, ch);
        JSONArray a = new JSONArray();
        for (Channel c : l) a.put(c.toJson());
        sp.edit().putString("subs", a.toString()).apply();
        subsDirty = true;
        return now;
    }

    // ---------- search history ----------

    public List<String> searches() {
        List<String> out = new ArrayList<String>();
        try {
            JSONArray a = new JSONArray(sp.getString("searches", "[]"));
            for (int i = 0; i < a.length(); i++) out.add(a.optString(i));
        } catch (Exception e) {
            // ignore
        }
        return out;
    }

    public void addSearch(String q) {
        List<String> l = searches();
        for (int i = l.size() - 1; i >= 0; i--) if (l.get(i).equalsIgnoreCase(q)) l.remove(i);
        l.add(0, q);
        while (l.size() > 20) l.remove(l.size() - 1);
        JSONArray a = new JSONArray();
        for (String s : l) a.put(s);
        sp.edit().putString("searches", a.toString()).apply();
    }

    // ---------- settings ----------

    public int getInt(String key, int def) { return sp.getInt(key, def); }

    public void putInt(String key, int val) { sp.edit().putInt(key, val).apply(); }
}
