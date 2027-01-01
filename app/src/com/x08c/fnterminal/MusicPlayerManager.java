package com.x08c.fnterminal;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.MediaPlayer;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.util.LruCache;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 飞牛音乐原生播放器：直接调用 fnOS 音乐服务 API，支持登录、曲库、歌单、封面、歌词、
 * MediaPlayer 播放与 MediaSession（蓝牙/媒体键控制）。
 */
public class MusicPlayerManager {

    public static class Track {
        public String guid = "";
        public String title = "未知歌曲";
        public String artist = "";
        public String album = "";
        public String releaseDate = "";
        public String coverId = "";
        public long durationMs = 0;
        public boolean isFavorite = false;
        public String source = "fnos";   // fnos | netease
        public int sampleRate = 0;
        public int bitDepth = 0;
        public String codec = "";
        public long nid = 0;             // 网易云歌曲 id
        public String picUrl = "";       // 网易云封面地址

        public String key() {
            return guid + "|" + title;
        }
    }

    public static class Playlist {
        public String guid = "";
        public String name = "";
        public String coverId = "";
        public int trackCount = 0;
    }

    public static class Album {
        public String guid = "";
        public String name = "";
        public String artist = "";
        public String coverId = "";
        public String releaseDate = "";
        public int trackCount = 0;
    }

    public static class Artist {
        public String guid = "";
        public String name = "";
        public String coverId = "";
        public int trackCount = 0;
        public int albumCount = 0;
    }

    public static class LyricLine {
        public long t;
        public String text;
        public LyricLine(long t, String s) { this.t = t; this.text = s; }
    }

    public interface Callback {
        void onDone(boolean ok, String message);
    }

    public interface TrackListCallback {
        void onDone(List<Track> list, String error);
    }

    public interface PlaylistListCallback {
        void onDone(List<Playlist> list, String error);
    }

    public interface AlbumListCallback {
        void onDone(List<Album> list, String error);
    }

    public interface ArtistListCallback {
        void onDone(List<Artist> list, String error);
    }

    public interface CoverCallback {
        void onCover(Bitmap bmp);
    }

    public static final int MODE_ORDER = 0;
    public static final int MODE_LOOP_ALL = 1;
    public static final int MODE_SINGLE = 2;
    public static final int MODE_SHUFFLE = 3;

    private static MusicPlayerManager instance;

    public static synchronized MusicPlayerManager get(Context ctx) {
        if (instance == null) instance = new MusicPlayerManager(ctx.getApplicationContext());
        return instance;
    }

    private final Context ctx;
    private final SharedPreferences prefs;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final LruCache<String, Bitmap> coverCache = new LruCache<String, Bitmap>(18 * 1024 * 1024) {
        @Override
        protected int sizeOf(String key, Bitmap value) {
            return value == null ? 0 : value.getByteCount() / 1024;
        }
    };
    private final HashMap<String, Boolean> coverLoading = new HashMap<String, Boolean>();

    private MediaPlayer mp;
    private MediaSession session;
    private AudioManager audioManager;
    private AudioFocusRequest focusRequest;

    public volatile boolean loggedIn = false;
    public volatile boolean loadingLibrary = false;
    public volatile boolean preparing = false;
    public volatile boolean playing = false;
    public volatile String status = "";
    public volatile String username = "";
    public volatile List<Track> tracks = Collections.emptyList();
    public volatile List<Playlist> playlists = Collections.emptyList();
    public volatile List<Track> queue = Collections.emptyList();
    public volatile int index = -1;
    public volatile int durationMs = 0;
    public volatile int mode = MODE_LOOP_ALL;
    private int completionRetries = 0;
    private int resumePosMs = 0;
    private int loadSeq = 0;
    private AudioCacheServer cacheServer;
    private volatile List<LyricLine> lyrics = Collections.emptyList();
    private String token = "";
    private boolean pausedByFocus = false;

    private MusicPlayerManager(Context c) {
        ctx = c;
        prefs = ctx.getSharedPreferences("fnterm", Context.MODE_PRIVATE);
        token = prefs.getString("music_token", "");
        username = prefs.getString("music_user", "");
        audioManager = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
        setupSession();
        if (!token.isEmpty()) {
            loggedIn = true;
            loadLibrary(null);
        }
    }

    public SharedPreferences prefs() {
        return prefs;
    }

    public String baseUrl() {
        String b = prefs.getString("music_url", "http://192.168.1.10:5666").trim();
        if (b.isEmpty()) b = "http://192.168.1.10:5666";
        if (!b.startsWith("http://") && !b.startsWith("https://")) b = "http://" + b;
        while (b.endsWith("/")) b = b.substring(0, b.length() - 1);
        if (b.endsWith("/music")) b = b.substring(0, b.length() - 6);
        return b;
    }

    private String api() {
        return baseUrl() + "/music/api/v1/";
    }

    public String ncmBase() {
        String b = prefs.getString("ncm_url", "http://192.168.1.10:3010").trim();
        if (b.isEmpty()) b = "http://192.168.1.10:3010";
        if (!b.startsWith("http://") && !b.startsWith("https://")) b = "http://" + b;
        while (b.endsWith("/")) b = b.substring(0, b.length() - 1);
        return b;
    }

    public String ncmCookie() {
        return prefs.getString("ncm_cookie", "");
    }

    public boolean neteaseLoggedIn() {
        return !ncmCookie().isEmpty();
    }

    public void setNeteaseCookie(String cookie) {
        prefs.edit().putString("ncm_cookie", cookie == null ? "" : cookie).apply();
    }

    public void clearNeteaseCookie() {
        prefs.edit().remove("ncm_cookie").apply();
    }

    // ------------------------- 网易云扫码登录 -------------------------
    public interface NcmQrCallback {
        void onQr(String qrDataUrl);
        void onStatus(String message, int code);
    }

    private int ncmQrSeq = 0;

    public void cancelNcmQrLogin() { ncmQrSeq++; }

    /** 向桥接请求二维码 key 与 base64 PNG，并轮询扫码状态，成功后自动保存 Cookie。 */
    public void startNcmQrLogin(final NcmQrCallback cb) {
        final int seq = ++ncmQrSeq;
        io.execute(new Runnable() {
            @Override public void run() {
                try {
                    String ts = String.valueOf(System.currentTimeMillis());
                    JSONObject kr = new JSONObject(ncmGet("/login/qr/key?timestamp=" + ts));
                    String key = kr.optJSONObject("data") == null ? "" : kr.getJSONObject("data").optString("unikey", "");
                    if (key.isEmpty()) throw new Exception("未获取到二维码 key");
                    JSONObject qr = new JSONObject(ncmGet("/login/qr/create?key=" + enc(key) + "&qrimg=true&timestamp=" + ts));
                    final String img = qr.optJSONObject("data") == null ? "" : qr.getJSONObject("data").optString("qrimg", "");
                    if (img.isEmpty()) throw new Exception("二维码图片为空");
                    main.post(new Runnable() { @Override public void run() { if (seq == ncmQrSeq) cb.onQr(img); } });
                    long deadline = System.currentTimeMillis() + 180000L;
                    int lastCode = -1;
                    while (seq == ncmQrSeq && System.currentTimeMillis() < deadline) {
                        try { Thread.sleep(1800); } catch (InterruptedException ie) { break; }
                        if (seq != ncmQrSeq) break;
                        String[] res = ncmQrCheck(key, ts);
                        final int code = Integer.parseInt(res[0]);
                        final String msg = res[1];
                        final String cookie = res[2];
                        if (code == 803) {
                            if (!cookie.isEmpty()) {
                                setNeteaseCookie(cookie);
                                main.post(new Runnable() { @Override public void run() {
                                    if (seq == ncmQrSeq) cb.onStatus("登录成功", 803);
                                }});
                            } else {
                                main.post(new Runnable() { @Override public void run() {
                                    if (seq == ncmQrSeq) cb.onStatus("登录成功但未拿到 Cookie，请重试", 803);
                                }});
                            }
                            break;
                        } else if (code == 800) {
                            main.post(new Runnable() { @Override public void run() {
                                if (seq == ncmQrSeq) cb.onStatus("二维码已过期，请点刷新", 800);
                            }});
                            break;
                        } else if (code != lastCode) {
                            lastCode = code;
                            final String text = code == 802 ? "已扫码，请在手机上确认登录" : (msg.isEmpty() ? "请使用网易云音乐 App 扫码" : msg);
                            main.post(new Runnable() { @Override public void run() {
                                if (seq == ncmQrSeq) cb.onStatus(text, code);
                            }});
                        }
                    }
                } catch (final Exception e) {
                    main.post(new Runnable() { @Override public void run() {
                        if (seq == ncmQrSeq) cb.onStatus("获取二维码失败：" + friendly(e), -1);
                    }});
                }
            }
        });
    }

    /** 返回 {code, message, cookie}；cookie 同时尝试从响应体 cookie 字段与 Set-Cookie 头中合并。 */
    private String[] ncmQrCheck(String key, String ts) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(ncmBase() + "/login/qr/check?key=" + enc(key) + "&timestamp=" + ts).openConnection();
        c.setConnectTimeout(5000);
        c.setReadTimeout(12000);
        c.setRequestProperty("User-Agent", "Mozilla/5.0");
        int code = c.getResponseCode();
        InputStream is = (code >= 200 && code < 400) ? c.getInputStream() : c.getErrorStream();
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        if (is != null) {
            byte[] buf = new byte[4096];
            int n;
            while ((n = is.read(buf)) > 0) bo.write(buf, 0, n);
            is.close();
        }
        StringBuilder headerCookie = new StringBuilder();
        Map<String, List<String>> hf = c.getHeaderFields();
        if (hf != null) {
            for (Map.Entry<String, List<String>> e : hf.entrySet()) {
                if (e.getKey() == null || !e.getKey().equalsIgnoreCase("Set-Cookie") || e.getValue() == null) continue;
                for (String v : e.getValue()) {
                    int semi = v.indexOf(';');
                    String kv = (semi >= 0 ? v.substring(0, semi) : v).trim();
                    if (kv.contains("=")) {
                        if (headerCookie.length() > 0) headerCookie.append("; ");
                        headerCookie.append(kv);
                    }
                }
            }
        }
        c.disconnect();
        if (code < 200 || code >= 300) throw new Exception("网易云桥接 HTTP " + code);
        JSONObject j = new JSONObject(new String(bo.toByteArray(), "UTF-8"));
        int cc = j.optInt("code", 0);
        String msg = j.optString("message", "");
        String cookie = j.optString("cookie", "");
        if (cookie.isEmpty() && cc == 803) cookie = headerCookie.toString();
        return new String[]{String.valueOf(cc), msg, cookie};
    }

    private String ncmGet(String path) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(ncmBase() + path).openConnection();
        c.setConnectTimeout(5000);
        c.setReadTimeout(15000);
        c.setRequestProperty("User-Agent", "Mozilla/5.0");
        int code = c.getResponseCode();
        InputStream is = (code >= 200 && code < 400) ? c.getInputStream() : c.getErrorStream();
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        if (is != null) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = is.read(buf)) > 0) bo.write(buf, 0, n);
            is.close();
        }
        c.disconnect();
        if (code < 200 || code >= 300) throw new Exception("网易云桥接 HTTP " + code);
        return new String(bo.toByteArray(), "UTF-8");
    }

    /** 搜索网易云歌曲（VIP 曲目需要已保存的 cookie 才能完整播放）。 */
    public void searchNetease(final String keyword, final TrackListCallback cb) {
        io.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    String ts = String.valueOf(System.currentTimeMillis());
                    JSONObject root = new JSONObject(ncmGet("/search?keywords=" + enc(keyword) + "&limit=30&type=1&timestamp=" + ts));
                    JSONObject result = root.optJSONObject("result");
                    JSONArray songs = result == null ? null : result.optJSONArray("songs");
                    List<Track> list = new ArrayList<Track>();
                    if (songs != null) {
                        for (int i = 0; i < songs.length(); i++) {
                            JSONObject o = songs.optJSONObject(i);
                            if (o == null) continue;
                            Track t = new Track();
                            t.source = "netease";
                            t.nid = o.optLong("id", 0);
                            t.guid = "ne_" + t.nid;
                            t.title = o.optString("name", "未知歌曲");
                            StringBuilder sb = new StringBuilder();
                            JSONArray ar = o.optJSONArray("artists");
                            if (ar == null) ar = o.optJSONArray("ar");
                            if (ar != null) {
                                for (int k = 0; k < ar.length(); k++) {
                                    JSONObject a = ar.optJSONObject(k);
                                    if (a == null) continue;
                                    String nm = a.optString("name", "");
                                    if (nm.isEmpty()) continue;
                                    if (sb.length() > 0) sb.append(" / ");
                                    sb.append(nm);
                                }
                            }
                            t.artist = sb.toString();
                            JSONObject al = o.optJSONObject("album");
                            if (al == null) al = o.optJSONObject("al");
                            if (al != null) {
                                t.album = al.optString("name", "");
                                t.picUrl = al.optString("picUrl", "");
                                t.releaseDate = fmtReleaseMs(al.optLong("publishTime", 0));
                            }
                            t.coverId = t.picUrl;
                            long dt = o.optLong("duration", 0);
                            if (dt <= 0) dt = o.optLong("dt", 0);
                            t.durationMs = dt;
                            list.add(t);
                        }
                    }
                    final List<Track> out = list;
                    main.post(new Runnable() { public void run() { cb.onDone(out, null); } });
                } catch (final Exception e) {
                    main.post(new Runnable() { public void run() { cb.onDone(null, friendly(e)); } });
                }
            }
        });
    }

    private static Track parseNeteaseTrack(JSONObject o) {
        Track t = new Track();
        t.source = "netease";
        t.nid = o.optLong("id", 0);
        t.guid = "ne_" + t.nid;
        t.title = o.optString("name", "未知歌曲");
        StringBuilder sb = new StringBuilder();
        JSONArray ar = o.optJSONArray("ar");
        if (ar == null) ar = o.optJSONArray("artists");
        if (ar != null) {
            for (int k = 0; k < ar.length(); k++) {
                JSONObject a = ar.optJSONObject(k);
                if (a == null) continue;
                String nm = a.optString("name", "");
                if (nm.isEmpty()) continue;
                if (sb.length() > 0) sb.append(" / ");
                sb.append(nm);
            }
        }
        t.artist = sb.toString();
        JSONObject al = o.optJSONObject("al");
        if (al == null) al = o.optJSONObject("album");
        if (al != null) {
            t.album = al.optString("name", "");
            t.picUrl = al.optString("picUrl", "");
            t.releaseDate = fmtReleaseMs(al.optLong("publishTime", 0));
        }
        t.coverId = t.picUrl;
        long dt = o.optLong("dt", 0);
        if (dt <= 0) dt = o.optLong("duration", 0);
        t.durationMs = dt;
        t.isFavorite = false;
        return t;
    }

    /** 网易云每日推荐（30 首）。 */
    public void loadNeteaseDaily(final TrackListCallback cb) {
        io.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    String cookie = ncmCookie();
                    if (cookie.isEmpty()) throw new Exception("请先在曲库右上角扫码登录网易云账号");
                    JSONObject root = new JSONObject(ncmGet("/recommend/songs?cookie=" + enc(cookie) + "&timestamp=" + System.currentTimeMillis()));
                    JSONObject data = root.optJSONObject("data");
                    JSONArray songs = data == null ? null : data.optJSONArray("dailySongs");
                    List<Track> list = new ArrayList<Track>();
                    if (songs != null) {
                        for (int i = 0; i < songs.length(); i++) {
                            JSONObject o = songs.optJSONObject(i);
                            if (o != null) list.add(parseNeteaseTrack(o));
                        }
                    }
                    final List<Track> out = list;
                    main.post(new Runnable() { public void run() { cb.onDone(out, null); } });
                } catch (final Exception e) {
                    main.post(new Runnable() { public void run() { cb.onDone(null, friendly(e)); } });
                }
            }
        });
    }

    /** 我创建的网易云歌单（通过 /user/account 拿 uid，再 /user/playlist 过滤 userId）。 */
    public void loadNeteasePlaylists(final PlaylistListCallback cb) {
        io.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    String cookie = ncmCookie();
                    if (cookie.isEmpty()) throw new Exception("请先在曲库右上角扫码登录网易云账号");
                    long uid = prefs.getLong("ncm_uid", 0);
                    if (uid <= 0) {
                        JSONObject acc = new JSONObject(ncmGet("/user/account?cookie=" + enc(cookie) + "&timestamp=" + System.currentTimeMillis()));
                        JSONObject account = acc.optJSONObject("account");
                        JSONObject profile = acc.optJSONObject("profile");
                        if (account != null) uid = account.optLong("id", 0);
                        if (uid <= 0 && profile != null) uid = profile.optLong("userId", 0);
                        if (uid > 0) prefs.edit().putLong("ncm_uid", uid).commit();
                    }
                    if (uid <= 0) throw new Exception("无法获取网易云用户信息");
                    JSONObject root = new JSONObject(ncmGet("/user/playlist?uid=" + uid + "&limit=50&offset=0&cookie=" + enc(cookie) + "&timestamp=" + System.currentTimeMillis()));
                    JSONArray arr = root.optJSONArray("playlist");
                    List<Playlist> list = new ArrayList<Playlist>();
                    if (arr != null) {
                        for (int i = 0; i < arr.length(); i++) {
                            JSONObject o = arr.optJSONObject(i);
                            if (o == null) continue;
                            long owner = o.optLong("userId", 0);
                            JSONObject creator = o.optJSONObject("creator");
                            if (owner <= 0 && creator != null) owner = creator.optLong("userId", 0);
                            if (owner != uid) continue; // 只要“我创建的”歌单
                            Playlist p = new Playlist();
                            p.guid = String.valueOf(o.optLong("id", 0));
                            p.name = o.optString("name", "歌单");
                            p.coverId = o.optString("coverImgUrl", "");
                            p.trackCount = o.optInt("trackCount", 0);
                            list.add(p);
                        }
                    }
                    final List<Playlist> out = list;
                    main.post(new Runnable() { public void run() { cb.onDone(out, null); } });
                } catch (final Exception e) {
                    main.post(new Runnable() { public void run() { cb.onDone(null, friendly(e)); } });
                }
            }
        });
    }

    /** 某个网易云歌单的全部歌曲。 */
    public void loadNeteasePlaylistTracks(final Playlist p, final TrackListCallback cb) {
        io.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    String cookie = ncmCookie();
                    JSONObject root = new JSONObject(ncmGet("/playlist/track/all?id=" + enc(p.guid) + "&limit=300&offset=0&cookie=" + enc(cookie) + "&timestamp=" + System.currentTimeMillis()));
                    JSONArray songs = root.optJSONArray("songs");
                    List<Track> list = new ArrayList<Track>();
                    if (songs != null) {
                        for (int i = 0; i < songs.length(); i++) {
                            JSONObject o = songs.optJSONObject(i);
                            if (o != null) list.add(parseNeteaseTrack(o));
                        }
                    }
                    final List<Track> out = list;
                    main.post(new Runnable() { public void run() { cb.onDone(out, null); } });
                } catch (final Exception e) {
                    main.post(new Runnable() { public void run() { cb.onDone(null, friendly(e)); } });
                }
            }
        });
    }

    /** 飞牛音乐：专辑列表。 */
    public void loadAlbums(final AlbumListCallback cb) {
        io.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    JSONObject td = apiGet("album/list?page=1&size=200&sort=newTrackAddedAt,desc");
                    JSONArray la = td.optJSONArray("list");
                    List<Album> out = new ArrayList<Album>();
                    if (la != null) {
                        for (int i = 0; i < la.length(); i++) {
                            JSONObject o = la.optJSONObject(i);
                            if (o == null) continue;
                            Album a = new Album();
                            a.guid = o.optString("guid", "");
                            a.name = o.optString("name", "未知专辑");
                            a.coverId = o.optString("coverId", "");
                            a.trackCount = o.optInt("trackCount", 0);
                            a.releaseDate = o.optString("releaseDate", "");
                            StringBuilder sb = new StringBuilder();
                            JSONArray ar = o.optJSONArray("artists");
                            if (ar != null) {
                                for (int k = 0; k < ar.length(); k++) {
                                    JSONObject x = ar.optJSONObject(k);
                                    if (x == null) continue;
                                    String nm = x.optString("name", "");
                                    if (nm.isEmpty()) continue;
                                    if (sb.length() > 0) sb.append(" / ");
                                    sb.append(nm);
                                }
                            }
                            a.artist = sb.toString();
                            out.add(a);
                        }
                    }
                    final List<Album> result = out;
                    main.post(new Runnable() { public void run() { cb.onDone(result, null); } });
                } catch (final Exception e) {
                    main.post(new Runnable() { public void run() { cb.onDone(null, friendly(e)); } });
                }
            }
        });
    }

    /** 飞牛音乐：歌手列表（按曲目数排序）。 */
    public void loadArtists(final ArtistListCallback cb) {
        io.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    JSONObject td = apiGet("artist/list?page=1&size=100&sort=trackCount,desc");
                    JSONArray la = td.optJSONArray("list");
                    List<Artist> out = new ArrayList<Artist>();
                    if (la != null) {
                        for (int i = 0; i < la.length(); i++) {
                            JSONObject o = la.optJSONObject(i);
                            if (o == null) continue;
                            Artist a = new Artist();
                            a.guid = o.optString("guid", "");
                            a.name = o.optString("name", "未知歌手");
                            a.coverId = o.optString("coverId", "");
                            a.trackCount = o.optInt("trackCount", 0);
                            a.albumCount = o.optInt("albumCount", 0);
                            out.add(a);
                        }
                    }
                    final List<Artist> result = out;
                    main.post(new Runnable() { public void run() { cb.onDone(result, null); } });
                } catch (final Exception e) {
                    main.post(new Runnable() { public void run() { cb.onDone(null, friendly(e)); } });
                }
            }
        });
    }

    /** 飞牛音乐：某个歌手名下的专辑列表。 */
    public void loadArtistAlbums(final Artist artist, final AlbumListCallback cb) {
        io.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    JSONObject td = apiGet("album/artist-detail/list?artistGUID=" + enc(artist.guid)
                            + "&page=1&size=100&sort=newTrackAddedAt,desc");
                    JSONArray la = td.optJSONArray("list");
                    List<Album> out = new ArrayList<Album>();
                    if (la != null) {
                        for (int i = 0; i < la.length(); i++) {
                            JSONObject o = la.optJSONObject(i);
                            if (o == null) continue;
                            Album a = new Album();
                            a.guid = o.optString("guid", "");
                            a.name = o.optString("name", "未知专辑");
                            a.coverId = o.optString("coverId", "");
                            a.trackCount = o.optInt("trackCount", 0);
                            a.releaseDate = o.optString("releaseDate", "");
                            StringBuilder sb = new StringBuilder();
                            JSONArray ar = o.optJSONArray("artists");
                            if (ar != null) {
                                for (int k = 0; k < ar.length(); k++) {
                                    JSONObject x = ar.optJSONObject(k);
                                    if (x == null) continue;
                                    String nm = x.optString("name", "");
                                    if (nm.isEmpty()) continue;
                                    if (sb.length() > 0) sb.append(" / ");
                                    sb.append(nm);
                                }
                            }
                            if (sb.length() == 0) sb.append(artist.name);
                            a.artist = sb.toString();
                            out.add(a);
                        }
                    }
                    final List<Album> result = out;
                    main.post(new Runnable() { public void run() { cb.onDone(result, null); } });
                } catch (final Exception e) {
                    main.post(new Runnable() { public void run() { cb.onDone(null, friendly(e)); } });
                }
            }
        });
    }

    /** 飞牛音乐：某个专辑的曲目。 */
    public void loadAlbumTracks(final Album album, final TrackListCallback cb) {
        io.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    JSONObject td = apiGet("track/album-detail/list?albumGUID=" + enc(album.guid)
                            + "&page=1&size=300&sort=trackNo,asc");
                    JSONArray la = td.optJSONArray("list");
                    List<Track> out = new ArrayList<Track>();
                    if (la != null) {
                        for (int i = 0; i < la.length(); i++) {
                            JSONObject o = la.optJSONObject(i);
                            if (o != null) out.add(parseTrack(o));
                        }
                    }
                    final List<Track> result = out;
                    main.post(new Runnable() { public void run() { cb.onDone(result, null); } });
                } catch (final Exception e) {
                    main.post(new Runnable() { public void run() { cb.onDone(null, friendly(e)); } });
                }
            }
        });
    }

    private String resolveNeteaseUrl(Track t) throws Exception {
        String cookie = ncmCookie();
        // 使用旧版 /song/url 接口（/song/url/v1 容易被网易云 -460 风控拦截）
        int[] brs = new int[]{999000, 320000, 192000};
        for (int br : brs) {
            String path = "/song/url?id=" + t.nid + "&br=" + br;
            if (!cookie.isEmpty()) path += "&cookie=" + enc(cookie);
            try {
                JSONObject root = new JSONObject(ncmGet(path + "&timestamp=" + System.currentTimeMillis()));
                JSONArray data = root.optJSONArray("data");
                if (data != null && data.length() > 0) {
                    JSONObject d = data.optJSONObject(0);
                    if (d != null) {
                        String url = d.optString("url", "");
                        if (url != null && url.startsWith("http")) return url;
                    }
                }
            } catch (Exception ignored) {
            }
        }
        throw new Exception(cookie.isEmpty() ? "网易云：请先扫码登录 VIP 账号" : "网易云：这首歌当前无法播放（VIP/版权限制）");
    }

    public String deviceId() {
        String d = prefs.getString("music_device", "");
        if (d.isEmpty()) {
            d = "x08c-" + Long.toHexString(System.currentTimeMillis());
            prefs.edit().putString("music_device", d).apply();
        }
        return d;
    }

    // ------------------------------------------------------------------ HTTP

    private static class UnauthException extends Exception {
        UnauthException(String m) { super(m); }
    }

    private String http(String method, String path, String body, boolean auth) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(api() + path).openConnection();
        c.setConnectTimeout(5000);
        c.setReadTimeout(20000);
        c.setRequestMethod(method);
        if (auth && token != null && !token.isEmpty()) c.setRequestProperty("Authorization", token);
        if (body != null) {
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            byte[] data = body.getBytes("UTF-8");
            c.setFixedLengthStreamingMode(data.length);
            OutputStream os = c.getOutputStream();
            os.write(data);
            os.flush();
            os.close();
        }
        int code = c.getResponseCode();
        InputStream is = (code >= 200 && code < 400) ? c.getInputStream() : c.getErrorStream();
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        if (is != null) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = is.read(buf)) > 0) bo.write(buf, 0, n);
            is.close();
        }
        c.disconnect();
        String text = new String(bo.toByteArray(), "UTF-8");
        if (code == 401 || code == 403) throw new UnauthException("未登录或登录已过期");
        if (code < 200 || code >= 300) throw new Exception("HTTP " + code);
        return text;
    }

    private JSONObject apiData(String method, String path, String body, boolean auth) throws Exception {
        String text = http(method, path, body, auth);
        JSONObject root = new JSONObject(text);
        int code = root.optInt("code", -1);
        if (code == 99999 || code == 120001) throw new UnauthException("登录已过期");
        if (code != 0) {
            String msg = root.optString("message", root.optString("msg", "服务返回错误 " + code));
            throw new Exception(msg);
        }
        JSONObject data = root.optJSONObject("data");
        return data == null ? new JSONObject() : data;
    }

    private JSONObject apiGet(String path) throws Exception {
        return apiData("GET", path, null, true);
    }

    private static String enc(String s) {
        try {
            return URLEncoder.encode(s == null ? "" : s, "UTF-8");
        } catch (Exception e) {
            return "";
        }
    }

    private static String sha256(String s) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] d = md.digest(s.getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (byte b : d) sb.append(String.format(Locale.US, "%02x", b & 0xff));
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }

    // ------------------------------------------------------------------ login / library

    public void login(final String user, final String pass, final Callback cb) {
        status = "正在登录…";
        loadingLibrary = true;
        io.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    JSONObject body = new JSONObject();
                    body.put("username", user);
                    body.put("password", sha256(pass));
                    body.put("deviceId", deviceId());
                    JSONObject data = apiData("POST", "user/password-login", body.toString(), false);
                    final String t = data.optString("userToken", "");
                    if (t.isEmpty()) throw new Exception("没有拿到登录凭证");
                    token = t;
                    username = user;
                    prefs.edit().putString("music_token", t).putString("music_user", user).commit();
                    loggedIn = true;
                    status = "";
                    loadingLibrary = false;
                    if (cb != null) main.post(new Runnable() { public void run() { cb.onDone(true, "登录成功"); } });
                    loadLibrary(null);
                } catch (final Exception e) {
                    loadingLibrary = false;
                    status = "";
                    if (cb != null) main.post(new Runnable() { public void run() { cb.onDone(false, friendly(e)); } });
                }
            }
        });
    }

    public void logout() {
        token = "";
        loggedIn = false;
        username = "";
        tracks = Collections.emptyList();
        playlists = Collections.emptyList();
        queue = Collections.emptyList();
        index = -1;
        stopPlayback();
        prefs.edit().remove("music_token").remove("music_user").apply();
    }

    public void loadLibrary(final Callback cb) {
        if (token == null || token.isEmpty()) {
            loggedIn = false;
            return;
        }
        loadingLibrary = true;
        status = "正在读取音乐库…";
        io.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    JSONObject td = apiGet("track/list?page=1&size=300&sort=createdAt,desc");
                    JSONArray la = td.optJSONArray("list");
                    final List<Track> ts = new ArrayList<Track>();
                    if (la != null) {
                        for (int i = 0; i < la.length(); i++) {
                            JSONObject o = la.optJSONObject(i);
                            if (o != null) ts.add(parseTrack(o));
                        }
                    }
                    List<Playlist> ps = new ArrayList<Playlist>();
                    try {
                        JSONObject pd = apiGet("playlist/list");
                        JSONArray pa = pd.optJSONArray("list");
                        if (pa != null) {
                            for (int i = 0; i < pa.length(); i++) {
                                JSONObject o = pa.optJSONObject(i);
                                if (o == null) continue;
                                Playlist p = new Playlist();
                                p.guid = o.optString("guid", "");
                                p.name = o.optString("name", "歌单");
                                p.coverId = o.optString("coverId", "");
                                p.trackCount = o.optInt("trackCount", 0);
                                ps.add(p);
                            }
                        }
                    } catch (Exception ignoredPlaylist) {
                    }
                    tracks = ts;
                    playlists = ps;
                    loadingLibrary = false;
                    status = "";
                    main.post(new Runnable() {
                        public void run() {
                            if (cb != null) cb.onDone(true, "");
                        }
                    });
                } catch (final Exception e) {
                    loadingLibrary = false;
                    if (e instanceof UnauthException) {
                        token = "";
                        loggedIn = false;
                        prefs.edit().remove("music_token").apply();
                        status = "登录已过期，请重新登录";
                    } else {
                        status = "音乐库读取失败：" + friendly(e);
                    }
                    main.post(new Runnable() {
                        public void run() {
                            if (cb != null) cb.onDone(false, status);
                        }
                    });
                }
            }
        });
    }

    public void loadPlaylistTracks(final Playlist p, final TrackListCallback cb) {
        io.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    JSONObject td = apiGet("track/playlist-detail/list?playlistGUID=" + enc(p.guid)
                            + "&page=1&size=300&sort=trackAddedAt,desc");
                    JSONArray la = td.optJSONArray("list");
                    List<Track> ts = new ArrayList<Track>();
                    if (la != null) {
                        for (int i = 0; i < la.length(); i++) {
                            JSONObject o = la.optJSONObject(i);
                            if (o != null) ts.add(parseTrack(o));
                        }
                    }
                    final List<Track> out = ts;
                    main.post(new Runnable() { public void run() { cb.onDone(out, null); } });
                } catch (final Exception e) {
                    main.post(new Runnable() { public void run() { cb.onDone(null, friendly(e)); } });
                }
            }
        });
    }

    private static String fmtReleaseMs(long ms) {
        if (ms <= 0) return "";
        try {
            return new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new java.util.Date(ms));
        } catch (Exception e) {
            return "";
        }
    }

    private static Track parseTrack(JSONObject o) {
        Track t = new Track();
        t.guid = o.optString("guid", "");
        t.title = o.optString("title", "未知歌曲");
        t.coverId = o.optString("coverId", "");
        t.durationMs = o.optLong("duration", 0);
        JSONObject sp = o.optJSONObject("audioSpec");
        if (sp != null) {
            t.sampleRate = sp.optInt("sampleRate", 0);
            t.bitDepth = sp.optInt("bitDepth", 0);
            t.codec = sp.optString("codec", "");
        }
        JSONObject al = o.optJSONObject("album");
        if (al != null) {
            t.album = al.optString("name", "");
            String rd = al.optString("releaseDate", "");
            if (rd.length() > 10) rd = rd.substring(0, 10);
            t.releaseDate = rd;
            if (t.coverId == null || t.coverId.isEmpty()) t.coverId = al.optString("coverId", "");
        }
        JSONArray ar = o.optJSONArray("artists");
        StringBuilder sb = new StringBuilder();
        if (ar != null) {
            for (int i = 0; i < ar.length(); i++) {
                JSONObject a = ar.optJSONObject(i);
                if (a == null) continue;
                String n = a.optString("name", "");
                if (n.isEmpty()) continue;
                if (sb.length() > 0) sb.append(" / ");
                sb.append(n);
            }
        }
        t.artist = sb.toString();
        t.isFavorite = o.optBoolean("isFavorite", false);
        return t;
    }

    // ------------------------------------------------------------------ playback

    private String currentTitle() {
        Track t = currentTrack();
        return t == null ? "" : t.title;
    }

    public Track currentTrack() {
        List<Track> q = queue;
        int i = index;
        if (q == null || i < 0 || i >= q.size()) return null;
        return q.get(i);
    }

    public int positionMs() {
        MediaPlayer p = mp;
        if (p == null || preparing) return 0;
        try {
            return p.getCurrentPosition();
        } catch (Exception e) {
            return 0;
        }
    }

    public void playQueue(final List<Track> q, final int idx) {
        if (q == null || idx < 0 || idx >= q.size()) return;
        // 先同步更新队列与当前索引，避免调用方立刻读取 currentTrack() 时还是旧值
        queue = new ArrayList<Track>(q);
        index = idx;
        resetResumeState();
        main.post(new Runnable() {
            @Override
            public void run() {
                playCurrent();
            }
        });
    }

    /** 按指定播放模式开始播放某个队列：顺序 / 随机 / 列表循环 / 单曲循环。 */
    public void playQueueWithMode(final List<Track> q, final int idx, final int playMode) {
        if (q == null || q.isEmpty()) return;
        final int start = Math.max(0, Math.min(idx, q.size() - 1));
        mode = playMode % 4;
        queue = new ArrayList<Track>(q);
        index = start;
        resetResumeState();
        main.post(new Runnable() {
            @Override
            public void run() {
                playCurrent();
            }
        });
    }

    public void playFromLibrary(final int idx) {
        List<Track> t = tracks;
        if (t == null || idx < 0 || idx >= t.size()) return;
        playQueue(t, idx);
    }

    private void stopPlayback() {
        MediaPlayer p = mp;
        mp = null;
        if (p != null) {
            try { p.stop(); } catch (Exception ignored) {}
            try { p.release(); } catch (Exception ignored) {}
        }
        playing = false;
        preparing = false;
        updateSession();
    }

    private void resetResumeState() {
        completionRetries = 0;
        resumePosMs = 0;
    }

    private void playCurrent() {
        final Track t = currentTrack();
        if (t == null) return;
        final int seq = ++loadSeq;
        MediaPlayer old = mp;
        mp = null;
        if (old != null) {
            try { old.stop(); } catch (Exception ignored) {}
            try { old.release(); } catch (Exception ignored) {}
        }
        preparing = true;
        playing = false;
        durationMs = (int) Math.max(0, t.durationMs);
        lyrics = Collections.emptyList();
        status = "";
        if (!"netease".equals(t.source)) requestCover(t.coverId, null);
        fetchLyrics(t.guid);
        updateSession();

        if ("netease".equals(t.source)) {
            playNeteaseTrack(t, seq);
            return;
        }
        playFnosTrack(t, seq);
    }

    // ------------------------- 本地缓存播放（飞牛音乐） -------------------------
    // X08C 的网络流播放到后半段会被服务端提前断开；整首下载到本地缓存再播放可彻底消除中途卡顿，
    // 同时在当前歌曲播放时提前缓存下一首，切歌基本无需等待。

    private File findCachedTrack(String guid) {
        File dir = new File(ctx.getCacheDir(), "audio_cache");
        File[] fs = dir.listFiles();
        if (fs == null) return null;
        for (File f : fs) {
            if (f.getName().startsWith(guid + ".") && !f.getName().endsWith(".part") && f.length() > 50000) return f;
        }
        return null;
    }

    /** 只保留最新 2 首且总大小不超过上限；protectKey 对应的当前播放缓存永不删除。 */
    private void cleanupTrackCache(String protectKey) {
        File dir = new File(ctx.getCacheDir(), "audio_cache");
        File[] fs = dir.listFiles();
        if (fs == null) return;
        java.util.Arrays.sort(fs, new java.util.Comparator<File>() {
            @Override public int compare(File a, File b) { return Long.compare(b.lastModified(), a.lastModified()); }
        });
        long MAX_TOTAL = 560L * 1024 * 1024; // Hi-Res FLAC 单首可达 200MB+，控制缓存总占用
        long total = 0;
        int kept = 0;
        for (int i = 0; i < fs.length; i++) {
            File f = fs[i];
            boolean protect = protectKey != null && f.getName().startsWith(protectKey + ".");
            long len = f.length();
            if (!protect && (kept >= 2 || total + len > MAX_TOTAL)) {
                try { f.delete(); } catch (Exception ignored) {}
                continue;
            }
            total += len;
            kept++;
        }
    }

    private File downloadFnosTrack(Track t, String protectKey) throws Exception {
        File dir = new File(ctx.getCacheDir(), "audio_cache");
        if (!dir.exists()) dir.mkdirs();
        final String key = cacheKey(t);
        File existing = findCachedTrack(key);
        if (existing != null) return existing;
        HttpURLConnection c = (HttpURLConnection) new URL(fnosStreamUrl(t)).openConnection();
        c.setConnectTimeout(8000);
        c.setReadTimeout(40000);
        if (token != null && !token.isEmpty()) c.setRequestProperty("Authorization", token);
        int code = c.getResponseCode();
        if (code < 200 || code >= 300) { c.disconnect(); throw new Exception("HTTP " + code); }
        String ct = c.getContentType() == null ? "" : c.getContentType().toLowerCase(Locale.US);
        String ext = ".audio";
        if (ct.contains("flac")) ext = ".flac";
        else if (ct.contains("mpeg") || ct.contains("mp3")) ext = ".mp3";
        else if (ct.contains("mp4") || ct.contains("m4a") || ct.contains("aac")) ext = ".m4a";
        else if (ct.contains("wav")) ext = ".wav";
        else if (ct.contains("ogg")) ext = ".ogg";
        File tmp = new File(dir, key + ".part");
        InputStream in = c.getInputStream();
        FileOutputStream out = new FileOutputStream(tmp);
        byte[] buf = new byte[16384];
        int n;
        long total = 0;
        long len = c.getContentLength();
        try {
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                total += n;
                if (total > 450L * 1024 * 1024) break;
            }
        } finally {
            try { out.close(); } catch (Exception ignored) {}
            try { in.close(); } catch (Exception ignored) {}
            c.disconnect();
        }
        if (len > 0 && total < len) throw new Exception("缓存不完整 " + total + "/" + len);
        File dst = new File(dir, key + ext);
        if (dst.exists()) dst.delete();
        if (!tmp.renameTo(dst)) {
            try { tmp.delete(); } catch (Exception ignored) {}
            throw new Exception("缓存文件重命名失败");
        }
        cleanupTrackCache(protectKey);
        return dst;
    }

    /** 352.8kHz 等超出 X08C 硬解能力的 Hi-Res FLAC，走 NAS 桥接实时转码成 16bit/48k FLAC。 */
    private boolean needsDownsample(Track t) {
        return t != null && !"netease".equals(t.source) && t.sampleRate > 192000;
    }

    private String fnosStreamUrl(Track t) {
        if (needsDownsample(t)) {
            String mb = prefs.getString("market_url", "http://192.168.1.10:3014").trim();
            if (mb.isEmpty()) mb = "http://192.168.1.10:3014";
            while (mb.endsWith("/")) mb = mb.substring(0, mb.length() - 1);
            if (!mb.startsWith("http://") && !mb.startsWith("https://")) mb = "http://" + mb;
            return mb + "/api/audio/transcode-stream?guid=" + enc(t.guid);
        }
        return api() + "track/stream?guid=" + enc(t.guid);
    }

    private synchronized AudioCacheServer ensureCacheServer() {
        if (cacheServer != null) return cacheServer;
        try {
            AudioCacheServer srv = new AudioCacheServer(ctx);
            srv.start();
            cacheServer = srv;
            return srv;
        } catch (Exception e) {
            Log.i("FnPlayer", "local cache server start failed: " + e);
            return null;
        }
    }

    private String cacheKey(Track t) {
        if ("netease".equals(t.source)) return "ne_" + t.nid;
        return needsDownsample(t) ? t.guid + ".ds" : t.guid;
    }

    /** 网易云歌曲：先解析直链，再交给本机代理边下边播 + 整首缓存，避免远程流中途断开导致短暂中断重连。 */
    private void playNeteaseTrack(final Track t, final int seq) {
        if (t.nid <= 0) {
            preparing = false;
            playing = false;
            status = "网易云：歌曲信息不完整";
            updateSession();
            return;
        }
        final String key = cacheKey(t);
        final File hit = findCachedTrack(key);
        if (hit != null) {
            Log.i("FnPlayer", "netease cache hit size=" + hit.length() + " track=" + t.title);
            startStream(hit.getAbsolutePath(), false);
            prefetchNextTrack(seq);
            fillNeteaseDetail(t);
            return;
        }
        io.execute(new Runnable() {
            @Override public void run() {
                try {
                    final String url = resolveNeteaseUrl(t);
                    final AudioCacheServer srv = ensureCacheServer();
                    if (srv == null) {
                        main.post(new Runnable() {
                            @Override public void run() {
                                if (seq != loadSeq) return;
                                Track cur = currentTrack();
                                if (cur == null || !cur.guid.equals(t.guid)) return;
                                startStream(url, false);
                            }
                        });
                        fillNeteaseDetail(t);
                        return;
                    }
                    main.post(new Runnable() {
                        @Override public void run() {
                            if (seq != loadSeq) return;
                            Track cur = currentTrack();
                            if (cur == null || !cur.guid.equals(t.guid)) return;
                            final AudioCacheServer.Task task = new AudioCacheServer.Task(key);
                            srv.putTask(task);
                            Log.i("FnPlayer", "netease proxy play track=" + t.title + " key=" + key);
                            startStream("http://127.0.0.1:" + srv.getPort() + "/audio?guid=" + enc(key), false);
                            io.execute(new Runnable() {
                                @Override public void run() { runNeteaseCacheTask(t, url, task, seq); }
                            });
                            fillNeteaseDetail(t);
                        }
                    });
                } catch (final Exception e) {
                    main.post(new Runnable() {
                        @Override public void run() {
                            if (seq != loadSeq) return;
                            preparing = false;
                            playing = false;
                            status = friendly(e);
                            updateSession();
                        }
                    });
                }
            }
        });
    }

    /** 补查网易云歌曲详情：高清封面、专辑名与发行时间。 */
    private void fillNeteaseDetail(final Track t) {
        if (t.nid <= 0) return;
        io.execute(new Runnable() {
            @Override public void run() {
                try {
                    JSONObject det = new JSONObject(ncmGet("/song/detail?ids=" + t.nid + "&timestamp=" + System.currentTimeMillis()));
                    JSONArray songs = det.optJSONArray("songs");
                    if (songs != null && songs.length() > 0) {
                        JSONObject s0 = songs.optJSONObject(0);
                        JSONObject al = s0 == null ? null : s0.optJSONObject("al");
                        if (al != null) {
                            String pic = al.optString("picUrl", "");
                            if ((t.coverId == null || t.coverId.isEmpty()) && !pic.isEmpty()) {
                                t.picUrl = pic;
                                t.coverId = pic;
                            }
                            if (t.album == null || t.album.isEmpty()) t.album = al.optString("name", "");
                            String rl = fmtReleaseMs(al.optLong("publishTime", 0));
                            if (rl.isEmpty()) {
                                long alId = al.optLong("id", 0);
                                if (alId > 0) {
                                    try {
                                        JSONObject ab = new JSONObject(ncmGet("/album?id=" + alId + "&timestamp=" + System.currentTimeMillis()));
                                        JSONObject albumObj = ab.optJSONObject("album");
                                        if (albumObj != null) rl = fmtReleaseMs(albumObj.optLong("publishTime", 0));
                                    } catch (Exception ignored) {}
                                }
                            }
                            if (!rl.isEmpty()) t.releaseDate = rl;
                        }
                    }
                    requestCover(t.coverId, null);
                } catch (Exception ignored) {}
            }
        });
    }

    /** 打开远程音频连接，手动跟随 301/302/307/308 跳转（兼容 http → https）。 */
    private HttpURLConnection openAudioConnection(String url, int depth) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(8000);
        c.setReadTimeout(30000);
        c.setInstanceFollowRedirects(false);
        c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 9) FnTerminal");
        c.setRequestProperty("Accept", "*/*");
        int code = c.getResponseCode();
        if ((code == 301 || code == 302 || code == 303 || code == 307 || code == 308) && depth < 5) {
            String loc = c.getHeaderField("Location");
            c.disconnect();
            if (loc == null || loc.isEmpty()) throw new Exception("HTTP " + code + " 无跳转地址");
            URL next = new URL(new URL(url), loc);
            return openAudioConnection(next.toString(), depth + 1);
        }
        if (code < 200 || code >= 300) {
            c.disconnect();
            throw new Exception("HTTP " + code);
        }
        return c;
    }

    private static String audioExt(String ct) {
        String t = ct == null ? "" : ct.toLowerCase(Locale.US);
        if (t.contains("flac")) return ".flac";
        if (t.contains("mpeg") || t.contains("mp3")) return ".mp3";
        if (t.contains("mp4") || t.contains("m4a") || t.contains("aac")) return ".m4a";
        if (t.contains("wav")) return ".wav";
        if (t.contains("ogg")) return ".ogg";
        return ".audio";
    }

    /** 网易云边下边播线程：写入 .part，供本机代理实时读取；完成后校验长度并转正为缓存文件。 */
    private void runNeteaseCacheTask(final Track t, final String url, final AudioCacheServer.Task task, final int seq) {
        File dir = new File(ctx.getCacheDir(), "audio_cache");
        if (!dir.exists()) dir.mkdirs();
        final String key = cacheKey(t);
        File tmp = new File(dir, key + ".part");
        HttpURLConnection c = null;
        InputStream in = null;
        FileOutputStream out = null;
        try {
            c = openAudioConnection(url, 0);
            String rawCt = c.getContentType();
            long len = c.getContentLength();
            in = c.getInputStream();
            out = new FileOutputStream(tmp);
            task.contentType = (rawCt == null || rawCt.isEmpty()) ? "audio/mpeg" : rawCt;
            task.file = tmp;
            task.total = len > 0 ? len : -1;
            synchronized (task) { task.notifyAll(); }
            byte[] buf = new byte[32768];
            int n;
            long total = 0;
            while ((n = in.read(buf)) > 0) {
                if (task.cancelled) break;
                out.write(buf, 0, n);
                total += n;
                task.downloaded = total;
            }
            try { out.close(); } catch (Exception ignored) {}
            out = null;
            try { in.close(); } catch (Exception ignored) {}
            in = null;
            try { c.disconnect(); } catch (Exception ignored) {}
            c = null;
            if (task.cancelled) {
                task.error = "cancelled";
                return;
            }
            if (len > 0 && total < len) throw new Exception("下载不完整 " + total + "/" + len);
            File dst = new File(dir, key + audioExt(rawCt));
            if (dst.exists()) dst.delete();
            if (dst.getName().endsWith(".part") || dst.equals(tmp)) throw new Exception("缓存后缀异常");
            if (tmp.renameTo(dst)) {
                task.file = dst;
                task.downloaded = dst.length();
                task.done = true;
                Log.i("FnPlayer", "netease cached size=" + total + " track=" + t.title);
                cleanupTrackCache(key);
                if (seq == loadSeq) prefetchNextTrack(seq);
            } else {
                task.error = "缓存文件重命名失败";
            }
        } catch (Exception e) {
            if (!task.cancelled) task.error = String.valueOf(e);
            Log.i("FnPlayer", "netease cache failed: " + e + " track=" + t.title);
        } finally {
            try { if (out != null) out.close(); } catch (Exception ignored) {}
            try { if (in != null) in.close(); } catch (Exception ignored) {}
            try { if (c != null) c.disconnect(); } catch (Exception ignored) {}
            synchronized (task) { task.notifyAll(); }
        }
    }

    /** 预取下一首网易云歌曲到本地缓存（不占用代理 Task）。 */
    private File downloadNeteaseTrack(Track t, String url, String protectKey) throws Exception {
        File dir = new File(ctx.getCacheDir(), "audio_cache");
        if (!dir.exists()) dir.mkdirs();
        final String key = cacheKey(t);
        File existing = findCachedTrack(key);
        if (existing != null) return existing;
        File tmp = new File(dir, key + ".part");
        HttpURLConnection c = null;
        InputStream in = null;
        FileOutputStream out = null;
        try {
            c = openAudioConnection(url, 0);
            String rawCt = c.getContentType();
            long len = c.getContentLength();
            in = c.getInputStream();
            out = new FileOutputStream(tmp);
            byte[] buf = new byte[32768];
            int n;
            long total = 0;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                total += n;
                if (total > 450L * 1024 * 1024) break;
            }
            if (len > 0 && total < len) throw new Exception("下载不完整 " + total + "/" + len);
            File dst = new File(dir, key + audioExt(rawCt));
            if (dst.exists()) dst.delete();
            if (!tmp.renameTo(dst)) throw new Exception("缓存文件重命名失败");
            cleanupTrackCache(protectKey);
            return dst;
        } finally {
            try { if (out != null) out.close(); } catch (Exception ignored) {}
            try { if (in != null) in.close(); } catch (Exception ignored) {}
            try { if (c != null) c.disconnect(); } catch (Exception ignored) {}
        }
    }

    private void playFnosTrack(final Track t, final int seq) {
        final File hit = findCachedTrack(cacheKey(t));
        if (hit != null) {
            Log.i("FnPlayer", "cache hit size=" + hit.length() + " track=" + t.title);
            startStream(hit.getAbsolutePath(), false);
            prefetchNextTrack(seq);
            return;
        }
        if (needsDownsample(t)) {
            // Hi-Res（>192kHz）：X08C 无法硬解，先让 NAS 转码成 16bit/48k FLAC 并落到本地缓存，再本地播放
            preparing = true;
            playing = false;
            status = "Hi-Res 音质转换中…";
            updateSession();
            Log.i("FnPlayer", "transcode start track=" + t.title + " rate=" + t.sampleRate);
            io.execute(new Runnable() {
                @Override public void run() {
                    try {
                        final File f = downloadFnosTrack(t, cacheKey(t));
                        Log.i("FnPlayer", "transcode cached size=" + f.length() + " track=" + t.title);
                        main.post(new Runnable() {
                            @Override public void run() {
                                if (seq != loadSeq) return;
                                Track cur = currentTrack();
                                if (cur == null || !cur.guid.equals(t.guid)) return;
                                status = "";
                                startStream(f.getAbsolutePath(), false);
                                prefetchNextTrack(seq);
                            }
                        });
                    } catch (final Exception e) {
                        Log.i("FnPlayer", "transcode failed: " + e);
                        main.post(new Runnable() {
                            @Override public void run() {
                                if (seq != loadSeq) return;
                                Track cur = currentTrack();
                                if (cur == null || !cur.guid.equals(t.guid)) return;
                                preparing = false;
                                playing = false;
                                status = "Hi-Res 转码失败：" + friendly(e);
                                updateSession();
                            }
                        });
                    }
                }
            });
            return;
        }
        final AudioCacheServer srv = ensureCacheServer();
        if (srv == null) {
            // 无法启动本地代理时退回在线流（带提前结束续播保护）
            startStream(api() + "track/stream?guid=" + enc(t.guid), true);
            return;
        }
        final AudioCacheServer.Task task = new AudioCacheServer.Task(t.guid);
        srv.putTask(task);
        Log.i("FnPlayer", "proxy play track=" + t.title + " rate=" + t.sampleRate + " downsample=" + needsDownsample(t));
        // 先把 MediaPlayer 指向本机代理（会等下载线程拿到响应头后立刻开播），同时后台下载整首到缓存
        startStream("http://127.0.0.1:" + srv.getPort() + "/audio?guid=" + enc(t.guid), false);
        io.execute(new Runnable() {
            @Override public void run() { runCacheTask(t, task, seq); }
        });
    }

    /** 边下边播的下载线程：写入 .part 文件并实时更新 task.downloaded，服务给本地代理读取。 */
    private void runCacheTask(Track t, AudioCacheServer.Task task, int seq) {
        File dir = new File(ctx.getCacheDir(), "audio_cache");
        if (!dir.exists()) dir.mkdirs();
        final String key = cacheKey(t);
        File tmp = new File(dir, key + ".part");
        HttpURLConnection c = null;
        InputStream in = null;
        FileOutputStream out = null;
        try {
            c = (HttpURLConnection) new URL(fnosStreamUrl(t)).openConnection();
            c.setConnectTimeout(8000);
            c.setReadTimeout(40000);
            if (token != null && !token.isEmpty()) c.setRequestProperty("Authorization", token);
            int code = c.getResponseCode();
            if (code < 200 || code >= 300) throw new Exception("HTTP " + code);
            String rawCt = c.getContentType();
            String ct = rawCt == null ? "" : rawCt.toLowerCase(Locale.US);
            String ext = ".audio";
            if (ct.contains("flac")) ext = ".flac";
            else if (ct.contains("mpeg") || ct.contains("mp3")) ext = ".mp3";
            else if (ct.contains("mp4") || ct.contains("m4a") || ct.contains("aac")) ext = ".m4a";
            else if (ct.contains("wav")) ext = ".wav";
            else if (ct.contains("ogg")) ext = ".ogg";
            long len = c.getContentLength();
            in = c.getInputStream();
            out = new FileOutputStream(tmp);
            task.contentType = (rawCt == null || rawCt.isEmpty()) ? "audio/flac" : rawCt;
            task.file = tmp;
            task.total = len > 0 ? len : -1;
            synchronized (task) { task.notifyAll(); }
            byte[] buf = new byte[32768];
            int n;
            long total = 0;
            while ((n = in.read(buf)) > 0) {
                if (task.cancelled) break;
                out.write(buf, 0, n);
                total += n;
                task.downloaded = total;
                if (total > 450L * 1024 * 1024) break;
            }
            try { out.close(); } catch (Exception ignored) {}
            out = null;
            try { in.close(); } catch (Exception ignored) {}
            in = null;
            try { c.disconnect(); } catch (Exception ignored) {}
            c = null;
            if (task.cancelled) {
                task.error = "cancelled";
                return;
            }
            if (len > 0 && total < len) throw new Exception("下载不完整 " + total + "/" + len);
            File dst = new File(dir, key + ext);
            if (dst.exists()) dst.delete();
            if (tmp.renameTo(dst)) {
                task.file = dst;
                task.downloaded = dst.length();
                task.done = true;
            } else {
                task.error = "缓存文件重命名失败";
            }
            cleanupTrackCache(key);
            Log.i("FnPlayer", "proxy cached size=" + total + " track=" + t.title);
            if (seq == loadSeq) prefetchNextTrack(seq);
        } catch (Exception e) {
            if (!task.cancelled) task.error = String.valueOf(e);
            Log.i("FnPlayer", "proxy cache failed: " + e + " track=" + t.title);
        } finally {
            try { if (out != null) out.close(); } catch (Exception ignored) {}
            try { if (in != null) in.close(); } catch (Exception ignored) {}
            try { if (c != null) c.disconnect(); } catch (Exception ignored) {}
            synchronized (task) { task.notifyAll(); }
        }
    }

    private void prefetchNextTrack(final int seq) {
        if (mode == MODE_SHUFFLE || mode == MODE_SINGLE) return;
        final List<Track> q = queue;
        if (q == null || q.size() <= 1) return;
        int ni = (index + 1) % q.size();
        if (ni == index) return;
        final Track nt = q.get(ni);
        if (nt == null) return;
        if ("netease".equals(nt.source)) {
            if (nt.nid <= 0) return;
        } else {
            if (nt.guid == null || nt.guid.isEmpty()) return;
        }
        if (findCachedTrack(cacheKey(nt)) != null) return;
        final Track cur = currentTrack();
        final String protect = cur == null ? null : cacheKey(cur);
        io.execute(new Runnable() {
            @Override public void run() {
                if (seq != loadSeq) return;
                try {
                    if ("netease".equals(nt.source)) {
                        String u = resolveNeteaseUrl(nt);
                        downloadNeteaseTrack(nt, u, protect);
                        Log.i("FnPlayer", "prefetched netease track=" + nt.title);
                    } else {
                        downloadFnosTrack(nt, protect);
                        Log.i("FnPlayer", "prefetched track=" + nt.title);
                    }
                } catch (Exception e) {
                    Log.i("FnPlayer", "prefetch failed: " + e + " track=" + nt.title);
                }
            }
        });
    }

    private void startStream(String url, boolean authHeader) {
        try {
            MediaPlayer p = new MediaPlayer();
            p.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());
            if (authHeader) {
                Map<String, String> headers = new HashMap<String, String>();
                headers.put("Authorization", token == null ? "" : token);
                p.setDataSource(ctx, Uri.parse(url), headers);
            } else {
                p.setDataSource(url);
            }
            p.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
                @Override
                public void onPrepared(MediaPlayer mediaPlayer) {
                    if (mediaPlayer != mp) return;
                    preparing = false;
                    int d = 0;
                    try {
                        d = mediaPlayer.getDuration();
                        if (d > 0) durationMs = d;
                    } catch (Exception ignored) {}
                    final int resume = resumePosMs;
                    resumePosMs = 0;
                    status = "";
                    Log.i("FnPlayer", "prepared dur=" + d + " resume=" + resume + " track=" + currentTitle());
                    if (resume > 1000 && d > 0 && resume < d - 1500) {
                        try {
                            final MediaPlayer fp = mediaPlayer;
                            fp.setOnSeekCompleteListener(new MediaPlayer.OnSeekCompleteListener() {
                                @Override public void onSeekComplete(MediaPlayer mp2) {
                                    if (fp != mp) return;
                                    try {
                                        fp.start();
                                        requestFocus();
                                        playing = true;
                                        preparing = false;
                                        status = "";
                                        updateSession();
                                        Log.i("FnPlayer", "resumed from pos=" + fp.getCurrentPosition());
                                    } catch (Exception ignored) {}
                                }
                            });
                            preparing = true;
                            playing = false;
                            status = "继续播放…";
                            fp.seekTo(resume);
                            updateSession();
                            return;
                        } catch (Exception ignored) {}
                    }
                    playing = true;
                    mediaPlayer.start();
                    requestFocus();
                    updateSession();
                }
            });
            p.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                @Override
                public void onCompletion(MediaPlayer mediaPlayer) {
                    if (mediaPlayer != mp) return;
                    int pos = 0, dur = 0;
                    try { pos = mediaPlayer.getCurrentPosition(); dur = mediaPlayer.getDuration(); } catch (Exception ignored) {}
                    Log.i("FnPlayer", "completion pos=" + pos + " dur=" + dur + " retries=" + completionRetries + " track=" + currentTitle());
                    // 保护：网络流被服务端提前断开时，MediaPlayer 会直接回调 onCompletion。
                    // 不能对同一个已经 EOF 的播放器 seekTo（会立即再次 complete），
                    // 而是重新建立播放器并从断电位置续播。
                    if (dur > 15000 && pos > 500 && pos < dur - 6000 && completionRetries < 5) {
                        completionRetries++;
                        resumePosMs = pos;
                        Log.i("FnPlayer", "premature end -> reconnect at pos=" + pos + " retry=" + completionRetries);
                        playCurrent();
                        return;
                    }
                    completionRetries = 0;
                    onTrackCompleted();
                }
            });
            p.setOnErrorListener(new MediaPlayer.OnErrorListener() {
                @Override
                public boolean onError(MediaPlayer mediaPlayer, int what, int extra) {
                    Log.i("FnPlayer", "error what=" + what + " extra=" + extra + " track=" + currentTitle());
                    if (mediaPlayer == mp) {
                        preparing = false;
                        playing = false;
                        status = "播放失败，请检查网络或重新登录";
                        updateSession();
                    }
                    return true;
                }
            });
            mp = p;
            p.prepareAsync();
        } catch (Exception e) {
            preparing = false;
            playing = false;
            status = "播放失败：" + friendly(e);
            updateSession();
        }
    }

    private void requestFocus() {
        try {
            if (focusRequest == null) {
                focusRequest = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                        .setAudioAttributes(new AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_MEDIA)
                                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                        .setOnAudioFocusChangeListener(new AudioManager.OnAudioFocusChangeListener() {
                            @Override
                            public void onAudioFocusChange(int change) {
                                main.post(new Runnable() {
                                    @Override
                                    public void run() {
                                        handleFocus(change);
                                    }
                                });
                            }
                        }).build();
            }
            audioManager.requestAudioFocus(focusRequest);
        } catch (Exception ignored) {
        }
    }

    private void handleFocus(int change) {
        if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
            if (playing && mp != null) {
                try {
                    mp.pause();
                } catch (Exception ignored) {}
                playing = false;
                pausedByFocus = true;
                updateSession();
            }
        } else if (change == AudioManager.AUDIOFOCUS_GAIN && pausedByFocus) {
            pausedByFocus = false;
            if (mp != null && !preparing) {
                try {
                    mp.start();
                    playing = true;
                    updateSession();
                } catch (Exception ignored) {}
            }
        }
    }

    public void toggle() {
        main.post(new Runnable() {
            @Override
            public void run() {
                if (mp == null) {
                    if (currentTrack() == null) {
                        List<Track> t = tracks;
                        if (t != null && !t.isEmpty()) {
                            queue = new ArrayList<Track>(t);
                            index = 0;
                            playCurrent();
                        }
                    } else {
                        playCurrent();
                    }
                    return;
                }
                if (preparing) return;
                try {
                    if (mp.isPlaying()) {
                        mp.pause();
                        playing = false;
                    } else {
                        requestFocus();
                        mp.start();
                        playing = true;
                    }
                } catch (Exception ignored) {
                }
                updateSession();
            }
        });
    }

    public void next(final boolean auto) {
        main.post(new Runnable() {
            @Override
            public void run() {
                List<Track> q = queue;
                if (q == null || q.isEmpty()) return;
                Log.i("FnPlayer", "next auto=" + auto + " index=" + index + " track=" + currentTitle());
                resetResumeState();
                if (auto && mode == MODE_SINGLE) {
                    try {
                        if (mp != null) mp.seekTo(0);
                        requestFocus();
                        mp.start();
                        playing = true;
                        updateSession();
                    } catch (Exception ignored) {}
                    return;
                }
                if (mode == MODE_SHUFFLE && q.size() > 1) {
                    int n = index;
                    for (int k = 0; k < 8 && n == index; k++) n = (int) (Math.random() * q.size());
                    index = n;
                } else {
                    index = (index + 1) % q.size();
                }
                playCurrent();
            }
        });
    }

    public void prev() {
        main.post(new Runnable() {
            @Override
            public void run() {
                List<Track> q = queue;
                if (q == null || q.isEmpty()) return;
                resetResumeState();
                if (positionMs() > 3000) {
                    try {
                        if (mp != null) mp.seekTo(0);
                    } catch (Exception ignored) {}
                    return;
                }
                if (mode == MODE_SHUFFLE && q.size() > 1) {
                    int n = index;
                    for (int k = 0; k < 8 && n == index; k++) n = (int) (Math.random() * q.size());
                    index = n;
                } else {
                    index = (index - 1 + q.size()) % q.size();
                }
                playCurrent();
            }
        });
    }

    private void onTrackCompleted() {
        List<Track> q = queue;
        if (q == null || q.isEmpty()) return;
        if (mode == MODE_ORDER && index >= q.size() - 1) {
            playing = false;
            try {
                if (mp != null) mp.seekTo(0);
            } catch (Exception ignored) {}
            updateSession();
            return;
        }
        next(true);
    }

    public void seekTo(final int ms) {
        main.post(new Runnable() {
            @Override
            public void run() {
                try {
                    if (mp != null && !preparing) mp.seekTo(Math.max(0, ms));
                } catch (Exception ignored) {}
            }
        });
    }

    public void cycleMode() {
        main.post(new Runnable() {
            @Override
            public void run() {
                mode = (mode + 1) % 4;
            }
        });
    }

    public String modeName() {
        switch (mode) {
            case MODE_ORDER: return "顺序播放";
            case MODE_SINGLE: return "单曲循环";
            case MODE_SHUFFLE: return "随机播放";
            default: return "列表循环";
        }
    }

    // ------------------------------------------------------------------ cover / accent

    public Bitmap cachedCover(String coverId) {
        if (coverId == null || coverId.isEmpty()) return null;
        return coverCache.get(coverId);
    }

    public int accentColor(String coverId, Bitmap bmp) {
        if (bmp == null) return 0xFF4F8CFF;
        try {
            int w = bmp.getWidth(), h = bmp.getHeight();
            long r = 0, g = 0, b = 0;
            int n = 0;
            for (int iy = 1; iy <= 4; iy++) {
                for (int ix = 1; ix <= 4; ix++) {
                    int c = bmp.getPixel(w * ix / 5, h * iy / 5);
                    r += (c >> 16) & 0xff;
                    g += (c >> 8) & 0xff;
                    b += c & 0xff;
                    n++;
                }
            }
            if (n == 0) return 0xFF4F8CFF;
            float[] hsv = new float[3];
            android.graphics.Color.RGBToHSV((int) (r / n), (int) (g / n), (int) (b / n), hsv);
            if (hsv[1] < 0.45f) hsv[1] = 0.55f;
            if (hsv[2] < 0.85f) hsv[2] = 0.95f;
            return android.graphics.Color.HSVToColor(new float[]{hsv[0], hsv[1], hsv[2]});
        } catch (Exception e) {
            return 0xFF4F8CFF;
        }
    }

    public void requestCover(final String coverId, final CoverCallback cb) {
        if (coverId == null || coverId.isEmpty()) {
            if (cb != null) cb.onCover(null);
            return;
        }
        final Bitmap cached = coverCache.get(coverId);
        if (cached != null) {
            if (cb != null) cb.onCover(cached);
            return;
        }
        synchronized (coverLoading) {
            if (coverLoading.containsKey(coverId)) return;
            coverLoading.put(coverId, Boolean.TRUE);
        }
        io.execute(new Runnable() {
            @Override
            public void run() {
                final Bitmap bmp = downloadCover(coverId);
                synchronized (coverLoading) {
                    coverLoading.remove(coverId);
                }
                if (bmp != null) coverCache.put(coverId, bmp);
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        if (cb != null) cb.onCover(bmp);
                    }
                });
            }
        });
    }

    private Bitmap downloadCover(String coverId) {
        HttpURLConnection c = null;
        try {
            boolean remote = coverId != null && coverId.startsWith("http");
            URL u = remote ? new URL(coverId) : new URL(api() + "static/cover?coverId=" + enc(coverId) + "&size=600");
            c = (HttpURLConnection) u.openConnection();
            c.setConnectTimeout(4000);
            c.setReadTimeout(8000);
            c.setRequestProperty("User-Agent", "Mozilla/5.0");
            if (!remote && token != null) c.setRequestProperty("Authorization", token);
            int code = c.getResponseCode();
            if (code != 200) return null;
            byte[] data = readAll(c.getInputStream());
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(data, 0, data.length, bounds);
            int sample = 1;
            int max = Math.max(bounds.outWidth, bounds.outHeight);
            while (max / sample > 900) sample *= 2;
            BitmapFactory.Options opt = new BitmapFactory.Options();
            opt.inSampleSize = sample;
            return BitmapFactory.decodeByteArray(data, 0, data.length, opt);
        } catch (Exception e) {
            return null;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private static byte[] readAll(InputStream in) throws Exception {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
        in.close();
        return bo.toByteArray();
    }

    // ------------------------------------------------------------------ lyrics

    private void fetchLyrics(final String guid) {
        final Track curTrack = currentTrack();
        final boolean netease = curTrack != null && "netease".equals(curTrack.source);
        final long nid = curTrack == null ? 0 : curTrack.nid;
        final String title = curTrack == null || curTrack.title == null ? "" : curTrack.title;
        final String artist = curTrack == null || curTrack.artist == null ? "" : curTrack.artist;
        io.execute(new Runnable() {
            @Override
            public void run() {
                List<LyricLine> lines = Collections.emptyList();
                // 1) 优先取歌曲自身来源的歌词
                if (netease) {
                    try {
                        JSONObject root = new JSONObject(ncmGet("/lyric?id=" + nid + "&timestamp=" + System.currentTimeMillis()));
                        JSONObject lrc = root.optJSONObject("lrc");
                        if (lrc != null) lines = parseLrc(lrc.optString("lyric", ""), 0);
                    } catch (Exception ignored) {}
                } else {
                    try {
                        JSONObject d = apiGet("lyric/list?trackGUID=" + enc(guid));
                        JSONArray la = d.optJSONArray("list");
                        if (la != null && la.length() > 0) {
                            String pref = d.optString("preferred", "");
                            JSONObject chosen = null;
                            for (int i = 0; i < la.length(); i++) {
                                JSONObject o = la.optJSONObject(i);
                                if (o == null) continue;
                                if (chosen == null) chosen = o;
                                if (!pref.isEmpty() && pref.equals(o.optString("guid", ""))) {
                                    chosen = o;
                                    break;
                                }
                            }
                            if (chosen != null) {
                                lines = parseLrc(chosen.optString("content", ""), chosen.optLong("offset", 0));
                            }
                        }
                    } catch (Exception ignored) {}
                }
                // 2) 自身没有歌词（比如飞牛本地曲库里的歌）→ 自动到网易云按“歌名+歌手”匹配在线歌词
                if (lines.isEmpty()) {
                    lines = fetchOnlineLyricFromNetease(title, artist);
                }
                if (lines.isEmpty()) return;
                final List<LyricLine> out = lines;
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        Track now = currentTrack();
                        if (now != null && guid.equals(now.guid)) lyrics = out;
                    }
                });
            }
        });
    }

    /** 在线歌词兜底：用网易云搜索“歌名 + 歌手”，取前几个候选的 LRC 歌词。 */
    private List<LyricLine> fetchOnlineLyricFromNetease(String title, String artist) {
        try {
            String kw = (title == null ? "" : title) + " " + (artist == null ? "" : artist);
            kw = kw.trim();
            if (kw.isEmpty()) return Collections.emptyList();
            JSONObject s = new JSONObject(ncmGet("/search?keywords=" + enc(kw) + "&limit=5&type=1&timestamp=" + System.currentTimeMillis()));
            JSONObject result = s.optJSONObject("result");
            JSONArray songs = result == null ? null : result.optJSONArray("songs");
            if (songs == null || songs.length() == 0) return Collections.emptyList();
            int tries = Math.min(songs.length(), 3);
            for (int i = 0; i < tries; i++) {
                JSONObject o = songs.optJSONObject(i);
                if (o == null) continue;
                long id = o.optLong("id", 0);
                if (id <= 0) continue;
                try {
                    JSONObject root = new JSONObject(ncmGet("/lyric?id=" + id + "&timestamp=" + System.currentTimeMillis()));
                    JSONObject lrc = root.optJSONObject("lrc");
                    if (lrc == null) continue;
                    List<LyricLine> lines = parseLrc(lrc.optString("lyric", ""), 0);
                    if (!lines.isEmpty()) return lines;
                } catch (Exception ignored) {}
            }
        } catch (Exception ignored) {}
        return Collections.emptyList();
    }

    private static List<LyricLine> parseLrc(String content, long offset) {
        List<LyricLine> out = new ArrayList<LyricLine>();
        if (content == null) return out;
        String[] rows = content.replace("\r", "").split("\n");
        java.util.regex.Pattern pat = java.util.regex.Pattern.compile("\\[(\\d{1,3}):(\\d{1,2})(?:[.:](\\d{1,3}))?\\]");
        for (String row : rows) {
            java.util.regex.Matcher m = pat.matcher(row);
            List<Long> times = new ArrayList<Long>();
            int end = 0;
            while (m.find()) {
                int min = Integer.parseInt(m.group(1));
                int sec = Integer.parseInt(m.group(2));
                String frac = m.group(3);
                int ms = 0;
                if (frac != null) {
                    if (frac.length() == 1) ms = Integer.parseInt(frac) * 100;
                    else if (frac.length() == 2) ms = Integer.parseInt(frac) * 10;
                    else ms = Integer.parseInt(frac);
                }
                times.add(min * 60000L + sec * 1000L + ms);
                end = m.end();
            }
            if (times.isEmpty()) continue;
            String text = row.substring(end).trim();
            if (text.isEmpty()) continue;
            for (Long t : times) out.add(new LyricLine(t - offset, text));
        }
        Collections.sort(out, new java.util.Comparator<LyricLine>() {
            @Override
            public int compare(LyricLine a, LyricLine b) {
                return a.t < b.t ? -1 : (a.t > b.t ? 1 : 0);
            }
        });
        return out;
    }

    public String[] currentLyrics(int pos) {
        List<LyricLine> ls = lyrics;
        if (ls == null || ls.isEmpty()) return null;
        int cur = -1;
        for (int i = 0; i < ls.size(); i++) {
            if (ls.get(i).t <= pos) cur = i;
            else break;
        }
        if (cur < 0) return new String[]{"", ls.get(0).text};
        String now = ls.get(cur).text;
        String next = cur + 1 < ls.size() ? ls.get(cur + 1).text : "";
        return new String[]{now, next};
    }

    // ------------------------------------------------------------------ media session

    private void setupSession() {
        try {
            session = new MediaSession(ctx, "fnterm");
            session.setCallback(new MediaSession.Callback() {
                @Override
                public void onPlay() {
                    if (!playing) toggle();
                }

                @Override
                public void onPause() {
                    if (playing) toggle();
                }

                @Override
                public void onSkipToNext() {
                    next(false);
                }

                @Override
                public void onSkipToPrevious() {
                    prev();
                }

                @Override
                public void onSeekTo(long pos) {
                    seekTo((int) pos);
                }
            });
            session.setActive(true);
        } catch (Exception ignored) {
        }
    }

    private void updateSession() {
        MediaSession s = session;
        if (s == null) return;
        try {
            Track t = currentTrack();
            if (t != null) {
                MediaMetadata.Builder mb = new MediaMetadata.Builder()
                        .putString(MediaMetadata.METADATA_KEY_TITLE, t.title)
                        .putString(MediaMetadata.METADATA_KEY_ARTIST, t.artist)
                        .putString(MediaMetadata.METADATA_KEY_ALBUM, t.album)
                        .putLong(MediaMetadata.METADATA_KEY_DURATION, durationMs);
                Bitmap cover = cachedCover(t.coverId);
                if (cover != null) mb.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, cover);
                s.setMetadata(mb.build());
            }
            long actions = PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE
                    | PlaybackState.ACTION_PLAY_PAUSE | PlaybackState.ACTION_SKIP_TO_NEXT
                    | PlaybackState.ACTION_SKIP_TO_PREVIOUS | PlaybackState.ACTION_SEEK_TO;
            int state = preparing ? PlaybackState.STATE_BUFFERING
                    : (playing ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED);
            s.setPlaybackState(new PlaybackState.Builder()
                    .setActions(actions)
                    .setState(state, positionMs(), playing ? 1.0f : 0.0f)
                    .build());
        } catch (Exception ignored) {
        }
    }

    private static String friendly(Exception e) {
        String m = e.getMessage();
        if (m == null || m.trim().isEmpty()) return "网络错误";
        if (m.contains("timeout") || m.contains("timed out") || m.contains("ETIMEDOUT")) return "连接超时";
        if (m.contains("Failed to connect") || m.contains("refused")) return "无法连接服务器";
        if (m.contains("Unable to resolve host") || m.contains("UnknownHost")) return "无法解析服务器地址";
        return m;
    }
}
