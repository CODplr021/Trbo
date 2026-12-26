import java.util.*;

/** A bag of flat-coloured triangles plus helpers to build low-poly shapes. */
public final class Mesh {
    /** 9 floats per triangle: x,y,z three times. */
    float[] v = new float[9 * 64];
    int[] color = new int[64];
    int count;

    void tri(float[] a, float[] b, float[] c, int rgb) {
        if (count == color.length) {
            color = Arrays.copyOf(color, count * 2);
            v = Arrays.copyOf(v, count * 18);
        }
        int o = count * 9;
        System.arraycopy(a, 0, v, o, 3);
        System.arraycopy(b, 0, v, o + 3, 3);
        System.arraycopy(c, 0, v, o + 6, 3);
        color[count++] = rgb;
    }

    void quad(float[] a, float[] b, float[] c, float[] d, int rgb) {
        tri(a, b, c, rgb);
        tri(a, c, d, rgb);
    }

    /** A crumpled copy. Corners that touch move together, so no gaps open up. Wheels are left alone. */
    Mesh dented(int level) {
        Mesh m = new Mesh();
        m.v = Arrays.copyOf(v, count * 9);
        m.color = Arrays.copyOf(color, count);
        m.count = count;
        for (int t = 0; t < count; t++) {
            if (color[t] == 0x181818 || color[t] == 0xc9ced6) continue;
            for (int i = t * 9; i < t * 9 + 9; i += 3) {
                int seed = Objects.hash(Math.round(v[i] * 100), Math.round(v[i + 1] * 100), Math.round(v[i + 2] * 100));
                Random rnd = new Random(seed * 2654435761L);
                for (int k = 0; k < 3; k++) m.v[i + k] += (rnd.nextFloat() - 0.5f) * 0.07f * level;
            }
            if (Math.floorMod(t * 31, 12) < level) m.color[t] = Renderer.mix(color[t], 0x303030, 0.55f);
        }
        return m;
    }

    static float[] p(double x, double y, double z) {
        return new float[] {(float) x, (float) y, (float) z};
    }

    void box(double cx, double cy, double cz, double w, double h, double d, int rgb) {
        wedge(cx, cy - h / 2, cz, w, w, h, d, d, 0, rgb);
    }

    /**
     * A tapered box. y0 is the bottom; top width/depth may differ from the bottom,
     * and the top can be slid along z. Most car parts are one of these.
     */
    void wedge(double cx, double y0, double cz, double wBot, double wTop, double h,
               double dBot, double dTop, double slide, int rgb) {
        double y1 = y0 + h;
        float[] a = p(cx - wBot / 2, y0, cz - dBot / 2), b = p(cx + wBot / 2, y0, cz - dBot / 2);
        float[] c = p(cx + wBot / 2, y0, cz + dBot / 2), d = p(cx - wBot / 2, y0, cz + dBot / 2);
        float[] e = p(cx - wTop / 2, y1, cz + slide - dTop / 2), f = p(cx + wTop / 2, y1, cz + slide - dTop / 2);
        float[] g = p(cx + wTop / 2, y1, cz + slide + dTop / 2), k = p(cx - wTop / 2, y1, cz + slide + dTop / 2);
        quad(e, f, g, k, rgb);
        quad(a, b, c, d, rgb);
        quad(a, b, f, e, rgb);
        quad(d, c, g, k, rgb);
        quad(a, d, k, e, rgb);
        quad(b, c, g, f, rgb);
    }

    /** A wheel: an n-sided drum whose axle runs along x. */
    void wheel(double x, double y, double z, double r, double width, int tyre, int hub) {
        int n = 10;
        for (int i = 0; i < n; i++) {
            double a0 = 2 * Math.PI * i / n, a1 = 2 * Math.PI * (i + 1) / n;
            float[] l0 = p(x - width / 2, y + r * Math.sin(a0), z + r * Math.cos(a0));
            float[] l1 = p(x - width / 2, y + r * Math.sin(a1), z + r * Math.cos(a1));
            float[] r0 = p(x + width / 2, l0[1], l0[2]);
            float[] r1 = p(x + width / 2, l1[1], l1[2]);
            quad(l0, l1, r1, r0, tyre);
            tri(p(x - width / 2, y, z), l0, l1, i % 5 == 0 ? tyre : hub);
            tri(p(x + width / 2, y, z), r0, r1, i % 5 == 0 ? tyre : hub);
        }
    }

    void cone(double x, double y0, double z, double r, double h, int sides, int rgb) {
        float[] tip = p(x, y0 + h, z);
        for (int i = 0; i < sides; i++) {
            double a0 = 2 * Math.PI * i / sides, a1 = 2 * Math.PI * (i + 1) / sides;
            tri(p(x + r * Math.cos(a0), y0, z + r * Math.sin(a0)),
                p(x + r * Math.cos(a1), y0, z + r * Math.sin(a1)), tip, rgb);
        }
    }
}
