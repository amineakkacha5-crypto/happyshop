package ci553.happyshop.utility;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.Clip;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.LineEvent;
import java.io.ByteArrayInputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Optional generated ambient music and interface sounds; gracefully silent if audio is unavailable. */
public final class Soundscape {
    private static final float SAMPLE_RATE = 22_050;
    private static final AudioFormat FORMAT = new AudioFormat(SAMPLE_RATE, 16, 1, true, false);
    private static final ExecutorService AUDIO = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "happyshop-audio");
        thread.setDaemon(true);
        return thread;
    });
    private static Clip musicClip;

    private Soundscape() {}

    public static void restorePreferences() {
        if (ExperiencePreferences.musicEnabled()) AUDIO.execute(Soundscape::startMusic);
    }

    public static void setMusicEnabled(boolean enabled) {
        ExperiencePreferences.setMusicEnabled(enabled);
        AUDIO.execute(enabled ? Soundscape::startMusic : Soundscape::stopMusic);
    }

    public static void setSoundsEnabled(boolean enabled) {
        ExperiencePreferences.setSoundsEnabled(enabled);
    }

    public static void buttonClick() {
        if (!ExperiencePreferences.soundsEnabled()) return;
        AUDIO.execute(() -> playTone(new double[]{880}, 0.045, 0.10));
    }

    public static void notification() {
        if (!ExperiencePreferences.soundsEnabled()) return;
        AUDIO.execute(() -> playTone(new double[]{587, 784, 988}, 0.12, 0.18));
    }

    public static void close() {
        AUDIO.execute(Soundscape::stopMusic);
        AUDIO.shutdown();
    }

    private static synchronized void startMusic() {
        if (musicClip != null && musicClip.isOpen()) return;
        try {
            byte[] music = createAmbientLoop();
            Clip clip = AudioSystem.getClip();
            clip.open(FORMAT, music, 0, music.length);
            musicClip = clip;
            clip.loop(Clip.LOOP_CONTINUOUSLY);
            clip.start();
        } catch (Exception ignored) {
            musicClip = null;
        }
    }

    private static synchronized void stopMusic() {
        if (musicClip != null) {
            musicClip.stop();
            musicClip.close();
            musicClip = null;
        }
    }

    private static void playTone(double[] frequencies, double noteSeconds, double volume) {
        try {
            int noteSamples = Math.max(1, (int) (SAMPLE_RATE * noteSeconds));
            byte[] audio = new byte[noteSamples * frequencies.length * 2];
            int index = 0;
            for (double frequency : frequencies) {
                for (int i = 0; i < noteSamples; i++) {
                    double envelope = Math.min(1.0, Math.min(i / 250.0, (noteSamples - i) / 450.0));
                    short sample = (short) (Math.sin(2 * Math.PI * frequency * i / SAMPLE_RATE) * volume * envelope * Short.MAX_VALUE);
                    audio[index++] = (byte) (sample & 0xff);
                    audio[index++] = (byte) ((sample >> 8) & 0xff);
                }
            }
            playClip(audio);
        } catch (Exception ignored) {
            // Sound is an optional enhancement; UI actions must still work without an audio device.
        }
    }

    private static void playClip(byte[] audio) throws Exception {
        ByteArrayInputStream bytes = new ByteArrayInputStream(audio);
        try (var stream = new javax.sound.sampled.AudioInputStream(bytes, FORMAT, audio.length / FORMAT.getFrameSize())) {
            DataLine.Info info = new DataLine.Info(Clip.class, FORMAT);
            Clip clip = (Clip) AudioSystem.getLine(info);
            clip.open(stream);
            clip.addLineListener(event -> {
                if (event.getType() == LineEvent.Type.STOP) clip.close();
            });
            clip.start();
        }
    }

    private static byte[] createAmbientLoop() {
        int durationSeconds = 12;
        int samples = (int) (SAMPLE_RATE * durationSeconds);
        byte[] audio = new byte[samples * 2];
        double[][] chords = {
                {146.83, 220.00, 293.66, 369.99},
                {123.47, 185.00, 246.94, 293.66},
                {98.00, 146.83, 196.00, 246.94},
                {110.00, 164.81, 220.00, 293.66}
        };
        int samplesPerChord = samples / chords.length;
        for (int i = 0; i < samples; i++) {
            int chord = Math.min(chords.length - 1, i / samplesPerChord);
            int localSample = i % samplesPerChord;
            double localSeconds = localSample / SAMPLE_RATE;
            double fadeIn = Math.min(1.0, localSeconds / 0.5);
            double fadeOut = Math.min(1.0, (3.0 - localSeconds) / 0.5);
            double envelope = Math.max(0, Math.min(fadeIn, fadeOut));
            double wave = 0;
            for (int voice = 0; voice < chords[chord].length; voice++) {
                double frequency = chords[chord][voice];
                wave += Math.sin(2 * Math.PI * frequency * i / SAMPLE_RATE) / (voice + 1.0);
            }
            wave += 0.3 * Math.sin(2 * Math.PI * 440 * i / SAMPLE_RATE);
            short sample = (short) (wave * envelope * 0.035 * Short.MAX_VALUE);
            audio[i * 2] = (byte) (sample & 0xff);
            audio[i * 2 + 1] = (byte) ((sample >> 8) & 0xff);
        }
        return audio;
    }
}
