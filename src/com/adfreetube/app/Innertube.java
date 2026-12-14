package com.adfreetube.app;

import android.util.Xml;

import org.json.JSONArray;
import org.json.JSONObject;
import org.xmlpull.v1.XmlPullParser;

import java.io.IOException;
import java.io.StringReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Talks to YouTube's private InnerTube API (the one the official apps use).
 * If YouTube changes something, the client versions below are the first thing to update:
 * copy the current values from yt-dlp's yt_dlp/extractor/youtube/_base.py (INNERTUBE_CLIENTS).
 */
public class Innertube {

    // ------------------------------------------------------------------
    // Client identities
    // ------------------------------------------------------------------

    static class Client {
        final String name;
        final String version;
        final String ua;
        final String extras; // JSON merged into context.client
        final int id;        // X-YouTube-Client-Name, 0 = don't send

        Client(String name, String version, String ua, String extras, int id) {
            this.name = name;
            this.version = version;
            this.ua = ua;
            this.extras = extras;
            this.id = id;
        }
    }

    /** Used for search / browse / next (metadata only). */
    static final Client WEB = new Client("WEB", "2.20260708.00.00",
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36",
            null, 1);

    /** Used for /player (stream URLs). Tried in this order until one gives a working URL. */
    static final Client[] PLAYERS = {
            new Client("VISIONOS", "1.02",
                    "Mozilla/5.0 (Macintosh; Intel Mac OS X 15_7_3) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.0 Safari/605.1.15",
                    "{\"deviceMake\":\"Apple\",\"deviceModel\":\"RealityDevice17,1\",\"osName\":\"visionOS\",\"osVersion\":\"26.5.23O471\"}",
                    0),
            new Client("ANDROID_VR", "1.71.26",
                    "com.google.android.apps.youtube.vr.oculus/1.71.26 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip",
                    "{\"deviceMake\":\"Oculus\",\"deviceModel\":\"Quest 3\",\"androidSdkVersion\":32,\"osName\":\"Android\",\"osVersion\":\"12L\"}",
                    28),
            new Client("ANDROID", "21.02.35",
                    "com.google.android.youtube/21.02.35 (Linux; U; Android 11) gzip",
                    "{\"osName\":\"Android\",\"osVersion\":\"11\"}",
                    3),
            new Client("IOS", "21.02.3",
                    "com.google.ios.youtube/21.02.3 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)",
                    "{\"deviceMake\":\"Apple\",\"deviceModel\":\"iPhone16,2\",\"osName\":\"iPhone\",\"osVersion\":\"18.3.2.22D82\"}",
                    5)
    };

    public static String visitorData = null;

    private static String gl() {
        String c = Locale.getDefault().getCountry();
        return (c == null || c.length() != 2) ? "US" : c;
    }

    private static JSONObject body(Client c) throws Exception {
        JSONObject client = new JSONObject();
        client.put("clientName", c.name);
        client.put("clientVersion", c.version);
        client.put("hl", "en");
        client.put("gl", gl());
        if (c.extras != null) {
            JSONObject ex = new JSONObject(c.extras);
            Iterator<String> it = ex.keys();
            while (it.hasNext()) {
                String k = it.next();
                client.put(k, ex.get(k));
            }
        }
        if (visitorData != null) client.put("visitorData", visitorData);
        JSONObject context = new JSONObject();
        context.put("client", client);
        JSONObject root = new JSONObject();
        root.put("context", context);
        return root;
    }

    private static Map<String, String> hdr(String ua) {
        Map<String, String> h = new HashMap<String, String>();
        h.put("User-Agent", ua);
        return h;
    }

    private static JSONObject call(String endpoint, JSONObject body, Client c) throws Exception {
        Map<String, String> h = hdr(c.ua);
        h.put("Content-Type", "application/json");
        h.put("Origin", "https://www.youtube.com");
        if (c.id != 0) {
            h.put("X-YouTube-Client-Name", String.valueOf(c.id));
            h.put("X-YouTube-Client-Version", c.version);
        }
        if (visitorData != null) h.put("X-Goog-Visitor-Id", visitorData);
        String res = Net.request("https://www.youtube.com/youtubei/v1/" + endpoint + "?prettyPrint=false",
                "POST", body.toString(), h);
        JSONObject j = new JSONObject(res);
        JSONObject rc = j.optJSONObject("responseContext");
        if (rc != null && visitorData == null) {
            String vd = rc.optString("visitorData");
            if (!vd.isEmpty()) visitorData = vd;
        }
        return j;
    }

    // ------------------------------------------------------------------
    // Lists: search / home / channel / related / continuation
    // ------------------------------------------------------------------

    public static class Page {
        public List<Video> items = new ArrayList<Video>();
        public String token;
        public String endpoint = "browse";
        public JSONObject raw;
    }

    private static Page parsePage(JSONObject j, String exclude, String endpoint) {
        Page p = new Page();
        p.raw = j;
        p.endpoint = endpoint;
        Set<String> seen = new HashSet<String>();
        if (exclude != null) seen.add(exclude);
        collect(j, p.items, seen);
        JSONObject cont = findObj(j, "continuationItemRenderer");
        String t = cont == null ? "" : findString(cont, "token");
        p.token = t.isEmpty() ? null : t;
        return p;
    }

    public static Page search(String q) throws Exception {
        JSONObject b = body(WEB);
        b.put("query", q);
        b.put("params", "EgIQAQ==");
        return parsePage(call("search", b, WEB), null, "search");
    }

    public static Page home() throws Exception {
        try {
            JSONObject b = body(WEB);
            b.put("browseId", "FEwhat_to_watch");
            Page p = parsePage(call("browse", b, WEB), null, "browse");
            if (!p.items.isEmpty()) return p;
        } catch (Exception e) {
            // fall through to search
        }
        return search("trending");
    }

    public static Page related(String videoId) throws Exception {
        JSONObject b = body(WEB);
        b.put("videoId", videoId);
        return parsePage(call("next", b, WEB), videoId, "next");
    }

    public static Page more(String endpoint, String token) throws Exception {
        JSONObject b = body(WEB);
        b.put("continuation", token);
        return parsePage(call(endpoint, b, WEB), null, endpoint);
    }

    public static Page channel(String channelId) throws Exception {
        String[] params = { "EgZ2aWRlb3PyBgQKAjoA", "EgZ2aWRlb3M=" };
        Page first = null;
        for (String pr : params) {
            JSONObject b = body(WEB);
            b.put("browseId", channelId);
            b.put("params", pr);
            Page p = parsePage(call("browse", b, WEB), null, "browse");
            if (first == null) first = p;
            if (!p.items.isEmpty()) return p;
        }
        return first;
    }

    public static Channel channelMeta(JSONObject raw, String id) {
        Channel c = new Channel();
        c.id = id;
        JSONObject m = findObj(raw, "channelMetadataRenderer");
        if (m != null) {
            c.name = m.optString("title");
            c.avatar = lastThumb(m.optJSONObject("avatar"));
        }
        c.subs = findSubs(raw);
        return c;
    }

    public static String ownerAvatar(JSONObject raw) {
        JSONObject o = findObj(raw, "videoOwnerRenderer");
        if (o == null) return "";
        JSONObject t = o.optJSONObject("thumbnail");
        if (t == null) return "";
        JSONArray a = t.optJSONArray("thumbnails");
        if (a == null || a.length() == 0) return "";
        JSONObject f = a.optJSONObject(a.length() > 1 ? 1 : 0);
        return f == null ? "" : f.optString("url");
    }

    public static String ownerSubs(JSONObject raw) {
        JSONObject o = findObj(raw, "videoOwnerRenderer");
        if (o == null) return "";
        String s = text(o.opt("subscriberCountText"));
        return s.isEmpty() ? findSubs(o) : s;
    }

    public static List<String> suggest(String q) throws Exception {
        String url = "https://suggestqueries.google.com/complete/search?client=firefox&ds=yt&q="
                + URLEncoder.encode(q, "UTF-8");
        String r = Net.request(url, "GET", null, hdr(WEB.ua));
        JSONArray s = new JSONArray(r).getJSONArray(1);
        List<String> out = new ArrayList<String>();
        for (int i = 0; i < s.length() && i < 10; i++) out.add(s.getString(i));
        return out;
    }

    // ------------------------------------------------------------------
    // Channel RSS feed (public, no API) -> used for subscriptions
    // ------------------------------------------------------------------

    private static final ExecutorService FEED = Executors.newFixedThreadPool(6);

    public static List<Video> feed(String channelId) throws Exception {
        String url = "https://www.youtube.com/feeds/videos.xml?channel_id=" + channelId;
        String xml = Net.request(url, "GET", null, hdr(WEB.ua));
        XmlPullParser p = Xml.newPullParser();
        p.setInput(new StringReader(xml));
        List<Video> out = new ArrayList<Video>();
        Video cur = null;
        boolean inAuthor = false;
        String feedAuthor = "";
        int ev = p.getEventType();
        while (ev != XmlPullParser.END_DOCUMENT) {
            if (ev == XmlPullParser.START_TAG) {
                String n = p.getName();
                if ("entry".equals(n)) {
                    cur = new Video();
                    cur.channelId = channelId;
                } else if ("author".equals(n)) {
                    inAuthor = true;
                } else if ("name".equals(n) && inAuthor) {
                    String nm = p.nextText();
                    if (cur != null) cur.channel = nm; else feedAuthor = nm;
                } else if (cur != null) {
                    if ("yt:videoId".equals(n)) {
                        cur.id = p.nextText();
                    } else if ("title".equals(n)) {
                        cur.title = p.nextText();
                    } else if ("published".equals(n)) {
                        cur.publishedMs = parseDate(p.nextText());
                    } else if ("media:statistics".equals(n)) {
                        String v = p.getAttributeValue(null, "views");
                        long views = Util.parseLong(v == null ? "0" : v);
                        cur.views = Util.compact(views) + " views";
                    }
                }
            } else if (ev == XmlPullParser.END_TAG) {
                String n = p.getName();
                if ("author".equals(n)) {
                    inAuthor = false;
                } else if ("entry".equals(n) && cur != null) {
                    if (cur.channel.isEmpty()) cur.channel = feedAuthor;
                    cur.published = Util.ago(cur.publishedMs);
                    if (!cur.id.isEmpty()) out.add(cur);
                    cur = null;
                }
            }
            ev = p.next();
        }
        return out;
    }

    private static long parseDate(String s) {
        try {
            String t = s.replaceAll("([+-]\\d\\d):(\\d\\d)$", "$1$2");
            SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssZ", Locale.US);
            return f.parse(t).getTime();
        } catch (Exception e) {
            return 0;
        }
    }

    /** Latest videos of many channels, newest first. */
    public static List<Video> feeds(List<Channel> channels) throws Exception {
        List<Future<List<Video>>> fs = new ArrayList<Future<List<Video>>>();
        for (final Channel ch : channels) {
            fs.add(FEED.submit(new Callable<List<Video>>() {
                @Override public List<Video> call() throws Exception {
                    List<Video> l = feed(ch.id);
                    for (Video v : l) v.avatar = ch.avatar;
                    return l.size() > 6 ? new ArrayList<Video>(l.subList(0, 6)) : l;
                }
            }));
        }
        List<Video> all = new ArrayList<Video>();
        for (Future<List<Video>> f : fs) {
            try { all.addAll(f.get()); } catch (Exception e) { /* skip broken channel */ }
        }
        Collections.sort(all, new Comparator<Video>() {
            @Override public int compare(Video a, Video b) { return Long.compare(b.publishedMs, a.publishedMs); }
        });
        return all;
    }

    // ------------------------------------------------------------------
    // Player: get stream URLs
    // ------------------------------------------------------------------

    public static class Fmt {
        public int itag, height, fps, bitrate;
        public String url = "", mime = "", label = "";
    }

    public static class Stream {
        public String id = "", title = "", author = "", channelId = "", description = "", publishDate = "";
        public String ua = "", client = "", hls = null;
        public long views;
        public int lengthSec;
        public boolean live;
        public int clientIndex;
        public List<Fmt> muxed = new ArrayList<Fmt>();
        public List<Fmt> video = new ArrayList<Fmt>();
        public List<Fmt> audio = new ArrayList<Fmt>();

        public Fmt bestAudio() {
            Fmt best = null;
            for (Fmt f : audio) {
                if (best == null) { best = f; continue; }
                boolean a = f.mime.contains("mp4a");
                boolean b = best.mime.contains("mp4a");
                if (a && !b) best = f;
                else if (a == b && f.bitrate > best.bitrate) best = f;
            }
            return best;
        }

        public Fmt bestMuxed() {
            Fmt best = null;
            for (Fmt f : muxed) if (best == null || f.height > best.height) best = f;
            return best;
        }

        /** one video-only format per height, highest first (H.264 + 30fps preferred for old phones) */
        public List<Fmt> videoByHeight() {
            Map<Integer, Fmt> m = new TreeMap<Integer, Fmt>(Collections.reverseOrder());
            for (Fmt f : video) {
                if (f.height < 144) continue;
                Fmt cur = m.get(f.height);
                if (cur == null || better(f, cur)) m.put(f.height, f);
            }
            return new ArrayList<Fmt>(m.values());
        }

        private static boolean better(Fmt a, Fmt b) {
            boolean aa = a.mime.contains("avc1");
            boolean ba = b.mime.contains("avc1");
            if (aa != ba) return aa;
            if (a.fps != b.fps) return a.fps < b.fps;
            return a.bitrate > b.bitrate;
        }
    }

    public static Stream resolve(String id, int startIndex) throws Exception {
        String lastErr = "no stream";
        for (int i = startIndex; i < PLAYERS.length; i++) {
            Client c = PLAYERS[i];
            try {
                JSONObject b = body(c);
                b.put("videoId", id);
                b.put("contentCheckOk", true);
                b.put("racyCheckOk", true);
                JSONObject pc = new JSONObject();
                pc.put("html5Preference", "HTML5_PREF_WANTS");
                JSONObject pb = new JSONObject();
                pb.put("contentPlaybackContext", pc);
                b.put("playbackContext", pb);
                JSONObject r = call("player", b, c);
                JSONObject ps = r.optJSONObject("playabilityStatus");
                String status = ps == null ? "" : ps.optString("status");
                if (!"OK".equals(status)) {
                    lastErr = c.name + ": " + status + " " + (ps == null ? "" : ps.optString("reason"));
                    continue;
                }
                Stream s = parseStream(id, r, c, i);
                boolean any = s.hls != null || !s.muxed.isEmpty() || !s.video.isEmpty() || !s.audio.isEmpty();
                if (!any) { lastErr = c.name + ": no direct stream URLs"; continue; }
                if (s.hls == null && !probe(s)) { lastErr = c.name + ": stream URL rejected (403)"; continue; }
                return s;
            } catch (Exception e) {
                lastErr = c.name + ": " + e.getMessage();
            }
        }
        throw new IOException(lastErr);
    }

    private static Stream parseStream(String id, JSONObject r, Client c, int index) {
        Stream s = new Stream();
        s.id = id;
        s.ua = c.ua;
        s.client = c.name;
        s.clientIndex = index;
        JSONObject vd = r.optJSONObject("videoDetails");
        if (vd != null) {
            s.title = vd.optString("title");
            s.author = vd.optString("author");
            s.channelId = vd.optString("channelId");
            s.description = vd.optString("shortDescription");
            s.views = Util.parseLong(vd.optString("viewCount"));
            s.lengthSec = Util.parseInt(vd.optString("lengthSeconds"));
            s.live = vd.optBoolean("isLive") || vd.optBoolean("isLiveContent") && s.lengthSec == 0;
        }
        JSONObject mf = r.optJSONObject("microformat");
        JSONObject pmr = mf == null ? null : mf.optJSONObject("playerMicroformatRenderer");
        if (pmr != null) s.publishDate = pmr.optString("publishDate");
        JSONObject sd = r.optJSONObject("streamingData");
        if (sd == null) return s;
        String hls = sd.optString("hlsManifestUrl");
        if (!hls.isEmpty()) s.hls = hls;
        JSONArray f = sd.optJSONArray("formats");
        if (f != null) {
            for (int i = 0; i < f.length(); i++) {
                Fmt m = fmt(f.optJSONObject(i));
                if (m != null) s.muxed.add(m);
            }
        }
        JSONArray a = sd.optJSONArray("adaptiveFormats");
        if (a != null) {
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                Fmt m = fmt(o);
                if (m == null) continue;
                if (m.mime.startsWith("video/")) {
                    s.video.add(m);
                } else if (m.mime.startsWith("audio/")) {
                    JSONObject at = o.optJSONObject("audioTrack");
                    if (at != null && !at.optBoolean("audioIsDefault", true)) continue;
                    s.audio.add(m);
                }
            }
        }
        // VOD with direct formats: don't prefer HLS
        if (!s.muxed.isEmpty() || !s.video.isEmpty()) {
            if (!s.live) s.hls = null;
        }
        return s;
    }

    private static Fmt fmt(JSONObject o) {
        if (o == null) return null;
        String url = o.optString("url");
        if (url.isEmpty()) return null; // ciphered formats are not supported
        Fmt m = new Fmt();
        m.url = url;
        m.itag = o.optInt("itag");
        m.mime = o.optString("mimeType");
        m.height = o.optInt("height");
        m.fps = o.optInt("fps");
        m.bitrate = o.optInt("bitrate");
        m.label = o.optString("qualityLabel");
        if (m.height == 0 && !m.label.isEmpty()) {
            String digits = m.label.replaceAll("^(\\d+).*$", "$1");
            m.height = Util.parseInt(digits);
        }
        return m;
    }

    private static boolean probe(Stream s) {
        String url = null;
        if (!s.muxed.isEmpty()) url = s.muxed.get(0).url;
        else if (s.bestAudio() != null) url = s.bestAudio().url;
        else if (!s.video.isEmpty()) url = s.video.get(0).url;
        if (url == null) return false;
        try {
            HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(8000);
            c.setReadTimeout(8000);
            c.setRequestProperty("User-Agent", s.ua);
            c.setRequestProperty("Range", "bytes=0-1");
            int code = c.getResponseCode();
            c.disconnect();
            return code == 200 || code == 206;
        } catch (Exception e) {
            return false;
        }
    }

    // ------------------------------------------------------------------
    // JSON walking helpers (YouTube's JSON layout changes often, so we search by key name)
    // ------------------------------------------------------------------

    static Object findNode(Object node, String key) {
        if (node instanceof JSONObject) {
            JSONObject o = (JSONObject) node;
            if (o.has(key)) return o.opt(key);
            Iterator<String> it = o.keys();
            while (it.hasNext()) {
                Object r = findNode(o.opt(it.next()), key);
                if (r != null) return r;
            }
        } else if (node instanceof JSONArray) {
            JSONArray a = (JSONArray) node;
            for (int i = 0; i < a.length(); i++) {
                Object r = findNode(a.opt(i), key);
                if (r != null) return r;
            }
        }
        return null;
    }

    static JSONObject findObj(Object node, String key) {
        Object r = findNode(node, key);
        return r instanceof JSONObject ? (JSONObject) r : null;
    }

    static String findString(Object node, String key) {
        Object r = findNode(node, key);
        return r instanceof String ? (String) r : "";
    }

    static String findSubs(Object node) {
        if (node instanceof String) {
            String s = (String) node;
            if (s.length() < 40 && s.matches("(?i)^[\\d.,]+\\s?[KMB]?\\s+subscribers?$")) return s;
            return "";
        }
        if (node instanceof JSONObject) {
            JSONObject o = (JSONObject) node;
            Iterator<String> it = o.keys();
            while (it.hasNext()) {
                String r = findSubs(o.opt(it.next()));
                if (!r.isEmpty()) return r;
            }
        } else if (node instanceof JSONArray) {
            JSONArray a = (JSONArray) node;
            for (int i = 0; i < a.length(); i++) {
                String r = findSubs(a.opt(i));
                if (!r.isEmpty()) return r;
            }
        }
        return "";
    }

    static String text(Object o) {
        if (o instanceof String) return (String) o;
        if (!(o instanceof JSONObject)) return "";
        JSONObject j = (JSONObject) o;
        String s = j.optString("simpleText");
        if (!s.isEmpty()) return s;
        JSONArray runs = j.optJSONArray("runs");
        if (runs != null) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < runs.length(); i++) {
                JSONObject r = runs.optJSONObject(i);
                if (r != null) sb.append(r.optString("text"));
            }
            return sb.toString();
        }
        return j.optString("content");
    }

    private static JSONObject pick(JSONObject o, String... keys) {
        for (String k : keys) {
            JSONObject v = o.optJSONObject(k);
            if (v != null) return v;
        }
        return null;
    }

    private static JSONObject path(JSONObject o, String... keys) {
        JSONObject cur = o;
        for (String k : keys) {
            if (cur == null) return null;
            cur = cur.optJSONObject(k);
        }
        return cur;
    }

    private static String lastThumb(JSONObject t) {
        if (t == null) return "";
        JSONArray a = t.optJSONArray("thumbnails");
        if (a == null || a.length() == 0) return "";
        JSONObject l = a.optJSONObject(a.length() - 1);
        return l == null ? "" : l.optString("url");
    }

    // ------------------------------------------------------------------
    // Extract videos from any response
    // ------------------------------------------------------------------

    private static void collect(Object node, List<Video> out, Set<String> seen) {
        if (node instanceof JSONArray) {
            JSONArray a = (JSONArray) node;
            for (int i = 0; i < a.length(); i++) collect(a.opt(i), out, seen);
            return;
        }
        if (!(node instanceof JSONObject)) return;
        JSONObject o = (JSONObject) node;
        Iterator<String> it = o.keys();
        while (it.hasNext()) {
            String k = it.next();
            Object v = o.opt(k);
            if (!(v instanceof JSONObject)) {
                if (v instanceof JSONArray) collect(v, out, seen);
                continue;
            }
            JSONObject jv = (JSONObject) v;
            Video vid = null;
            boolean handled = false;
            if (k.equals("videoRenderer") || k.equals("compactVideoRenderer") || k.equals("gridVideoRenderer")
                    || k.equals("playlistVideoRenderer")) {
                vid = classic(jv);
                handled = true;
            } else if (k.equals("lockupViewModel")) {
                vid = lockup(jv);
                handled = true;
            } else if (k.equals("reelItemRenderer") || k.equals("shortsLockupViewModel")) {
                handled = true; // skip Shorts
            }
            if (handled) {
                if (vid != null && !vid.id.isEmpty() && seen.add(vid.id)) out.add(vid);
            } else {
                collect(jv, out, seen);
            }
        }
    }

    private static Video classic(JSONObject o) {
        String id = o.optString("videoId");
        if (id.isEmpty()) return null;
        Video v = new Video();
        v.id = id;
        v.title = text(o.opt("title"));
        if (v.title.isEmpty()) return null;
        JSONObject by = pick(o, "ownerText", "longBylineText", "shortBylineText");
        if (by != null) {
            v.channel = text(by);
            v.channelId = findString(by, "browseId");
        }
        v.views = text(o.opt("viewCountText"));
        if (v.views.isEmpty()) v.views = text(o.opt("shortViewCountText"));
        v.published = text(o.opt("publishedTimeText"));
        v.duration = text(o.opt("lengthText"));
        if (v.duration.isEmpty()) {
            JSONObject ov = findObj(o.opt("thumbnailOverlays"), "thumbnailOverlayTimeStatusRenderer");
            if (ov != null) v.duration = text(ov.opt("text"));
        }
        v.thumb = lastThumb(o.optJSONObject("thumbnail"));
        JSONObject ct = o.optJSONObject("channelThumbnailSupportedRenderers");
        if (ct != null) v.avatar = findString(ct, "url");
        return v;
    }

    private static Video lockup(JSONObject o) {
        if (!"LOCKUP_CONTENT_TYPE_VIDEO".equals(o.optString("contentType"))) return null;
        String id = o.optString("contentId");
        if (id.isEmpty()) return null;
        JSONObject meta = path(o, "metadata", "lockupMetadataViewModel");
        if (meta == null) return null;
        Video v = new Video();
        v.id = id;
        JSONObject t = meta.optJSONObject("title");
        v.title = t == null ? "" : t.optString("content");
        if (v.title.isEmpty()) return null;

        List<List<String>> rows = new ArrayList<List<String>>();
        JSONObject cm = path(meta, "metadata", "contentMetadataViewModel");
        JSONArray ra = cm == null ? null : cm.optJSONArray("metadataRows");
        if (ra != null) {
            for (int i = 0; i < ra.length(); i++) {
                JSONObject row = ra.optJSONObject(i);
                JSONArray parts = row == null ? null : row.optJSONArray("metadataParts");
                List<String> texts = new ArrayList<String>();
                if (parts != null) {
                    for (int j = 0; j < parts.length(); j++) {
                        JSONObject p = parts.optJSONObject(j);
                        JSONObject pt = p == null ? null : p.optJSONObject("text");
                        if (pt != null && !pt.optString("content").isEmpty()) texts.add(pt.optString("content"));
                    }
                }
                rows.add(texts);
            }
        }
        if (rows.size() >= 2) {
            if (!rows.get(0).isEmpty()) v.channel = rows.get(0).get(0);
            List<String> r1 = rows.get(1);
            if (r1.size() > 0) v.views = r1.get(0);
            if (r1.size() > 1) v.published = r1.get(1);
        } else if (rows.size() == 1 && !rows.get(0).isEmpty()) {
            v.views = rows.get(0).get(0);
        }
        v.channelId = findString(meta, "browseId");
        JSONObject img = meta.optJSONObject("image");
        if (img != null) v.avatar = findString(img, "url");

        JSONObject ci = o.optJSONObject("contentImage");
        if (ci != null) {
            String d = findString(ci, "text");
            if (d.matches("^[0-9:]+$") || d.equalsIgnoreCase("LIVE")) v.duration = d;
            JSONObject im = findObj(ci, "image");
            JSONArray src = im == null ? null : im.optJSONArray("sources");
            if (src != null && src.length() > 0) {
                JSONObject l = src.optJSONObject(src.length() - 1);
                if (l != null) v.thumb = l.optString("url");
            }
        }
        return v;
    }
}
