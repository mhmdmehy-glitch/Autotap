package com.mohamed.videocheck;

import java.io.*;
import java.net.*;
import org.json.*;

final class Gemini {
    static final String API = "https://generativelanguage.googleapis.com";

    interface Progress { void say(String s); }

    private final String key;
    private final Progress progress;

    Gemini(String key, Progress progress) { this.key = key; this.progress = progress; }

    private HttpURLConnection api(String url) throws IOException {
        HttpURLConnection c = Files2.open(url);
        c.setRequestProperty("x-goog-api-key", key);
        return c;
    }

    static String body(HttpURLConnection c) throws IOException {
        int code = c.getResponseCode();
        InputStream in = code < 400 ? c.getInputStream() : c.getErrorStream();
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        if (in != null) {
            byte[] buf = new byte[8192];
            for (int n; (n = in.read(buf)) > 0; ) o.write(buf, 0, n);
            in.close();
        }
        String s = o.toString("UTF-8");
        if (code >= 400) {
            String why = code == 429 ? "خلصت حصتك المجانية مؤقتاً، جرّب بعدين"
                    : code == 404 ? "اسم الموديل مش موجود، غيّره من الإعدادات"
                    : code == 503 ? "السيرفر زحمة، جرّب تاني" : "خطأ من Gemini";
            throw new IOException(why + " (" + code + ") " + (s.length() > 300 ? s.substring(0, 300) : s));
        }
        return s;
    }

    private static void send(HttpURLConnection c, String json) throws IOException {
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type", "application/json");
        try (OutputStream o = c.getOutputStream()) { o.write(json.getBytes("UTF-8")); }
    }

    /** Uploads the video and waits until it is ready. Returns {name, uri}. */
    String[] upload(File f, String type) throws Exception {
        HttpURLConnection c = api(API + "/upload/v1beta/files");
        c.setRequestProperty("X-Goog-Upload-Protocol", "resumable");
        c.setRequestProperty("X-Goog-Upload-Command", "start");
        c.setRequestProperty("X-Goog-Upload-Header-Content-Length", String.valueOf(f.length()));
        c.setRequestProperty("X-Goog-Upload-Header-Content-Type", type);
        send(c, "{\"file\":{\"display_name\":\"review\"}}");
        String where = c.getHeaderField("x-goog-upload-url");
        if (where == null) { body(c); throw new IOException("الرفع مابدأش"); }
        HttpURLConnection up = Files2.open(where);
        up.setRequestMethod("POST");
        up.setDoOutput(true);
        up.setFixedLengthStreamingMode(f.length());
        up.setRequestProperty("X-Goog-Upload-Offset", "0");
        up.setRequestProperty("X-Goog-Upload-Command", "upload, finalize");
        try (InputStream in = new FileInputStream(f); OutputStream o = up.getOutputStream()) {
            byte[] buf = new byte[1 << 16];
            long sent = 0;
            int last = -1;
            for (int n; (n = in.read(buf)) > 0; ) {
                o.write(buf, 0, n);
                sent += n;
                int p = (int) (sent * 100 / f.length());
                if (p / 5 != last) { last = p / 5; progress.say("بيترفع " + p + "%"); }
            }
        }
        JSONObject info = new JSONObject(body(up)).getJSONObject("file");
        String name = info.getString("name");
        try {
            for (int i = 0; "PROCESSING".equals(info.optString("state")) && i < 200; i++) {
                progress.say("Gemini بيجهز الفيديو…");
                Thread.sleep(3000);
                info = new JSONObject(body(api(API + "/v1beta/" + name)));
            }
            if (!"ACTIVE".equals(info.optString("state"))) throw new IOException("الفيديو ماتجهزش");
            return new String[] { name, info.getString("uri") };
        } catch (Exception e) {
            delete(name);
            throw e;
        }
    }

    void delete(String name) {
        try {
            HttpURLConnection c = api(API + "/v1beta/" + name);
            c.setRequestMethod("DELETE");
            c.getResponseCode();
        } catch (Exception ignored) { }
    }

    private String generate(String model, String uri, String type, String prompt, boolean fast, boolean json) throws Exception {
        JSONArray parts = new JSONArray();
        if (uri != null) {
            JSONObject file = new JSONObject().put("fileUri", uri);
            if (type != null) file.put("mimeType", type);
            JSONObject v = new JSONObject().put("fileData", file);
            if (fast) v.put("videoMetadata", new JSONObject().put("fps", 2));
            parts.put(v);
        }
        parts.put(new JSONObject().put("text", prompt));
        JSONObject config = new JSONObject().put("temperature", 0.2);
        if (json) config.put("responseMimeType", "application/json");
        JSONObject req = new JSONObject()
                .put("contents", new JSONArray().put(new JSONObject().put("parts", parts)))
                .put("generationConfig", config);
        HttpURLConnection c = api(API + "/v1beta/models/" + model + ":generateContent");
        send(c, req.toString());
        JSONObject res = new JSONObject(body(c));
        JSONArray out = res.getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts");
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < out.length(); i++)
            if (!out.getJSONObject(i).optBoolean("thought")) s.append(out.getJSONObject(i).optString("text"));
        return s.toString();
    }

    /** Busy servers or used-up quota: wait, try again, then move to a backup model. Returns {text, model used}. */
    String[] ask(String model, String uri, String type, String prompt, boolean fast, boolean json) throws Exception {
        String[] models = { model, model, "gemini-3.6-flash", "gemini-3.5-flash-lite" };
        IOException last = null;
        for (int i = 0; i < models.length; i++) {
            try {
                try { return new String[] { generate(models[i], uri, type, prompt, fast, json), models[i] }; }
                catch (IOException e) {
                    if (!fast || !String.valueOf(e.getMessage()).contains("(400)")) throw e;
                    return new String[] { generate(models[i], uri, type, prompt, false, json), models[i] };
                }
            } catch (IOException e) {
                String why = String.valueOf(e.getMessage());
                if (!why.contains("(503)") && !why.contains("(500)") && !why.contains("(429)") && !why.contains("(404)")) throw e;
                last = e;
                if (i < models.length - 1) {
                    progress.say("السيرفر زحمة، بحاول تاني (" + (i + 2) + " من " + models.length + ")…");
                    Thread.sleep(8000);
                }
            }
        }
        throw last;
    }
}
