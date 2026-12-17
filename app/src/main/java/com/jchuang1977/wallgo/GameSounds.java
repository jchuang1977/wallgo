package com.jchuang1977.wallgo;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

final class GameSounds {
    private static final int RATE = 22050;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();

    void place() { play(520, 780, 90, .22); }
    void move() { play(340, 460, 115, .18); }
    void wall() { play(190, 125, 160, .25); }

    private void play(double first, double second, int durationMs, double volume) {
        worker.execute(() -> {
            int count = RATE * durationMs / 1000;
            short[] samples = new short[count];
            for (int i = 0; i < count; i++) {
                double t = i / (double) RATE;
                double fade = Math.min(1, i / (RATE * .008)) * Math.min(1, (count - i) / (RATE * .04));
                double wave = Math.sin(2 * Math.PI * first * t) * .7 + Math.sin(2 * Math.PI * second * t) * .3;
                samples[i] = (short) (wave * fade * volume * Short.MAX_VALUE);
            }
            AudioTrack track = new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                    .setAudioFormat(new AudioFormat.Builder().setSampleRate(RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                    .setBufferSizeInBytes(samples.length * 2).setTransferMode(AudioTrack.MODE_STATIC).build();
            try {
                track.write(samples, 0, samples.length);
                track.play();
                Thread.sleep(durationMs + 15L);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            } finally { track.release(); }
        });
    }
    void close() { worker.shutdownNow(); }
}
