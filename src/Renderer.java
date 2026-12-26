import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.util.Arrays;

/** Tiny software 3D renderer: perspective, z-buffer, flat lighting, fog. No GPU libraries needed. */
public final class Renderer {
    final int w, h;
    final BufferedImage image;
    private final int[] pix;
    private final float[] depth;
    private final float focal;
    private double cx, cy, cz, sinY, cosY, sinP, cosP;
    private int fog = 0x9fd0ff;
    private float fogStart = 90, fogEnd = 320;

    private static final float NEAR = 0.3f;
    private static final double LX = 0.45, LY = 0.80, LZ = 0.39;

    Renderer(int w, int h) {
        this.w = w;
        this.h = h;
        image = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        pix = ((DataBufferInt) image.getRaster().getDataBuffer()).getData();
        depth = new float[w * h];
        focal = w * 0.62f;
    }

    void camera(double x, double y, double z, double yaw, double pitch) {
        cx = x; cy = y; cz = z;
        sinY = Math.sin(yaw); cosY = Math.cos(yaw);
        sinP = Math.sin(pitch); cosP = Math.cos(pitch);
    }

    void clear(int skyTop, int skyBottom) {
        fog = skyBottom;
        int horizon = (int) Math.max(1, Math.min(h, h / 2.0 - focal * sinP / cosP));
        for (int y = 0; y < h; y++) {
            int c = y < horizon ? mix(skyTop, skyBottom, y / (float) horizon) : skyBottom;
            Arrays.fill(pix, y * w, (y + 1) * w, c);
        }
        Arrays.fill(depth, 0);
    }

    static int mix(int a, int b, float t) {
        t = Math.max(0, Math.min(1, t));
        int r = (int) (((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t);
        int g = (int) (((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t);
        int bl = (int) ((a & 255) * (1 - t) + (b & 255) * t);
        return (r << 16) | (g << 8) | bl;
    }

    void draw(Mesh m) {
        draw(m, 0, 0, 0, 0, 0);
    }

    void draw(Mesh m, double x, double y, double z, double yaw, double roll) {
        draw(m, x, y, z, yaw, roll, 0, 0);
    }

    /** Pitch nose-up about the ground at pivotZ, roll, turn, then move to (x,y,z). */
    void draw(Mesh m, double x, double y, double z, double yaw, double roll, double pitch, double pivotZ) {
        double sw = Math.sin(pitch), cw = Math.cos(pitch);
        double s = Math.sin(yaw), c = Math.cos(yaw), sr = Math.sin(roll), cr = Math.cos(roll);
        double[] wx = new double[3], wy = new double[3], wz = new double[3];
        float[][] cam = new float[3][3];
        for (int t = 0; t < m.count; t++) {
            for (int i = 0; i < 3; i++) {
                int o = t * 9 + i * 3;
                double dzp = m.v[o + 2] - pivotZ;
                double up = m.v[o + 1] * cw + dzp * sw;
                double px = m.v[o] * cr - up * sr;
                double py = m.v[o] * sr + up * cr;
                double pz = pivotZ + dzp * cw - m.v[o + 1] * sw;
                wx[i] = px * c + pz * s + x;
                wy[i] = py + y;
                wz[i] = -px * s + pz * c + z;
                double dx = wx[i] - cx, dy = wy[i] - cy, dz = wz[i] - cz;
                double vx = dx * cosY - dz * sinY;
                double vz = dx * sinY + dz * cosY;
                cam[i][0] = (float) vx;
                cam[i][1] = (float) (dy * cosP - vz * sinP);
                cam[i][2] = (float) (vz * cosP + dy * sinP);
            }
            float zmin = Math.min(cam[0][2], Math.min(cam[1][2], cam[2][2]));
            float zmax = Math.max(cam[0][2], Math.max(cam[1][2], cam[2][2]));
            if (zmax < NEAR || zmin > fogEnd) continue;

            // flat shading; light both sides so winding order does not matter
            double ax = wx[1] - wx[0], ay = wy[1] - wy[0], az = wz[1] - wz[0];
            double bx = wx[2] - wx[0], by = wy[2] - wy[0], bz = wz[2] - wz[0];
            double nx = ay * bz - az * by, ny = az * bx - ax * bz, nz = ax * by - ay * bx;
            double len = Math.sqrt(nx * nx + ny * ny + nz * nz);
            if (len == 0) continue;
            if (nx * (cx - wx[0]) + ny * (cy - wy[0]) + nz * (cz - wz[0]) < 0) len = -len;
            double light = 0.58 + 0.47 * Math.max(0, (nx * LX + ny * LY + nz * LZ) / len);
            int rgb = shade(m.color[t], light);
            float dist = (cam[0][2] + cam[1][2] + cam[2][2]) / 3;
            if (dist > fogStart) rgb = mix(rgb, fog, (dist - fogStart) / (fogEnd - fogStart));
            clipAndFill(cam, rgb);
        }
    }

    private static int shade(int c, double k) {
        int r = Math.min(255, (int) (((c >> 16) & 255) * k));
        int g = Math.min(255, (int) (((c >> 8) & 255) * k));
        int b = Math.min(255, (int) ((c & 255) * k));
        return (r << 16) | (g << 8) | b;
    }

    /** Clip against the near plane, project, and rasterise. */
    private void clipAndFill(float[][] in, int rgb) {
        float[][] out = new float[4][];
        int n = 0;
        for (int i = 0; i < 3; i++) {
            float[] a = in[i], b = in[(i + 1) % 3];
            boolean ain = a[2] >= NEAR, bin = b[2] >= NEAR;
            if (ain) out[n++] = project(a[0], a[1], a[2]);
            if (ain != bin) {
                float t = (NEAR - a[2]) / (b[2] - a[2]);
                out[n++] = project(a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, NEAR);
            }
        }
        for (int i = 1; i + 1 < n; i++) fill(out[0], out[i], out[i + 1], rgb);
    }

    private float[] project(float x, float y, float z) {
        return new float[] {w / 2f + focal * x / z, h / 2f - focal * y / z, 1f / z};
    }

    private void fill(float[] a, float[] b, float[] c, int rgb) {
        float area = (b[0] - a[0]) * (c[1] - a[1]) - (b[1] - a[1]) * (c[0] - a[0]);
        if (Math.abs(area) < 1e-6f) return;
        // depth is linear in screen space: iz = ia + x*dzx + y*dzy
        float dzx = ((b[2] - a[2]) * (c[1] - a[1]) - (c[2] - a[2]) * (b[1] - a[1])) / area;
        float dzy = ((c[2] - a[2]) * (b[0] - a[0]) - (b[2] - a[2]) * (c[0] - a[0])) / area;
        float[] t;
        if (b[1] < a[1]) { t = a; a = b; b = t; }
        if (c[1] < a[1]) { t = a; a = c; c = t; }
        if (c[1] < b[1]) { t = b; b = c; c = t; }
        int y0 = Math.max(0, (int) Math.ceil(a[1] - 0.5f));
        int y1 = Math.min(h - 1, (int) Math.ceil(c[1] - 0.5f) - 1);
        for (int y = y0; y <= y1; y++) {
            float sy = y + 0.5f;
            float xl = a[0] + (c[0] - a[0]) * (sy - a[1]) / (c[1] - a[1]);
            float xs = sy < b[1]
                    ? a[0] + (b[0] - a[0]) * (sy - a[1]) / (b[1] - a[1])
                    : b[0] + (c[0] - b[0]) * (sy - b[1]) / (c[1] - b[1]);
            float lo = Math.min(xl, xs), hi = Math.max(xl, xs);
            int x0 = Math.max(0, (int) Math.ceil(lo - 0.5f));
            int x1 = Math.min(w - 1, (int) Math.ceil(hi - 0.5f) - 1);
            float iz = a[2] + dzx * (x0 + 0.5f - a[0]) + dzy * (sy - a[1]);
            for (int x = x0, i = y * w + x0; x <= x1; x++, i++, iz += dzx) {
                if (iz > depth[i]) {
                    depth[i] = iz;
                    pix[i] = rgb;
                }
            }
        }
    }
}
