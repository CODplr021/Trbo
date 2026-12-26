import java.util.*;

/** A closed-loop circuit: centre line, road mesh, scenery and coin positions. */
public final class Track {
    static final String[] NAMES = {"Green Valley", "Dust Canyon", "Frost Peak", "Neon Night",
        "Sunset Coast", "Lava Ridge", "Cherry Lane", "Autumn Woods", "Moon Base",
        "Candy Loop", "Swamp Run", "Midnight City", "Gold Rush"};
    private static final int[][] THEME = { // sky top, horizon, ground, road, kerb, scenery
        {0x3f86e0, 0xbfe3ff, 0x58a447, 0x4a4d55, 0xe63946, 0x1f7a3d},
        {0xe2783c, 0xffd8a0, 0xd9a45b, 0x5a4f4a, 0xffffff, 0xa8522f},
        {0x5b7fb0, 0xdbe9f7, 0xeef4fa, 0x596273, 0x1d6fd1, 0x2f5d62},
        {0x05061a, 0x3a1c5e, 0x14142b, 0x24243a, 0x00f5d4, 0xff2fa0},
        {0x5a3fa0, 0xff9e7a, 0xf0d28c, 0x55505a, 0x00a6a6, 0x2f9e44},
        {0x1a0505, 0x8a2a12, 0x2b1d1b, 0x3d3a3a, 0xff7b00, 0x4a3330},
        {0x7fb4ee, 0xffe3ef, 0x7cbf5a, 0x57525c, 0xff6fa5, 0xff9ec4},
        {0x8a9bb8, 0xf3d9b0, 0x9c7a3c, 0x4d4845, 0x8c2f1b, 0xd9601a},
        {0x000005, 0x14182e, 0x8d9099, 0x55585f, 0xffd21f, 0x6b6e77},
        {0x8fd8ff, 0xffd6f5, 0xb8f2c2, 0x8a6fb0, 0xff4d8d, 0xff4d8d},
        {0x33463a, 0x93a88a, 0x3f5232, 0x45433d, 0xc9b458, 0x2c4a2a},
        {0x02030c, 0x1b2a55, 0x1a1c24, 0x2c2e36, 0xffd21f, 0xffd21f},
        {0x4f9be8, 0xffefc2, 0xc9a13b, 0x5b5046, 0x6b3f1d, 0x8a5a2b},
    };
    // what grows beside the road: 0 pines, 1 mesas, 2 snowy pines, 3 towers, 4 palms, 5 rocks, 6 round trees
    private static final int[] SCENERY = {0, 1, 2, 3, 4, 5, 6, 6, 5, 6, 0, 3, 1};
    private static final double[][] SHAPE = { // radius, lobes, depth, ripples, depth
        {200, 2, .18, 3, .10}, {225, 3, .22, 5, .06}, {250, 2, .25, 5, .09}, {275, 4, .14, 3, .16},
        {240, 3, .16, 2, .14}, {220, 5, .12, 2, .18}, {190, 2, .12, 4, .10}, {260, 3, .24, 4, .07},
        {300, 2, .20, 7, .04}, {210, 6, .10, 3, .12}, {230, 4, .20, 7, .04}, {280, 4, .12, 6, .07},
        {310, 3, .20, 5, .08},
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
    /** Things you can crash into: {x, z, radius}. */
    final List<double[]> solids = new ArrayList<>();

    Track(int id) {
        this.id = id;
        int[] t = THEME[id];
        skyTop = t[0];
        skyBottom = t[1];
        double[] k = SHAPE[id];
        double total = 0;
        for (int i = 0; i < SAMPLES; i++) {
            double a = 2 * Math.PI * i / SAMPLES;
            double rad = k[0] * (1 + k[2] * Math.sin(k[1] * a) + k[4] * Math.cos(k[3] * a + id));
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
                        float[] q = side(i, s * (w + 4 + rnd.nextDouble() * 14), 0);
                        if (clearOfRoad(q[0], q[2])) scenery(m, q[0], q[2], rnd, t[5]);
                    }
                }
            }
            if (start == 0) {   // start/finish gantry
                for (int s = -1; s <= 1; s += 2) {
                    float[] q = side(0, s * (HALF_WIDTH + 1.8), 0);
                    m.box(q[0], 3.5, q[2], 0.8, 7, 0.8, 0x333333);
                    solids.add(new double[] {q[0], q[2], 0.5});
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
        double solid = switch (SCENERY[id]) {
            case 1 -> 2.4 * s;          // mesa
            case 3 -> 1.9;              // tower
            case 5 -> 2.0 * s;          // rock
            case 4 -> 0.4 * s;          // palm trunk
            default -> 0.7 * s;         // tree
        };
        solids.add(new double[] {px, pz, solid});
        switch (SCENERY[id]) {
            case 1 -> {   // mesas
                m.wedge(px, 0, pz, 5 * s, 3.5 * s, 6 * s, 5 * s, 3.5 * s, 0, colour);
                m.wedge(px, 6 * s, pz, 3 * s, 2.5 * s, 1.5 * s, 3 * s, 2.5 * s, 0, Renderer.mix(colour, 0xffffff, 0.2f));
            }
            case 3 -> {   // towers
                double hgt = 6 + rnd.nextDouble() * 20;
                m.box(px, hgt / 2, pz, 3.5, hgt, 3.5, 0x1b1b3a);
                for (double y = 2; y < hgt; y += 3.5) m.box(px, y, pz, 3.6, 0.4, 3.6, rnd.nextBoolean() ? colour : 0x00d9ff);
            }
            case 4 -> {   // palms
                m.wedge(px, 0, pz, 0.7 * s, 0.4 * s, 5 * s, 0.7 * s, 0.4 * s, 0.6 * s, 0x8a6236);
                for (int i = 0; i < 6; i++) {
                    double a = i * Math.PI / 3, c = Math.cos(a), n = Math.sin(a), tz = pz + 0.6 * s;
                    m.tri(Mesh.p(px, 5 * s, tz), Mesh.p(px + 3 * s * c - 0.8 * s * n, 4.2 * s, tz + 3 * s * n + 0.8 * s * c),
                          Mesh.p(px + 3 * s * c + 0.8 * s * n, 4.2 * s, tz + 3 * s * n - 0.8 * s * c), colour);
                }
            }
            case 5 -> {   // rocks
                m.cone(px, 0, pz, 2.6 * s, 3 * s, 5, colour);
                m.cone(px + 2 * s, 0, pz + s, 1.5 * s, 1.8 * s, 4, Renderer.mix(colour, 0xffffff, 0.15f));
            }
            case 6 -> {   // round trees
                m.box(px, 1.2 * s, pz, 0.6 * s, 2.4 * s, 0.6 * s, 0x6b4226);
                m.wedge(px, 2 * s, pz, 1.8 * s, 3.6 * s, 1.4 * s, 1.8 * s, 3.6 * s, 0, colour);
                m.wedge(px, 3.4 * s, pz, 3.6 * s, 1.4 * s, 1.6 * s, 3.6 * s, 1.4 * s, 0, colour);
            }
            default -> {  // pines
                m.box(px, s, pz, 0.6 * s, 2 * s, 0.6 * s, 0x6b4226);
                m.cone(px, 1.5 * s, pz, 2.4 * s, 3.5 * s, 6, colour);
                m.cone(px, 3.4 * s, pz, 1.7 * s, 3.0 * s, 6, SCENERY[id] == 2 ? 0xffffff : colour);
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
