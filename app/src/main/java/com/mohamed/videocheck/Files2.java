package com.mohamed.videocheck;

import android.media.MediaMetadataRetriever;
import java.io.*;
import java.net.*;
import java.security.MessageDigest;
import java.util.regex.*;

/** Downloads, fingerprints and describes files. */
final class Files2 {
    static final long MAX = 700L * 1024 * 1024;

    static HttpURLConnection open(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(30000);
        c.setReadTimeout(600000);
        return c;
    }

    /** Turns a Google Drive share link into a direct download link. Other links pass through. */
    static String direct(String url) {
        Matcher m = Pattern.compile("https://drive\\.google\\.com/(?:file/d/|open\\?id=|uc\\?(?:[^#]*&)?id=)([A-Za-z0-9_-]{10,})").matcher(url);
        return m.find() ? "https://drive.usercontent.google.com/download?export=download&confirm=t&id=" + m.group(1) : url;
    }

    /** Writes the stream to a file and returns the SHA-256 of every byte. */
    static String save(InputStream in, File out) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        byte[] buf = new byte[1 << 16];
        long total = 0;
        try (InputStream src = in; OutputStream o = new FileOutputStream(out)) {
            for (int n; (n = src.read(buf)) > 0; ) {
                if ((total += n) > MAX) throw new IOException("الملف أكبر من 700 ميجا");
                o.write(buf, 0, n);
                md.update(buf, 0, n);
            }
        }
        StringBuilder hex = new StringBuilder();
        for (byte x : md.digest()) hex.append(String.format("%02x", x & 255));
        return hex.toString();
    }

    /** {width, height, seconds}, or null when it is not a playable video. */
    static double[] probe(File f) {
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            r.setDataSource(f.getPath());
            double w = num(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH));
            double h = num(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT));
            int rot = (int) num(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION));
            if (rot == 90 || rot == 270) { double t = w; w = h; h = t; }
            double d = num(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)) / 1000.0;
            return w == 0 || d == 0 ? null : new double[] { w, h, d };
        } catch (Exception e) {
            return null;
        } finally {
            try { r.release(); } catch (Exception ignored) { }
        }
    }

    private static double num(String s) {
        try { return Double.parseDouble(s); } catch (Exception e) { return 0; }
    }
}
