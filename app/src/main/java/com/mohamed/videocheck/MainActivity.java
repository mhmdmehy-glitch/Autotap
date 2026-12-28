package com.mohamed.videocheck;

import android.app.Activity;
import android.content.*;
import android.database.Cursor;
import android.media.AudioManager;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.view.WindowManager;
import android.webkit.*;
import org.json.*;
import java.io.*;
import java.net.*;
import java.security.MessageDigest;

public class MainActivity extends Activity {
    private WebView web;
    private SharedPreferences prefs;
    private volatile File video;
    private volatile String youtube;
    private volatile String mime = "video/mp4";
    private volatile double duration;
    private volatile boolean busy;
    private Intent pending;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("s", MODE_PRIVATE);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        web = new WebView(this);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(true);
        web.setWebChromeClient(new WebChromeClient());
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return true; }
        });
        web.addJavascriptInterface(new Bridge(), "Native");
        pending = b == null ? getIntent() : null;
        if (android.os.Build.VERSION.SDK_INT >= 33) requestPermissions(new String[] { "android.permission.POST_NOTIFICATIONS" }, 2);
        setContentView(web);
        web.loadUrl("file:///android_asset/index.html");
    }

    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); handle(i); }

    @Override protected void onPause() { super.onPause(); web.evaluateJavascript("window.pauseVideo&&pauseVideo()", null); }

    private void handle(Intent i) {
        if (i == null || !Intent.ACTION_SEND.equals(i.getAction())) return;
        Uri u = i.getParcelableExtra(Intent.EXTRA_STREAM);
        if (u != null) load(u);
        else {
            String t = i.getStringExtra(Intent.EXTRA_TEXT);
            if (t != null) link(t);
        }
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        if (req == 3 && res == RESULT_OK && data != null && data.getData() != null) {
            try {
                File tmp = new File(getFilesDir(), "rules.tmp");
                Files2.save(getContentResolver().openInputStream(data.getData()), tmp);
                if (tmp.length() == 0 || tmp.length() > 600000) { tmp.delete(); js("onError", "ملف القواعد فاضي أو كبير قوي"); return; }
                if (!tmp.renameTo(new File(getFilesDir(), "rules.txt"))) throw new IOException("مااتحفظش");
                js("onRules", "");
            } catch (Exception e) { js("onError", "فشل فتح القواعد: " + e.getMessage()); }
            return;
        }
        if (req == 1 && res == RESULT_OK && data != null && data.getData() != null) load(data.getData());
    }

    private void js(final String fn, final String arg) {
        runOnUiThread(new Runnable() {
            @Override public void run() {
                web.evaluateJavascript("window." + fn + "(" + JSONObject.quote(arg) + ")", null);
            }
        });
    }

    private boolean begin() {
        if (busy) { js("onError", "استنى العملية الحالية تخلص"); return false; }
        busy = true;
        return true;
    }

    private void load(final Uri u) {
        if (!"content".equals(u.getScheme())) { js("onError", "مش قادر أقرأ الملف ده"); return; }
        if (!begin()) return;
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    String name = "video.mp4";
                    Cursor c = getContentResolver().query(u, null, null, null, null);
                    if (c != null) {
                        int col = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                        if (c.moveToFirst() && col >= 0 && c.getString(col) != null) name = c.getString(col);
                        c.close();
                    }
                    String type = getContentResolver().getType(u);
                    store(getContentResolver().openInputStream(u), name, type);
                } catch (Exception e) { js("onError", "فشل فتح الفيديو: " + e.getMessage()); }
                finally { busy = false; }
            }
        }).start();
    }

    /** Copies the video into the app and fingerprints every byte of it. */
    private void store(InputStream in, String name, String type) throws Exception {
        js("onStatus", "بنسخ الفيديو وبحسب البصمة…");
        File[] old = getFilesDir().listFiles();
        if (old != null) for (File f : old) if (f.getName().startsWith("v_")) f.delete();
        File out = new File(getFilesDir(), "v_" + System.currentTimeMillis() + ".mp4");
        String hash = Files2.save(in, out);
        double[] info = Files2.probe(out);
        if (info == null) throw new IOException("الملف مش فيديو سليم");
        int w = (int) info[0], h = (int) info[1];
        double d = info[2];
        js("onStatus", "بقيس مستوى الصوت…");
        double[] levels = Audio.measure(out.getPath());
        video = out;
        youtube = null;
        duration = d;
        mime = type != null && type.startsWith("video/") ? type : "video/mp4";
        js("onVideo", new JSONObject().put("url", Uri.fromFile(out).toString()).put("name", name)
                .put("audio", Meter.problem(levels[0], levels[1])).put("hash", hash).put("w", w).put("h", h).put("duration", d).toString());
    }

    private void link(String text) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("https://\\S+").matcher(text);
        if (!m.find()) { js("onError", "مفيش لينك https"); return; }
        final String url = m.group();
        String host = Uri.parse(url).getHost();
        if (host != null && (host.equals("youtu.be") || host.equals("youtube.com") || host.endsWith(".youtube.com"))) {
            if (busy) { js("onError", "استنى العملية الحالية تخلص"); return; }
            youtube = url;
            video = null;
            duration = 0;
            js("onLink", url);
            return;
        }
        if (!begin()) return;
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    HttpURLConnection c = Files2.open(Files2.direct(url));
                    String type = c.getContentType();
                    boolean drive = !Files2.direct(url).equals(url);
                    if (drive && type != null && type.startsWith("application/octet-stream")) type = "video/mp4";
                    if (type == null || !type.startsWith("video/"))
                        throw new IOException(drive ? "ملف Drive مش مشارك أو مش فيديو. افتحه من زرار «اختار الفيديو»" : "اللينك ده مش ملف فيديو مباشر. تيك توك وفيسبوك وإنستجرام: نزّل الفيديو وشاركه للتطبيق");
                    store(c.getInputStream(), "video-from-link.mp4", type);
                } catch (Exception e) { js("onError", e.getMessage()); }
                finally { busy = false; }
            }
        }).start();
    }

    private void review(final String prompt, final String model, final String tag) {
        if (!model.matches("[A-Za-z0-9._-]+")) { js("onError", "اسم الموديل غلط"); return; }
        if (prefs.getString("key", "").isEmpty()) { js("onError", "حط مفتاح Gemini من الإعدادات الأول"); return; }
        final File f = video;
        final String yt = youtube, type = mime;
        final double d = duration;
        if (f == null && yt == null) { js("onError", "اختار فيديو الأول"); return; }
        if (!begin()) return;
        final Context app = getApplicationContext();
        prefs.edit().remove("result_" + tag).apply();
        try { app.startForegroundService(new Intent(app, WorkService.class)); } catch (Exception ignored) { }
        new Thread(new Runnable() {
            @Override public void run() {
                String name = null;
                String end = "الفحص فشل، افتح التطبيق وجرّب تاني";
                Gemini g = new Gemini(prefs.getString("key", ""), x -> js("onStatus", x));
                try {
                    String uri = yt;
                    if (f != null) {
                        String[] up = g.upload(f, type);
                        name = up[0];
                        uri = up[1];
                    }
                    js("onStatus", "بيتفرج ويسمع ويدوّر على العيوب…");
                    String mt = f != null ? type : null;
                    boolean fast = d > 0 && d <= 180;
                    String out = g.ask(model, uri, mt, prompt, fast, true)[0];
                    String result = new JSONObject().put("tag", tag).put("text", out).toString();
                    prefs.edit().putString("result_" + tag, result).apply();
                    end = "الفحص خلص، افتح وشوف العيوب";
                    js("onAI", result);
                } catch (Exception e) { js("onError", "الفحص فشل: " + e.getMessage()); }
                finally {
                    if (name != null) g.delete(name);
                    busy = false;
                    try { app.startService(new Intent(app, WorkService.class).putExtra("end", end)); } catch (Exception ignored) { }
                }
            }
        }).start();
    }

    class Bridge {
        @JavascriptInterface public void ready() {
            runOnUiThread(new Runnable() {
                @Override public void run() { Intent i = pending; pending = null; handle(i); }
            });
        }
        @JavascriptInterface public String saved(String tag) { return prefs.getString("result_" + tag, ""); }
        @JavascriptInterface public void pick() {
            Intent i = new Intent(Intent.ACTION_GET_CONTENT).setType("video/*").addCategory(Intent.CATEGORY_OPENABLE);
            startActivityForResult(i, 1);
        }
        @JavascriptInterface public void pickRules() {
            startActivityForResult(new Intent(Intent.ACTION_GET_CONTENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE), 3);
        }
        @JavascriptInterface public String rules() {
            try {
                File f = new File(getFilesDir(), "rules.txt");
                return f.exists() ? new String(java.nio.file.Files.readAllBytes(f.toPath()), "UTF-8") : "";
            } catch (Exception e) { return ""; }
        }
        @JavascriptInterface public String startBot(String token, String channel, String model, boolean bots) {
            SharedPreferences.Editor e = prefs.edit();
            if (!token.trim().isEmpty()) e.putString("bot_token", token.trim());
            e.putString("bot_channel", channel.trim()).putString("bot_model", model.trim()).putBoolean("bot_bots", bots).commit();
            if (prefs.getString("bot_token", "").isEmpty()) return "حط توكن البوت";
            if (!channel.trim().matches("\\d{15,22}")) return "رقم القناة لازم يكون أرقام بس";
            if (!model.trim().matches("[A-Za-z0-9._-]+")) return "اسم الموديل غلط";
            if (prefs.getString("key", "").isEmpty()) return "حط مفتاح Gemini الأول";
            stopService(new Intent(MainActivity.this, BotService.class));
            startForegroundService(new Intent(MainActivity.this, BotService.class));
            return "";
        }
        @JavascriptInterface public void stopBot() { stopService(new Intent(MainActivity.this, BotService.class)); }
        @JavascriptInterface public String botStatus() {
            return BotService.running ? prefs.getString("bot_status", "بيبدأ…") : "البوت واقف";
        }
        @JavascriptInterface public String botChannel() { return prefs.getString("bot_channel", ""); }
        @JavascriptInterface public void battery() {
            startActivity(new Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
        }
        @JavascriptInterface public void openLink(String url) { link(url); }
        @JavascriptInterface public void analyze(String prompt, String model, String tag) { review(prompt, model, tag); }
        @JavascriptInterface public void setKey(String k) { prefs.edit().putString("key", k.trim()).apply(); }
        @JavascriptInterface public boolean hasKey() { return !prefs.getString("key", "").isEmpty(); }
        @JavascriptInterface public int volume() {
            return ((AudioManager) getSystemService(AUDIO_SERVICE)).getStreamVolume(AudioManager.STREAM_MUSIC);
        }
        @JavascriptInterface public void share(String t) {
            startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, t), "مشاركة التقرير"));
        }
    }
}
