package com.adfreetube.app;

import org.json.JSONObject;

public class Channel {
    public String id = "";
    public String name = "";
    public String avatar = "";
    public String subs = "";

    public Channel() { }

    public Channel(String id, String name, String avatar) {
        this.id = id == null ? "" : id;
        this.name = name == null ? "" : name;
        this.avatar = avatar == null ? "" : avatar;
    }

    public JSONObject toJson() {
        JSONObject o = new JSONObject();
        try {
            o.put("id", id);
            o.put("name", name);
            o.put("avatar", avatar);
        } catch (Exception e) {
            // ignore
        }
        return o;
    }

    public static Channel fromJson(JSONObject o) {
        return new Channel(o.optString("id"), o.optString("name"), o.optString("avatar"));
    }
}
