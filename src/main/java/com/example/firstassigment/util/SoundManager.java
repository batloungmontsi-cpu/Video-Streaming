package com.example.firstassigment.util;

import javafx.scene.media.AudioClip;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.Map;

/**
 * Generates tiny WAV blips at runtime (no audio files shipped) and plays them
 * through JavaFX {@link AudioClip}.
 *
 * <p>The assignment expects sound feedback but forbids shipping media assets,
 * so each effect is synthesised mathematically: a short sine sweep with a
 * decaying envelope, wrapped in a 44-byte WAV header. Hover sounds are
 * throttled so sweeping the mouse across a row does not machine-gun the
 * speakers.</p>
 */
public final class SoundManager implements AutoCloseable {
    /**
     * The four interface sounds, each a short frequency sweep.
     * The numbers are (start Hz, end Hz, duration in seconds, volume).
     */
    public enum Effect {
        HOVER(920, 680, 0.07, 0.045),
        CLICK(150, 90, 0.15, 0.15),
        OPEN(720, 180, 0.18, 0.1),
        LOAD(660, 990, 0.17, 0.11);

        private final double startFrequency;
        private final double endFrequency;
        private final double duration;
        private final double volume;

        Effect(double startFrequency, double endFrequency, double duration, double volume) {
            this.startFrequency = startFrequency;
            this.endFrequency = endFrequency;
            this.duration = duration;
            this.volume = volume;
        }
    }

    private static final int SAMPLE_RATE = 22050; // CD-quality is unnecessary for tiny UI blips
    private final Map<Effect, AudioClip> clips = new EnumMap<>(Effect.class);
    private final Map<Effect, Path> files = new EnumMap<>(Effect.class);
    private boolean muted;
    private long lastHoverNanos;

    /**
     * Synthesises all four clips once at startup. If anything fails, already
     * created temp files are cleaned up before the exception is rethrown.
     */
    public SoundManager() throws IOException {
        try {
            for (Effect effect : Effect.values()) {
                Path file = Files.createTempFile("velvet-sound-", ".wav");
                files.put(effect, file);
                Files.write(file, createWave(effect));
                AudioClip clip = new AudioClip(file.toUri().toString());
                clip.setVolume(effect.volume);
                clips.put(effect, clip);
            }
        } catch (IOException | RuntimeException exception) {
            close();
            throw exception;
        }
    }

    /**
     * Plays one effect unless globally muted. Hover is rate-limited to once
     * per 200 ms; other effects play on every call.
     */
    public void play(Effect effect) {
        if (muted) return;
        if (effect == Effect.HOVER) {
            long now = System.nanoTime();
            if (now - lastHoverNanos < 200_000_000L) return;
            lastHoverNanos = now;
        }
        clips.get(effect).play();
    }

    /** Flips the mute flag and returns the new value for the header toggle. */
    public boolean toggleMuted() {
        muted = !muted;
        return muted;
    }

    /** Reports whether interface sounds are currently muted. */
    public boolean isMuted() {
        return muted;
    }

    /** Stops clips and deletes their temporary WAV files on application exit. */
    @Override
    public void close() {
        clips.values().forEach(AudioClip::stop);
        for (Path file : files.values()) {
            try {
                Files.deleteIfExists(file);
            } catch (IOException exception) {
                file.toFile().deleteOnExit();
            }
        }
        clips.clear();
        files.clear();
    }

    /**
     * Encodes one effect as a mono 16-bit PCM WAV byte array.
     *
     * <p>The waveform is a sine whose frequency slides linearly from start to
     * end; {@code (1 - progress)^2} is the amplitude envelope so the blip fades
     * out naturally instead of clicking. The 44-byte header describes the PCM
     * data that follows.</p>
     */
    private static byte[] createWave(Effect effect) {
        int samples = (int) (SAMPLE_RATE * effect.duration);
        ByteArrayOutputStream data = new ByteArrayOutputStream(samples * 2);
        double phase = 0;
        for (int i = 0; i < samples; i++) {
            double progress = (double) i / samples;
            double frequency = effect.startFrequency
                    + (effect.endFrequency - effect.startFrequency) * progress;
            phase += 2 * Math.PI * frequency / SAMPLE_RATE;
            double envelope = Math.pow(1 - progress, 2);
            double sample = Math.sin(phase) * envelope * 0.85;
            int value = (int) (sample * Short.MAX_VALUE);
            data.write(value & 0xff);
            data.write((value >>> 8) & 0xff);
        }

        byte[] pcm = data.toByteArray();
        ByteBuffer header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN);
        header.put(new byte[]{'R', 'I', 'F', 'F'});
        header.putInt(36 + pcm.length);
        header.put(new byte[]{'W', 'A', 'V', 'E', 'f', 'm', 't', ' '});
        header.putInt(16);
        header.putShort((short) 1);
        header.putShort((short) 1);
        header.putInt(SAMPLE_RATE);
        header.putInt(SAMPLE_RATE * 2);
        header.putShort((short) 2);
        header.putShort((short) 16);
        header.put(new byte[]{'d', 'a', 't', 'a'});
        header.putInt(pcm.length);

        ByteArrayOutputStream wave = new ByteArrayOutputStream(header.capacity() + pcm.length);
        try {
            wave.write(header.array());
            wave.write(pcm);
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
        return wave.toByteArray();
    }
}
