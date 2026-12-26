import java.io.*;
import java.nio.file.*;
import java.util.*;

/** Coins, owned vehicles and best times, kept in a small file in the user's home folder. */
public final class Save {
    private final Path file;
    int coins, selected, track, points, laps = 3;
    final Set<Integer> owned = new TreeSet<>(List.of(0));
    /** Best time per track and per lap choice. */
    final double[][] best = new double[Track.NAMES.length][Race.LAP_CHOICES.length];

    Save(Path file) {
        this.file = file;
        Properties p = new Properties();
        try (InputStream in = Files.newInputStream(file)) {
            p.load(in);
            coins = Math.max(0, Integer.parseInt(p.getProperty("coins", "0")));
            points = Math.max(0, Integer.parseInt(p.getProperty("points", "0")));
            for (String s : p.getProperty("owned", "0").split(",")) {
                int i = Integer.parseInt(s.trim());
                if (i >= 0 && i < Vehicle.ALL.size()) owned.add(i);
            }
            int sel = Integer.parseInt(p.getProperty("selected", "0"));
            selected = owned.contains(sel) ? sel : 0;
            track = Math.floorMod(Integer.parseInt(p.getProperty("track", "0")), Track.NAMES.length);
            int want = Integer.parseInt(p.getProperty("laps", "3"));
            for (int n : Race.LAP_CHOICES)
                if (n == want) laps = n;
            for (int i = 0; i < best.length; i++)
                for (int l = 0; l < best[i].length; l++) {
                    // older saves only had 3-lap times, stored as "best0", "best1"...
                    String old = l == 1 ? p.getProperty("best" + i, "0") : "0";
                    best[i][l] = Double.parseDouble(p.getProperty("best" + i + "_" + l, old));
                }
        } catch (NoSuchFileException first) {
            // first run
        } catch (IOException | IllegalArgumentException e) {
            System.err.println("Could not read save file: " + e);
        }
    }

    boolean buy(int i) {
        if (owned.contains(i)) return true;
        int price = Vehicle.ALL.get(i).price;
        if (coins < price) return false;
        coins -= price;
        owned.add(i);
        return true;
    }

    int lapIndex() {
        for (int i = 0; i < Race.LAP_CHOICES.length; i++)
            if (Race.LAP_CHOICES[i] == laps) return i;
        return 1;
    }

    void write() {
        Properties p = new Properties();
        p.setProperty("coins", "" + coins);
        p.setProperty("points", "" + points);
        p.setProperty("selected", "" + selected);
        p.setProperty("track", "" + track);
        StringJoiner j = new StringJoiner(",");
        owned.forEach(i -> j.add("" + i));
        p.setProperty("owned", j.toString());
        p.setProperty("laps", "" + laps);
        for (int i = 0; i < best.length; i++)
            for (int l = 0; l < best[i].length; l++) p.setProperty("best" + i + "_" + l, "" + best[i][l]);
        try (OutputStream out = Files.newOutputStream(file)) {
            p.store(out, "Turbo Poly save");
        } catch (IOException e) {
            System.err.println("Could not save: " + e);
        }
    }
}
