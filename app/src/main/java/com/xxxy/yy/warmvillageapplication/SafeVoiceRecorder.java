package com.xxxy.yy.warmvillageapplication;

import android.annotation.SuppressLint;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.io.ByteArrayOutputStream;

/**
 * 语音报平安录音器：16k / 单声道 / 16bit PCM，录完后输出 WAV 字节，供 /api/asr 识别。
 * 最长 15 秒，到时自动停止并回调 onAutoStop。
 */
public final class SafeVoiceRecorder {

    public interface Listener {
        void onAutoStop();
    }

    private static final int SAMPLE_RATE = 16000;
    private static final int MAX_MS = 15000;
    private static final int MIN_MS = 800;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Listener listener;

    private AudioRecord record;
    private Thread thread;
    private ByteArrayOutputStream pcm;
    private volatile boolean reading;
    private long startAt;
    private Runnable timeoutTask;

    public SafeVoiceRecorder(Listener listener) {
        this.listener = listener;
    }

    public boolean isRecording() {
        return record != null && reading;
    }

    @SuppressLint("MissingPermission")
    public boolean start() {
        cancel();
        int minBuf = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT);
        if (minBuf <= 0) {
            minBuf = 4096;
        }
        try {
            record = new AudioRecord(MediaRecorder.AudioSource.MIC, SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(minBuf, 4096));
        } catch (Exception e) {
            record = null;
            return false;
        }
        if (record.getState() != AudioRecord.STATE_INITIALIZED) {
            cancel();
            return false;
        }
        pcm = new ByteArrayOutputStream();
        startAt = SystemClock.elapsedRealtime();
        reading = true;
        try {
            record.startRecording();
        } catch (Exception e) {
            cancel();
            return false;
        }
        thread = new Thread(() -> {
            byte[] buf = new byte[3200];
            while (reading) {
                int n;
                try {
                    n = record.read(buf, 0, buf.length);
                } catch (Exception e) {
                    break;
                }
                if (n > 0) {
                    pcm.write(buf, 0, n);
                } else if (n < 0) {
                    break;
                }
            }
        }, "SafeVoiceRecorder");
        thread.start();
        timeoutTask = () -> {
            if (reading) {
                reading = false;
                if (listener != null) {
                    listener.onAutoStop();
                }
            }
        };
        main.postDelayed(timeoutTask, MAX_MS);
        return true;
    }

    /** 停止录音并返回 WAV 字节；时长过短或没有声音时抛出带提示的异常。 */
    public byte[] stop() throws Exception {
        if (timeoutTask != null) {
            main.removeCallbacks(timeoutTask);
            timeoutTask = null;
        }
        boolean hadRecord = record != null;
        long elapsed = SystemClock.elapsedRealtime() - startAt;
        reading = false;
        if (record != null) {
            try {
                if (record.getRecordingState() == AudioRecord.RECORDSTATE_RECORDING) {
                    record.stop();
                }
            } catch (Exception ignored) {
            }
        }
        if (thread != null) {
            try {
                thread.join(1200);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            thread = null;
        }
        byte[] raw = pcm == null ? new byte[0] : pcm.toByteArray();
        release();
        pcm = null;
        if (!hadRecord) {
            throw new Exception("录音未开始，请重试");
        }
        if (elapsed < MIN_MS || raw.length < SAMPLE_RATE * 2 * MIN_MS / 1000) {
            throw new Exception("说话时间太短，请按住按钮多说一会儿");
        }
        return normalizeToWav(raw);
    }

    /** 放弃本次录音并释放资源。 */
    public void cancel() {
        if (timeoutTask != null) {
            main.removeCallbacks(timeoutTask);
            timeoutTask = null;
        }
        reading = false;
        if (record != null) {
            try {
                if (record.getRecordingState() == AudioRecord.RECORDSTATE_RECORDING) {
                    record.stop();
                }
            } catch (Exception ignored) {
            }
        }
        if (thread != null) {
            try {
                thread.join(600);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            thread = null;
        }
        release();
        pcm = null;
    }

    private void release() {
        if (record != null) {
            try {
                record.release();
            } catch (Exception ignored) {
            }
            record = null;
        }
    }

    /** 计算音量、适当增益后写入 44 字节 WAV 头。 */
    private static byte[] normalizeToWav(byte[] pcm) throws Exception {
        int n = pcm.length / 2 * 2;
        if (n < 2) {
            throw new Exception("没有录到声音，请再试一次");
        }
        int peak = 0;
        for (int i = 0; i + 1 < n; i += 2) {
            int s = (short) ((pcm[i] & 0xFF) | ((pcm[i + 1] & 0xFF) << 8));
            int a = Math.abs(s);
            if (a > peak) {
                peak = a;
            }
        }
        if (peak < 260) {
            throw new Exception("没有听到您的声音，请靠近手机再试一次");
        }
        if (peak < 20000) {
            double gain = Math.min(6.0, 22000.0 / peak);
            for (int i = 0; i + 1 < n; i += 2) {
                int s = (short) ((pcm[i] & 0xFF) | ((pcm[i + 1] & 0xFF) << 8));
                int v = (int) Math.round(s * gain);
                if (v > 32767) {
                    v = 32767;
                } else if (v < -32768) {
                    v = -32768;
                }
                pcm[i] = (byte) (v & 0xFF);
                pcm[i + 1] = (byte) ((v >> 8) & 0xFF);
            }
        }
        byte[] wav = new byte[44 + n];
        writeAscii(wav, 0, "RIFF");
        writeInt(wav, 4, 36 + n);
        writeAscii(wav, 8, "WAVE");
        writeAscii(wav, 12, "fmt ");
        writeInt(wav, 16, 16);
        writeShort(wav, 20, 1);
        writeShort(wav, 22, 1);
        writeInt(wav, 24, SAMPLE_RATE);
        writeInt(wav, 28, SAMPLE_RATE * 2);
        writeShort(wav, 32, 2);
        writeShort(wav, 34, 16);
        writeAscii(wav, 36, "data");
        writeInt(wav, 40, n);
        System.arraycopy(pcm, 0, wav, 44, n);
        return wav;
    }

    private static void writeAscii(byte[] d, int off, String s) {
        for (int i = 0; i < s.length(); i++) {
            d[off + i] = (byte) s.charAt(i);
        }
    }

    private static void writeInt(byte[] d, int off, int v) {
        d[off] = (byte) (v & 0xFF);
        d[off + 1] = (byte) ((v >> 8) & 0xFF);
        d[off + 2] = (byte) ((v >> 16) & 0xFF);
        d[off + 3] = (byte) ((v >> 24) & 0xFF);
    }

    private static void writeShort(byte[] d, int off, int v) {
        d[off] = (byte) (v & 0xFF);
        d[off + 1] = (byte) ((v >> 8) & 0xFF);
    }
}
