/** The ladder. Good finishes earn points; higher ranks face sharper rivals. */
public enum Rank {
    COPPER(0, 0xc87f4a), SILVER(60, 0xcfd6df), GOLD(150, 0xffd21f),
    PLATINUM(270, 0x8ef0e0), DIAMOND(420, 0x6fc3ff), CHAMPION(600, 0xff4dd2);

    final int points, colour;

    Rank(int points, int colour) {
        this.points = points;
        this.colour = colour;
    }

    static Rank of(int points) {
        Rank best = COPPER;
        for (Rank r : values())
            if (points >= r.points) best = r;
        return best;
    }

    /** Points won (or lost) for finishing in this place. */
    static int pointsFor(int place) {
        if (place <= 3) return new int[] {30, 22, 16}[place - 1];
        if (place <= 6) return 10;
        if (place <= 10) return 5;
        return place <= 14 ? 0 : -5;
    }

    String title() {
        return name().charAt(0) + name().substring(1).toLowerCase(java.util.Locale.ROOT);
    }
}
