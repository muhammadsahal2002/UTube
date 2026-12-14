package com.adfreetube.app;

import org.json.JSONObject;

public class Video {
    public String id = "";
    public String title = "";
    public String channel = "";
    public String channelId = "";
    public String views = "";
    public String published = "";
    public String duration = "";
    public String thumb = "";
    public String avatar = "";
    public long publishedMs = 0;

    public String thumbUrl() {
        if (thumb != null && !thumb.isEmpty()) return thumb;
        return "https://i.ytimg.com/vi/" + id + "/mqdefault.jpg";
    }

    /** "Channel · 1.2M views · 3 days ago" */
    public String sub() {
        StringBuilder sb = new StringBuilder();
        String[] parts = { channel, views, published };
        for (String p : parts) {
            if (p == null || p.isEmpty()) continue;
            if (sb.length() > 0) sb.append(" \u00b7 ");
            sb.append(p);
        }
        return sb.toString();
    }

    public String link() {
        return "https://youtu.be/" + id;
    }

    public JSONObject toJson() {
        JSONObject o = new JSONObject();
        try {
            o.put("id", id);
            o.put("title", title);
            o.put("channel", channel);
            o.put("channelId", channelId);
            o.put("views", views);
            o.put("published", published);
            o.put("duration", duration);
            o.put("thumb", thumb);
            o.put("avatar", avatar);
            o.put("publishedMs", publishedMs);
        } catch (Exception e) {
            // ignore
        }
        return o;
    }

    public static Video fromJson(JSONObject o) {
        Video v = new Video();
        v.id = o.optString("id");
        v.title = o.optString("title");
        v.channel = o.optString("channel");
        v.channelId = o.optString("channelId");
        v.views = o.optString("views");
        v.published = o.optString("published");
        v.duration = o.optString("duration");
        v.thumb = o.optString("thumb");
        v.avatar = o.optString("avatar");
        v.publishedMs = o.optLong("publishedMs");
        return v;
    }
}
