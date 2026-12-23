import java.util.*;

/** A closed-loop circuit: centre line, road mesh, scenery and coin positions. */
public final class Track {
    static final String[] NAMES = {"Green Valley", "Dust Canyon", "Frost Peak", "Neon Night"};
    private static final int[][] THEME = { // sky top, horizon, ground, road, kerb, scenery
        {0x3f86e0, 0xbfe3ff, 0x58a447, 0x4a4d55, 0xe63946, 0x1f7a3d},
        {0xe2783c, 0xffd8a0, 0xd9a45b, 0x5a4f4a, 0xffffff, 0xa8522f},
        {0x5b7fb0, 0xdbe9f7, 0xeef4fa, 0x596273, 0x1d6fd1, 0x2f5d62},
        {0x05061a, 0x3a1c5e, 0x14142b, 0x24243a, 0x00f5d4, 0xff2fa0},
    };
    static final int SAMPLES = 400;
    static final double HALF_WIDTH = 8;

    final int id;
    final double[] x = new double[SAMPLES], z = new double[SAMPLES];
    final double length;
    final int skyTop, skyBottom;
    final Mesh ground = new Mesh();
    /** Road and scenery split into chunks so only nearby ones get drawn. */
    final List<Mesh> chunks = new ArrayList<>();
    final List<double[]> chunkCentres = new ArrayList<>();
    final List<double[]> coins = new ArrayList<>();

    Track(int id) {
        this.id = id;
        int[] t = THEME[id];
        skyTop = t[0];
        skyBottom = t[1];
        double r = 200 + id * 25;
        double[][] wob = {{2, 0.18, 3, 0.10}, {3, 0.22, 5, 0.06}, {2, 0.25, 5, 0.09}, {4, 0.14, 3, 0.16}};
        double[] k = wob[id];
        double total = 0;
        for (int i = 0; i < SAMPLES; i++) {
            double a = 2 * Math.PI * i / SAMPLES;
            double rad = r * (1 + k[1] * Math.sin(k[0] * a) + k[3] * Math.cos(k[2] * a + id));
            x[i] = Math.sin(a) * rad;
            z[i] = Math.cos(a) * rad;
        }
        for (int i = 0; i < SAMPLES; i++) total += Math.hypot(x[(i + 1) % SAMPLES] - x[i], z[(i + 1) % SAMPLES] - z[i]);
        length = total;
        buildGround(t[2]);
        buildChunks(t);
        buildCoins();
    }

    double heading(int i) {
        int j = (i + 1) % SAMPLES;
        return Math.atan2(x[j] - x[i], z[j] - z[i]);
    }

    /** Point at sample i, shifted sideways (positive = right of the driving direction). */
    float[] side(int i, double offset, double y) {
        i = Math.floorMod(i, SAMPLES);
        double h = heading(i);
        return Mesh.p(x[i] + Math.cos(h) * offset, y, z[i] - Math.sin(h) * offset);
    }

    int nearest(double px, double pz, int hint) {
        int best = hint;
        double bd = Double.MAX_VALUE;
        for (int d = -12; d <= 12; d++) {
            int i = Math.floorMod(hint + d, SAMPLES);
            double q = (px - x[i]) * (px - x[i]) + (pz - z[i]) * (pz - z[i]);
            if (q < bd) { bd = q; best = i; }
        }
        return best;
    }

    private void buildGround(int colour) {
        int n = 16;
        double size = 800, step = size * 2 / n;
        for (int i = 0; i < n; i++)
            for (int j = 0; j < n; j++) {
                double a = -size + i * step, b = -size + j * step;
                int c = (i + j) % 2 == 0 ? colour : Renderer.mix(colour, 0x000000, 0.05f);
                ground.quad(Mesh.p(a, -0.3, b), Mesh.p(a + step, -0.3, b),
                            Mesh.p(a + step, -0.3, b + step), Mesh.p(a, -0.3, b + step), c);
            }
    }

    private void buildChunks(int[] t) {
        Random rnd = new Random(100 + id);
        int per = 10;
        for (int start = 0; start < SAMPLES; start += per) {
            Mesh m = new Mesh();
            for (int i = start; i < start + per; i++) {
                double w = HALF_WIDTH;
                int road = i < 2 ? 0xf5f5f5 : (i / 2) % 2 == 0 ? t[3] : Renderer.mix(t[3], 0xffffff, 0.04f);
                m.quad(side(i, -w, 0), side(i, w, 0), side(i + 1, w, 0), side(i + 1, -w, 0), road);
                int kerb = i % 2 == 0 ? t[4] : 0xf5f5f5;
                for (int s = -1; s <= 1; s += 2)
                    m.quad(side(i, s * w, 0.02), side(i, s * (w + 1.2), 0.02),
                           side(i + 1, s * (w + 1.2), 0.02), side(i + 1, s * w, 0.02), kerb);
                if (i % 4 == 0 && i >= 2)
                    m.quad(side(i, -0.15, 0.03), side(i, 0.15, 0.03), side(i + 1, 0.15, 0.03), side(i + 1, -0.15, 0.03), 0xdddddd);
                if (i % 3 == 0) {
                    for (int s = -1; s <= 1; s += 2) {
                        float[] q = side(i, s * (w + 8 + rnd.nextDouble() * 22), 0);
                        if (clearOfRoad(q[0], q[2])) scenery(m, q[0], q[2], rnd, t[5]);
                    }
                }
            }
            if (start == 0) {   // start/finish gantry
                for (int s = -1; s <= 1; s += 2) {
                    float[] q = side(0, s * (HALF_WIDTH + 1.8), 0);
                    m.box(q[0], 3.5, q[2], 0.8, 7, 0.8, 0x333333);
                }
                for (int c = 0; c < 20; c++) {
                    double a = -9.8 + c * 0.98;
                    for (int row = 0; row < 2; row++)
                        m.quad(side(0, a, 6 + row * 0.6), side(0, a + 0.98, 6 + row * 0.6),
                               side(0, a + 0.98, 6.6 + row * 0.6), side(0, a, 6.6 + row * 0.6),
                               (c + row) % 2 == 0 ? 0x111111 : 0xffffff);
                }
            }
            chunks.add(m);
            int mid = start + per / 2;
            chunkCentres.add(new double[] {x[mid], z[mid]});
        }
    }

    private boolean clearOfRoad(double px, double pz) {
        for (int i = 0; i < SAMPLES; i += 2)
            if (Math.hypot(px - x[i], pz - z[i]) < HALF_WIDTH + 4) return false;
        return true;
    }

    private void scenery(Mesh m, double px, double pz, Random rnd, int colour) {
        double s = 0.7 + rnd.nextDouble();
        switch (id) {
            case 1 -> {   // mesas
                m.wedge(px, 0, pz, 5 * s, 3.5 * s, 6 * s, 5 * s, 3.5 * s, 0, colour);
                m.wedge(px, 6 * s, pz, 3 * s, 2.5 * s, 1.5 * s, 3 * s, 2.5 * s, 0, 0xc46a3f);
            }
            case 3 -> {   // neon towers
                double hgt = 6 + rnd.nextDouble() * 20;
                m.box(px, hgt / 2, pz, 3.5, hgt, 3.5, 0x1b1b3a);
                for (double y = 2; y < hgt; y += 3.5) m.box(px, y, pz, 3.6, 0.4, 3.6, rnd.nextBoolean() ? colour : 0x00d9ff);
            }
            default -> {  // pine trees
                m.box(px, s, pz, 0.6 * s, 2 * s, 0.6 * s, 0x6b4226);
                m.cone(px, 1.5 * s, pz, 2.4 * s, 3.5 * s, 6, colour);
                m.cone(px, 3.4 * s, pz, 1.7 * s, 3.0 * s, 6, id == 2 ? 0xffffff : colour);
            }
        }
    }

    private void buildCoins() {
        double[] lanes = {0, -4.5, 4.5, 2.5, -2.5};
        int lane = 0;
        for (int start = 20; start < SAMPLES - 10; start += 32, lane++)
            for (int k = 0; k < 5; k++) {
                float[] q = side(start + k * 2, lanes[lane % lanes.length], 1.0);
                coins.add(new double[] {q[0], q[2]});
            }
    }
}
