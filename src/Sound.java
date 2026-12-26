import javax.sound.sampled.*;

/** Synthesised engine hum, so there are no audio files to ship. */
public final class Sound implements Runnable {
    private static final int RATE = 22050;
    volatile double revs;          // 0..1
    volatile boolean engine, muted;

    static Sound start() {
        Sound s = new Sound();
        Thread t = new Thread(s, "sound");
        t.setDaemon(true);
        t.start();
        return s;
    }

    @Override public void run() {
        AudioFormat f = new AudioFormat(RATE, 8, 1, true, false);
        try (SourceDataLine line = AudioSystem.getSourceDataLine(f)) {
            line.open(f, 2048);
            line.start();
            byte[] buf = new byte[512];
            double phase = 0;
            while (true) {
                for (int i = 0; i < buf.length; i++) {
                    double out = 0;
                    if (engine && !muted) {
                        phase = (phase + (45 + revs * 130) / RATE) % 1;
                        out = (phase * 2 - 1) * 9 + (phase < 0.5 ? 4 : -4);
                    }
                    buf[i] = (byte) out;
                }
                line.write(buf, 0, buf.length);
            }
        } catch (LineUnavailableException | IllegalArgumentException e) {
            System.err.println("No sound device: " + e.getMessage());
        }
    }
}
