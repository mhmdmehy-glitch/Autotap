package com.mohamed.videocheck;

import android.media.*;
import java.nio.*;

/** Decodes a video's audio track on the phone and measures it. */
final class Audio {
    /** {LUFS, true peak}; NaN when this phone could not decode it; -infinity when there is no audio. */
    static double[] measure(String path) {
        MediaExtractor ex = new MediaExtractor();
        MediaCodec codec = null;
        try {
            ex.setDataSource(path);
            MediaFormat f = null;
            for (int i = 0; i < ex.getTrackCount(); i++) {
                MediaFormat t = ex.getTrackFormat(i);
                if (t.getString(MediaFormat.KEY_MIME).startsWith("audio/")) { f = t; ex.selectTrack(i); break; }
            }
            if (f == null) return new double[] { Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY };
            codec = MediaCodec.createDecoderByType(f.getString(MediaFormat.KEY_MIME));
            codec.configure(f, null, null, 0);
            codec.start();
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            Meter meter = null;
            boolean fed = false, floats = false;
            int rate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE), ch = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT), idle = 0;
            float[] s = new float[0];
            while (idle < 500) {
                if (!fed) {
                    int in = codec.dequeueInputBuffer(10000);
                    if (in >= 0) {
                        int n = ex.readSampleData(codec.getInputBuffer(in), 0);
                        if (n < 0) { codec.queueInputBuffer(in, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); fed = true; }
                        else { codec.queueInputBuffer(in, 0, n, ex.getSampleTime(), 0); ex.advance(); }
                    }
                }
                int out = codec.dequeueOutputBuffer(info, 10000);
                if (out == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    MediaFormat o = codec.getOutputFormat();
                    rate = o.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                    ch = o.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                    floats = o.containsKey(MediaFormat.KEY_PCM_ENCODING) && o.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT;
                } else if (out >= 0) {
                    idle = 0;
                    ByteBuffer b = codec.getOutputBuffer(out);
                    b.position(info.offset);
                    b.limit(info.offset + info.size);
                    b.order(ByteOrder.nativeOrder());
                    int n = info.size / (floats ? 4 : 2);
                    if (s.length < n) s = new float[n];
                    if (floats) b.asFloatBuffer().get(s, 0, n);
                    else { ShortBuffer sh = b.asShortBuffer(); for (int i = 0; i < n; i++) s[i] = sh.get() / 32768f; }
                    if (meter == null) meter = new Meter(rate, ch);
                    meter.add(s, n);
                    codec.releaseOutputBuffer(out, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0)
                        return new double[] { meter.integrated(), meter.truePeak() };
                } else if (fed) idle++;
            }
        } catch (Exception e) {
            // reported as "not measured"
        } finally {
            if (codec != null) codec.release();
            ex.release();
        }
        return new double[] { Double.NaN, Double.NaN };
    }
}
