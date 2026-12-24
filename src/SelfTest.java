import java.io.File;
import java.io.IOException;
import java.nio.file.*;
import javax.imageio.ImageIO;

/** Runs without a window: an autopilot finishes a race on every track, then the shop is checked. */
final class SelfTest {
    static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError("FAILED: " + what);
        System.out.println("ok  " + what);
    }

    static void run(File shots) throws IOException {
        Path tmp = Files.createTempFile("turbopoly", ".properties");
        Files.delete(tmp);
        Save save = new Save(tmp);
        Main game = new Main(save, null);
        check(Vehicle.ALL.size() == 50, "50 vehicles");
        check(Vehicle.ALL.stream().filter(v -> v.bike).count() > 10, "has motorcycles");
        for (Vehicle v : Vehicle.ALL) check(v.mesh().count > 40, "model builds: " + v.name);
        check(Track.NAMES.length == 13, "13 tracks");
        for (int i = 1; i < 50; i++) {
            Vehicle a = Vehicle.ALL.get(i - 1), b = Vehicle.ALL.get(i);
            check(b.price > a.price && b.top > a.top, "pricier is faster: " + b.name);
        }
        check(Race.reward(1, 0) == 400 && Race.reward(2, 0) == 250 && Race.reward(3, 0) == 165
                && Race.reward(19, 0) == 50, "place prize plus bonus");
        check(Rank.of(0) == Rank.COPPER && Rank.of(150) == Rank.GOLD && Rank.of(9999) == Rank.CHAMPION, "rank ladder");
        if (shots != null) {
            shots.mkdirs();
            for (int i : new int[] {0, 1, 8, 19, 36, 48}) {
                game.browse = i;
                shot(game, shots, "garage" + i);
            }
            game.browse = 0;
        }
        for (int t = 0; t < Track.NAMES.length; t++) {
            game.track = new Track(t);
            game.startRace();
            check(game.race.cars.size() == 19, "19 racers");
            int frames = 0, renderFrames = 0;
            long nanos = 0;
            while (game.screen == Main.Screen.RACE && frames < 60 * 400) {
                Race race = game.race;
                Race.Car p = race.player;
                float[] aim = race.track.side(p.sample + 8, 0, 0);
                double want = Math.atan2(aim[0] - p.x, aim[2] - p.z);
                double diff = Math.atan2(Math.sin(want - p.yaw), Math.cos(want - p.yaw));
                game.step(1 / 60.0, Math.max(-1, Math.min(1, diff * 3)), true, false, false);
                if (frames % 60 == 0) {
                    long a = System.nanoTime();
                    game.render();
                    nanos += System.nanoTime() - a;
                    renderFrames++;
                }
                if (shots != null && frames == 60 * 9) shot(game, shots, "race" + t);
                frames++;
            }
            check(game.race.finished, Track.NAMES[t] + " finished in " + (int) game.race.time + "s, place "
                    + game.race.player.place + ", coins " + game.race.coins
                    + ", avg frame " + nanos / renderFrames / 1_000_000 + "ms");
            if (shots != null) shot(game, shots, "result" + t);
        }
        check(save.coins > Vehicle.ALL.get(1).price, "earned enough to buy: " + save.coins);
        int before = save.coins;
        check(save.buy(1) && save.coins == before - Vehicle.ALL.get(1).price, "purchase takes coins");
        save.coins = 0;
        check(!save.buy(49), "cannot buy what you can't afford");
        save.write();
        check(new Save(tmp).owned.contains(1), "purchase survives restart");
        Files.deleteIfExists(tmp);
        System.out.println("ALL TESTS PASSED");
    }

    private static void shot(Main game, File dir, String name) throws IOException {
        game.render();
        ImageIO.write(game.r.image, "png", new File(dir, name + ".png"));
    }
}
