import java.util.*;

/** The garage: 32 cars and 18 motorcycles, all original designs built from code. */
public final class Vehicle {
    enum Style { HATCH, SEDAN, COUPE, MUSCLE, PICKUP, VAN, BUGGY, SUPER, FORMULA,
                 SCOOTER, DIRT, CRUISER, SPORT }

    final String name;
    final Style style;
    final int paint, price;
    final double top, accel, grip;   // m/s, m/s^2, turn strength
    final boolean bike;
    private Mesh mesh;

    private Vehicle(int index, String name, Style style, int paint) {
        this.name = name;
        this.style = style;
        this.paint = paint;
        this.bike = style.ordinal() >= Style.SCOOTER.ordinal();
        // Listed cheapest first, so each one is a bit quicker than the one before.
        double tier = index / 49.0;
        double[] f = switch (style) {       // top speed, acceleration, grip
            case VAN, PICKUP -> new double[] {0.93, 0.92, 0.92};
            case MUSCLE -> new double[] {1.04, 1.08, 0.90};
            case BUGGY, DIRT -> new double[] {0.95, 1.05, 1.10};
            case SUPER -> new double[] {1.07, 1.03, 1.00};
            case FORMULA -> new double[] {1.09, 1.08, 1.12};
            case SCOOTER -> new double[] {0.88, 1.05, 1.15};
            case CRUISER -> new double[] {0.98, 0.98, 1.00};
            case SPORT -> new double[] {1.05, 1.15, 1.05};
            default -> new double[] {1.00, 1.00, 1.00};
        };
        top = 36 + 34 * tier;            // every pricier vehicle is faster than the last
        accel = (13 + 13 * tier) * f[1];
        grip = (1.75 + 0.55 * tier) * f[2];
        price = index == 0 ? 0 : (int) (Math.round((60 + 38 * index + 1.6 * index * index) / 10.0) * 10);
    }

    static final List<Vehicle> ALL = build();

    private static List<Vehicle> build() {
        String[] rows = {
            "Pebble:HATCH", "Zip 50:SCOOTER", "Biscuit:HATCH", "Mudlark:DIRT", "Courier:VAN",
            "Parcel:SEDAN", "Gnat:SCOOTER", "Hopper:BUGGY", "Ranchhand:PICKUP", "Magpie:HATCH",
            "Ferret:DIRT", "Regent:SEDAN", "Low Tide:CRUISER", "Kestrel:COUPE", "Bulldog:PICKUP",
            "Dune Flea:BUGGY", "Loafer:VAN", "Vesper:SCOOTER", "Comet:HATCH", "Brawler:MUSCLE",
            "Rook:CRUISER", "Sable:SEDAN", "Goat:DIRT", "Lynx:COUPE", "Ironside:MUSCLE",
            "Needle:SPORT", "Sandstorm:BUGGY", "Ambassador:SEDAN", "Highway King:CRUISER", "Falcon:COUPE",
            "Hammerhead:MUSCLE", "Wasp:SPORT", "Yak:PICKUP", "Mirage:SUPER", "Thunderbox:VAN",
            "Cobalt:COUPE", "Hornet:SPORT", "Night Owl:CRUISER", "Warlord:MUSCLE", "Scythe:SUPER",
            "Katana:SPORT", "Phantom:SUPER", "Arrow F3:FORMULA", "Banshee:SPORT", "Tempest:SUPER",
            "Arrow F2:FORMULA", "Meteor:SPORT", "Sovereign:SUPER", "Arrow F1:FORMULA", "Singularity:SUPER"
        };
        int[] paints = {0xe63946, 0x1d8cf8, 0xffb703, 0x2a9d4b, 0xf1f1f1, 0x8338ec, 0xff6b1a,
                        0x14b8a6, 0xff4d8d, 0x2b2d42, 0x9bdb2b, 0x7a1f2b};
        List<Vehicle> list = new ArrayList<>();
        for (int i = 0; i < rows.length; i++) {
            String[] r = rows[i].split(":");
            list.add(new Vehicle(i, r[0], Style.valueOf(r[1]), paints[(i * 5) % paints.length]));
        }
        return Collections.unmodifiableList(list);
    }

    Mesh mesh() {
        if (mesh == null) mesh = bike ? bikeMesh() : carMesh();
        return mesh;
    }

    /** A copy of the model in another colour, so rivals are easy to tell apart. */
    Mesh repainted(int colour) {
        Mesh from = mesh(), to = new Mesh();
        to.v = from.v;
        to.count = from.count;
        to.color = from.color.clone();
        for (int i = 0; i < to.count; i++)
            if (to.color[i] == paint) to.color[i] = colour;
        return to;
    }

    private static final int GLASS = 0x26374d, TYRE = 0x181818, HUB = 0xc9ced6,
                             DARK = 0x33363d, LAMP = 0xfff3b0, TAIL = 0xd00000;

    private Mesh carMesh() {
        Mesh m = new Mesh();
        double w = 1.9, len = 4.0, deck = 0.65, wheelR = 0.42;
        switch (style) {
            case HATCH -> { len = 3.4; body(m, w, len, deck); cabin(m, w, deck, -0.45, 2.1, 1.3, 0.75, -0.1); }
            case SEDAN -> { len = 4.3; body(m, w, len, deck); cabin(m, w, deck, -0.2, 2.3, 1.3, 0.65, 0); }
            case COUPE -> { body(m, w, len, 0.55); cabin(m, w, 0.55 - 0.02, -0.4, 2.2, 0.9, 0.55, -0.1); }
            case MUSCLE -> {
                w = 2.1; len = 4.4; body(m, w, len, deck); cabin(m, w, deck, -0.75, 1.9, 1.1, 0.55, -0.1);
                m.box(0, 1.08, 1.1, 0.6, 0.22, 0.9, DARK);
                m.box(-0.35, deck + 0.36, 0.2, 0.18, 0.02, 3.6, 0xf5f5f5);
            }
            case PICKUP -> {
                w = 2.1; len = 4.5; wheelR = 0.52; body(m, w, len, deck);
                cabin(m, w, deck, 0.35, 1.6, 1.2, 0.8, -0.1);
                for (int s = -1; s <= 1; s += 2) m.box(s * 0.95, 1.2, -1.35, 0.14, 0.45, 1.7, paint);
                m.box(0, 1.2, -2.18, 2.0, 0.45, 0.14, paint);
            }
            case VAN -> {
                w = 2.0; len = 4.2; body(m, w, len, deck);
                m.wedge(0, 1.0, -0.3, w - 0.05, w - 0.2, 1.15, 3.5, 3.0, -0.15, paint);
                m.box(0, 1.65, -0.1, w - 0.04, 0.45, 2.4, GLASS);
                m.wedge(0, 1.35, 1.34, 1.6, 1.5, 0.6, 0.12, 0.12, -0.16, GLASS);
            }
            case BUGGY -> {
                len = 3.2; wheelR = 0.56; body(m, 1.4, len, 0.5);
                for (int s = -1; s <= 1; s += 2) {
                    m.box(s * 0.65, 1.45, 0.25, 0.1, 1.0, 0.1, DARK);
                    m.box(s * 0.65, 1.45, -1.0, 0.1, 1.0, 0.1, DARK);
                    m.box(s * 0.65, 1.95, -0.37, 0.1, 0.1, 1.35, DARK);
                }
                m.box(0, 1.95, 0.25, 1.4, 0.1, 0.1, LAMP);
                m.box(0, 1.15, -0.45, 0.6, 0.6, 0.4, 0x222222);
                m.box(0, 1.6, -0.4, 0.42, 0.4, 0.42, 0xf5f5f5);
            }
            case SUPER -> {
                w = 2.15; len = 4.3; body(m, w, len, 0.45);
                cabin(m, w - 0.2, 0.45 - 0.02, -0.1, 2.2, 0.7, 0.48, -0.15);
                wing(m, w, -2.0, 1.25);
            }
            case FORMULA -> {
                w = 1.0; len = 4.4; wheelR = 0.46;
                m.wedge(0, 0.3, 0, w, w * 0.8, 0.45, 2.6, 2.2, 0, paint);
                m.wedge(0, 0.32, 1.95, 0.8, 0.3, 0.3, 1.4, 1.2, -0.1, paint);
                m.box(0, 0.35, 2.6, 2.1, 0.08, 0.5, DARK);
                m.wedge(0, 0.75, -0.85, 0.7, 0.3, 0.6, 1.3, 0.5, 0.3, paint);
                m.box(0, 1.0, -0.05, 0.4, 0.4, 0.4, 0xf5f5f5);
                wing(m, 1.7, -1.9, 1.35);
            }
            default -> throw new IllegalStateException(style.name());
        }
        double tx = style == Style.FORMULA ? 0.95 : style == Style.BUGGY ? 0.95 : w / 2 - 0.05;
        double tz = style == Style.FORMULA ? 1.55 : len / 2 - 0.75;
        for (int sx = -1; sx <= 1; sx += 2)
            for (int sz = -1; sz <= 1; sz += 2)
                m.wheel(sx * tx, wheelR, sz * tz, wheelR, style == Style.FORMULA ? 0.5 : 0.36, TYRE, HUB);
        return m;
    }

    private void body(Mesh m, double w, double len, double deck) {
        m.wedge(0, 0.35, 0, w - 0.1, w, 0.25, len - 0.3, len, 0, DARK);
        m.wedge(0, 0.6, 0, w, w - 0.15, deck - 0.2, len, len - 0.35, -0.05, paint);
        double front = len / 2 - 0.12, y = 0.6 + (deck - 0.2) / 2;
        for (int s = -1; s <= 1; s += 2) {
            m.box(s * (w / 2 - 0.45), y, front, 0.38, 0.16, 0.12, LAMP);
            m.box(s * (w / 2 - 0.45), y, -front, 0.45, 0.14, 0.12, TAIL);
        }
    }

    private void cabin(Mesh m, double w, double deck, double z, double dBot, double dTop, double h, double slide) {
        double y = deck + 0.38;
        m.wedge(0, y, z, w - 0.2, w - 0.5, h, dBot, dTop, slide, GLASS);
        m.wedge(0, y + h, z + slide, w - 0.5, w - 0.6, 0.1, dTop, dTop - 0.15, 0, paint);
    }

    private void wing(Mesh m, double w, double z, double y) {
        for (int s = -1; s <= 1; s += 2) m.box(s * w * 0.3, y - 0.2, z, 0.1, 0.45, 0.2, DARK);
        m.box(0, y, z, w, 0.09, 0.55, paint);
    }

    private Mesh bikeMesh() {
        Mesh m = new Mesh();
        double r = style == Style.SCOOTER ? 0.34 : style == Style.DIRT ? 0.5 : 0.46;
        double zf = style == Style.CRUISER ? 1.25 : 0.95, zb = -0.9;
        m.wheel(0, r, zf, r, 0.24, TYRE, HUB);
        m.wheel(0, r, zb, r, style == Style.CRUISER ? 0.42 : 0.28, TYRE, HUB);
        m.wedge(0, r - 0.05, 0, 0.3, 0.42, 0.42, 1.0, 1.25, 0, DARK);
        m.wedge(0, r + 0.37, -0.45, 0.36, 0.26, 0.18, 1.0, 0.9, -0.05, TYRE);        // seat
        switch (style) {
            case SPORT -> {
                m.wedge(0, r, 0.6, 0.55, 0.36, 0.8, 0.8, 0.4, 0.1, paint);
                m.wedge(0, r + 0.8, 0.72, 0.36, 0.2, 0.25, 0.25, 0.08, -0.15, GLASS);
                m.wedge(0, r + 0.4, -1.0, 0.32, 0.2, 0.28, 0.7, 0.4, -0.2, paint);
            }
            case SCOOTER -> {
                m.wedge(0, r, -0.65, 0.55, 0.45, 0.55, 0.9, 0.8, 0, paint);
                m.wedge(0, r - 0.1, 0.75, 0.55, 0.4, 1.0, 0.18, 0.18, -0.1, paint);
                m.box(0, r - 0.05, 0.3, 0.45, 0.1, 0.9, DARK);
            }
            case DIRT -> {
                m.wedge(0, r + 0.4, 0.25, 0.4, 0.3, 0.3, 0.8, 0.6, -0.1, paint);
                m.box(0, 2 * r + 0.14, zf, 0.3, 0.07, 0.7, paint);
                m.box(0, 2 * r + 0.1, zb - 0.15, 0.28, 0.07, 0.65, paint);
            }
            default -> {   // CRUISER
                m.wedge(0, r + 0.35, 0.25, 0.55, 0.38, 0.38, 0.95, 0.7, -0.1, paint);
                for (int s = -1; s <= 1; s += 2) m.box(s * 0.3, r, -0.6, 0.12, 0.12, 1.5, HUB);
            }
        }
        for (int s = -1; s <= 1; s += 2) m.box(s * 0.16, r + 0.45, zf - 0.12, 0.08, 0.95, 0.12, HUB);
        m.box(0, r + 0.95, zf - 0.25, 0.9, 0.08, 0.08, DARK);
        m.box(0, r + 0.75, zf - 0.05, 0.24, 0.2, 0.14, LAMP);
        m.box(0, r + 0.45, zb - 0.45, 0.2, 0.14, 0.1, TAIL);
        // rider
        int suit = 0x2f3b59;
        m.wedge(0, r + 0.55, -0.35, 0.46, 0.55, 0.75, 0.34, 0.34, 0.3, suit);
        m.box(0, r + 1.52, 0.02, 0.4, 0.4, 0.42, paint);
        m.box(0, r + 1.52, 0.24, 0.34, 0.14, 0.04, GLASS);
        for (int s = -1; s <= 1; s += 2) {
            m.wedge(s * 0.3, r + 1.0, 0.0, 0.13, 0.13, 0.22, 0.2, 0.2, -0.0, suit);
            m.box(s * 0.33, r + 1.02, 0.35, 0.12, 0.12, 0.7, suit);
            m.box(s * 0.25, r + 0.52, -0.15, 0.18, 0.18, 0.65, suit);
            m.box(s * 0.28, r + 0.2, 0.2, 0.15, 0.6, 0.18, suit);
        }
        return m;
    }
}
