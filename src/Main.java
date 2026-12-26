import java.awt.*;
import java.awt.event.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.*;
import java.util.*;
import javax.imageio.ImageIO;
import javax.swing.*;

/** Window, input, menus and drawing. */
public final class Main extends JPanel {
    enum Screen { GARAGE, RACE, PAUSE, RESULT }
    static final int W = 960, H = 540;

    final Renderer r = new Renderer(W, H);
    final Save save;
    final Sound sound;
    Screen screen = Screen.GARAGE;
    Track track;
    Race race;
    int browse;
    double clock, camYaw, messageTime;
    String message = "", rankNews = "";
    private final Set<Integer> keys = new HashSet<>();
    private final Mesh coinMesh = coinMesh(), stage = stageMesh(), smokeMesh = smokeMesh();
    private final Track[] cache = new Track[Track.NAMES.length];

    Main(Save save, Sound sound) {
        this.save = save;
        this.sound = sound;
        browse = save.selected;
        track = track(save.track);
        setPreferredSize(new Dimension(1280, 720));
        setBackground(Color.BLACK);
        setFocusable(true);
        addKeyListener(new KeyAdapter() {
            @Override public void keyPressed(KeyEvent e) {
                if (keys.add(e.getKeyCode())) press(e.getKeyCode());
            }
            @Override public void keyReleased(KeyEvent e) {
                keys.remove(e.getKeyCode());
            }
        });
        addFocusListener(new FocusAdapter() {
            @Override public void focusLost(FocusEvent e) {
                keys.clear();
                if (screen == Screen.RACE) screen = Screen.PAUSE;
            }
        });
    }

    private Track track(int i) {
        if (cache[i] == null) cache[i] = new Track(i);
        return cache[i];
    }

    void startRace() {
        race = new Race(track, Vehicle.ALL.get(save.selected), System.nanoTime(), Rank.of(save.points), save.laps);
        camYaw = race.player.yaw;
        screen = Screen.RACE;
    }

    void press(int k) {
        if (k == KeyEvent.VK_M && sound != null) sound.muted = !sound.muted;
        switch (screen) {
            case GARAGE -> {
                int n = Vehicle.ALL.size();
                if (k == KeyEvent.VK_LEFT || k == KeyEvent.VK_A) browse = (browse + n - 1) % n;
                if (k == KeyEvent.VK_RIGHT || k == KeyEvent.VK_D) browse = (browse + 1) % n;
                if (k == KeyEvent.VK_UP || k == KeyEvent.VK_W || k == KeyEvent.VK_DOWN || k == KeyEvent.VK_S) {
                    int step = k == KeyEvent.VK_UP || k == KeyEvent.VK_W ? 1 : Track.NAMES.length - 1;
                    save.track = (save.track + step) % Track.NAMES.length;
                    track = track(save.track);
                    save.write();
                }
                if (k == KeyEvent.VK_L) {
                    save.laps = Race.LAP_CHOICES[(save.lapIndex() + 1) % Race.LAP_CHOICES.length];
                    save.write();
                }
                if (k == KeyEvent.VK_ENTER) {
                    if (save.owned.contains(browse)) {
                        save.selected = browse;
                        save.write();
                        startRace();
                    } else if (save.buy(browse)) {
                        save.selected = browse;
                        save.write();
                        say("Unlocked " + Vehicle.ALL.get(browse).name + "! Press ENTER to race");
                    } else {
                        say("You need " + (Vehicle.ALL.get(browse).price - save.coins) + " more coins");
                    }
                }
            }
            case RACE -> {
                if (k == KeyEvent.VK_ESCAPE || k == KeyEvent.VK_P) screen = Screen.PAUSE;
            }
            case PAUSE -> {
                if (k == KeyEvent.VK_ESCAPE || k == KeyEvent.VK_P) screen = Screen.RACE;
                if (k == KeyEvent.VK_Q) screen = Screen.GARAGE;     // quitting forfeits the coins
                if (k == KeyEvent.VK_R) startRace();
            }
            case RESULT -> {
                if (k == KeyEvent.VK_ENTER) screen = Screen.GARAGE;
                if (k == KeyEvent.VK_R) startRace();
            }
        }
    }

    private void say(String s) {
        message = s;
        messageTime = 2.5;
    }

    private boolean down(int a, int b) {
        return keys.contains(a) || keys.contains(b);
    }

    void tick(double dt) {
        clock += dt;
        messageTime -= dt;
        updateSound();
        if (screen == Screen.RACE) {
            double steer = (down(KeyEvent.VK_RIGHT, KeyEvent.VK_D) ? 1 : 0) - (down(KeyEvent.VK_LEFT, KeyEvent.VK_A) ? 1 : 0);
            // small equal slices keep movement and bumps smooth, even if a frame is late
            int slices = Math.max(1, (int) Math.ceil(dt * 120));
            for (int i = 0; i < slices && screen == Screen.RACE; i++)
                step(dt / slices, steer, down(KeyEvent.VK_UP, KeyEvent.VK_W), down(KeyEvent.VK_DOWN, KeyEvent.VK_S),
                     keys.contains(KeyEvent.VK_SPACE));
        }
    }

    private void updateSound() {
        if (sound == null) return;
        sound.engine = screen == Screen.RACE;
        if (race != null) sound.revs = Math.min(1.2, Math.abs(race.player.speed) / race.player.v.top);
    }

    void step(double dt, double steer, boolean gas, boolean brake, boolean wheelie) {
        race.update(dt, steer, gas, brake, wheelie);
        double diff = Math.atan2(Math.sin(race.player.yaw - camYaw), Math.cos(race.player.yaw - camYaw));
        camYaw += diff * Math.min(1, dt * 6);
        if (race.finished) {
            save.coins += race.reward;
            Rank before = Rank.of(save.points);
            save.points = Math.max(0, save.points + Rank.pointsFor(race.player.place));
            Rank after = Rank.of(save.points);
            rankNews = after == before ? "Rank: " + after.title()
                    : (after.ordinal() > before.ordinal() ? "RANK UP!  " : "Rank down:  ") + after.title();
            double b = save.best[track.id][save.lapIndex()];
            if (b == 0 || race.player.finishTime < b) save.best[track.id][save.lapIndex()] = race.player.finishTime;
            save.write();
            screen = Screen.RESULT;
        }
    }

    // ------------------------------------------------------------------ drawing

    void render() {
        if (screen == Screen.GARAGE) {
            renderGarage();
        } else {
            renderWorld();
        }
        Graphics2D g = r.image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        switch (screen) {
            case GARAGE -> garageHud(g);
            case RACE -> raceHud(g);
            case PAUSE -> { raceHud(g); panel(g, "PAUSED", "ESC resume    R restart    Q garage (coins from this race are lost)"); }
            case RESULT -> {
                panel(g, place(race.player.place) + " PLACE!  +" + race.reward + " coins",
                        "Time " + time(race.player.finishTime) + "    ENTER garage    R race again");
                text(g, rankNews, W / 2, 320, 18, new Color(Rank.of(save.points).colour), true);
            }
        }
        g.dispose();
    }

    private void renderGarage() {
        r.camera(0, 3.3, -8.4, 0, -0.34);
        r.clear(0x10152b, 0x2c3a66);
        r.draw(stage);
        Vehicle v = Vehicle.ALL.get(browse);
        r.draw(v.mesh(), 0, 0.1, 0, clock * 0.8 + 2.4, 0);
    }

    private void renderWorld() {
        Race.Car p = race.player;
        double dist = 8.5;
        r.camera(p.x - Math.sin(camYaw) * dist, 3.9, p.z - Math.cos(camYaw) * dist, camYaw, -0.24);
        r.clear(track.skyTop, track.skyBottom);
        r.draw(track.ground);
        // lift the road over the ground: ground sits lower so the z-buffer never fights
        for (int i = 0; i < track.chunks.size(); i++) {
            double[] c = track.chunkCentres.get(i);
            if (Math.hypot(c[0] - p.x, c[1] - p.z) < 340) r.draw(track.chunks.get(i));
        }
        for (int i = 0; i < track.coins.size(); i++) {
            double[] c = track.coins.get(i);
            if (!race.taken[i] && Math.hypot(c[0] - p.x, c[1] - p.z) < 220)
                r.draw(coinMesh, c[0], 1.0, c[1], camYaw, 0);
        }
        for (Race.Car c : race.cars) r.draw(c.look(), c.x, 0, c.z, c.yaw, c.lean, c.wheelie, -0.9);
        for (Race.Car c : race.cars)
            if (c.damage > 0.6)                  // a little smoke from battered engines
                for (int i = 0; i < 3; i++) {
                    double t = (clock * 1.3 + i / 3.0) % 1;
                    r.draw(smokeMesh, c.x + Math.sin(c.yaw) * 0.9, 1.2 + t * 1.6, c.z + Math.cos(c.yaw) * 0.9,
                           camYaw, t * 2);
                }
    }

    /** A flat diamond that always faces the camera. */
    private static Mesh coinMesh() {
        Mesh m = new Mesh();
        m.quad(Mesh.p(0, 0.9, 0), Mesh.p(0.6, 0, 0), Mesh.p(0, -0.9, 0), Mesh.p(-0.6, 0, 0), 0xffd21f);
        return m;
    }

    private static Mesh smokeMesh() {
        Mesh m = new Mesh();
        m.quad(Mesh.p(0, 0.22, 0), Mesh.p(0.22, 0, 0), Mesh.p(0, -0.22, 0), Mesh.p(-0.22, 0, 0), 0x8a8a8a);
        return m;
    }

    private static Mesh stageMesh() {
        Mesh m = new Mesh();
        int n = 24;
        for (int i = 0; i < n; i++) {
            double a = 2 * Math.PI * i / n, b = 2 * Math.PI * (i + 1) / n;
            m.tri(Mesh.p(0, 0, 0), Mesh.p(3.6 * Math.cos(a), 0, 3.6 * Math.sin(a)),
                  Mesh.p(3.6 * Math.cos(b), 0, 3.6 * Math.sin(b)), i % 2 == 0 ? 0x4b5a8a : 0x55669c);
        }
        return m;
    }

    private static void text(Graphics2D g, String s, int x, int y, int size, Color c, boolean centre) {
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, size));
        if (centre) x -= g.getFontMetrics().stringWidth(s) / 2;
        g.setColor(new Color(0, 0, 0, 150));
        g.drawString(s, x + 2, y + 2);
        g.setColor(c);
        g.drawString(s, x, y);
    }

    private static final Color GOLD = new Color(0xffd21f), SOFT = new Color(0xc8d2f0);

    private void garageHud(Graphics2D g) {
        Vehicle v = Vehicle.ALL.get(browse);
        boolean owned = save.owned.contains(browse);
        text(g, "TRBO POLY", 30, 52, 38, Color.WHITE, false);
        Rank rank = Rank.of(save.points);
        text(g, rank.title(), 30, 82, 24, new Color(rank.colour), false);
        String next = rank == Rank.CHAMPION ? "Top rank!"
                : save.points + " / " + Rank.values()[rank.ordinal() + 1].points + " to " + Rank.values()[rank.ordinal() + 1].title();
        text(g, next, 30, 102, 14, SOFT, false);
        text(g, "Coins: " + save.coins, W - 220, 48, 26, GOLD, false);
        text(g, "Owned " + save.owned.size() + "/" + Vehicle.ALL.size(), W - 220, 76, 16, SOFT, false);
        text(g, "<", 180, 300, 60, Color.WHITE, true);
        text(g, ">", W - 180, 300, 60, Color.WHITE, true);
        text(g, v.name, W / 2, 110, 34, Color.WHITE, true);
        text(g, (v.bike ? "Motorcycle" : "Car") + "  -  " + (browse + 1) + " of " + Vehicle.ALL.size(), W / 2, 136, 16, SOFT, true);
        g.setColor(new Color(8, 10, 24, 200));
        g.fillRoundRect(W / 2 - 250, 384, 500, 152, 18, 18);
        bar(g, "Speed", v.top / 78, 396);
        bar(g, "Power", v.accel / 30, 418);
        bar(g, "Grip", v.grip / 2.6, 440);
        String action = owned ? "ENTER  -  RACE" : "ENTER  -  BUY for " + v.price + " coins";
        text(g, messageTime > 0 ? message : action, W / 2, 478, 24, owned ? Color.WHITE : GOLD, true);
        double best = save.best[track.id][save.lapIndex()];
        text(g, "Track: " + Track.NAMES[track.id] + "   Laps: " + save.laps + (best > 0 ? "   (best " + time(best) + ")" : ""), W / 2, 504, 18, Color.WHITE, true);
        text(g, "LEFT/RIGHT vehicle    UP/DOWN track    L laps    M mute" + (v.bike ? "    SPACE wheelie" : ""), W / 2, 528, 14, SOFT, true);
    }

    private void bar(Graphics2D g, String label, double value, int y) {
        text(g, label, W / 2 - 170, y + 11, 15, SOFT, false);
        g.setColor(new Color(0, 0, 0, 120));
        g.fillRoundRect(W / 2 - 100, y, 260, 12, 8, 8);
        g.setColor(new Color(0x2ee6a6));
        g.fillRoundRect(W / 2 - 100, y, (int) (260 * Math.min(1, value)), 12, 8, 8);
    }

    private void raceHud(Graphics2D g) {
        Race.Car p = race.player;
        text(g, place(p.place) + " / " + race.cars.size(), 24, 48, 36, Color.WHITE, false);
        text(g, "Lap " + Math.max(1, p.lap) + " / " + race.laps, 24, 76, 20, Color.WHITE, false);
        text(g, time(race.time), W / 2, 36, 22, Color.WHITE, true);
        text(g, "Coins " + race.coins, W - 160, 40, 24, GOLD, false);
        text(g, (int) (Math.abs(p.speed) * 3.6) + " km/h", W - 180, H - 46, 32, Color.WHITE, false);
        if (p.damage > 0.005)
            text(g, "Damage " + Math.round(p.damage * 100) + "%", 24, 100, 18, new Color(0xff8a5c), false);
        if (p.v.bike) text(g, "SPACE = WHEELIE", W - 180, H - 20, 11, SOFT, false);
        // minimap
        double s = 0.2;
        int mx = 92, my = H - 92;
        g.setColor(new Color(255, 255, 255, 170));
        g.setStroke(new BasicStroke(3));
        for (int i = 0; i < Track.SAMPLES; i += 4) {
            int j = (i + 4) % Track.SAMPLES;
            g.drawLine((int) (mx + track.x[i] * s), (int) (my - track.z[i] * s),
                       (int) (mx + track.x[j] * s), (int) (my - track.z[j] * s));
        }
        for (Race.Car c : race.cars) {
            g.setColor(c == p ? GOLD : new Color(0xff3355));
            int d = c == p ? 10 : 7;
            g.fillOval((int) (mx + c.x * s) - d / 2, (int) (my - c.z * s) - d / 2, d, d);
        }
        if (race.countdown > 0) text(g, "" + (int) Math.ceil(race.countdown), W / 2, 200, 100, GOLD, true);
        else if (race.time < 1) text(g, "GO!", W / 2, 200, 100, new Color(0x2ee6a6), true);
    }

    private void panel(Graphics2D g, String title, String sub) {
        g.setColor(new Color(0, 0, 0, 170));
        g.fillRoundRect(130, 180, W - 260, 150, 24, 24);
        text(g, title, W / 2, 245, 36, GOLD, true);
        text(g, sub, W / 2, 295, 17, Color.WHITE, true);
    }

    private static String place(int p) {
        return p + (p % 100 / 10 == 1 ? "th" : p % 10 == 1 ? "st" : p % 10 == 2 ? "nd" : p % 10 == 3 ? "rd" : "th");
    }

    private static String time(double t) {
        return String.format(Locale.ROOT, "%d:%05.2f", (int) t / 60, t % 60);
    }

    @Override protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        render();
        double s = Math.min(getWidth() / (double) W, getHeight() / (double) H);
        int w = (int) (W * s), h = (int) (H * s);
        g.drawImage(r.image, (getWidth() - w) / 2, (getHeight() - h) / 2, w, h, null);
    }

    // ------------------------------------------------------------------ startup

    public static void main(String[] args) throws Exception {
        if (args.length > 0 && args[0].equals("--selftest")) {
            SelfTest.run(args.length > 1 ? new File(args[1]) : null);
            return;
        }
        SwingUtilities.invokeLater(() -> {
            Save save = new Save(Path.of(System.getProperty("user.home"), ".turbopoly.properties"));
            Main game = new Main(save, Sound.start());
            JFrame f = new JFrame("Trbo Poly");
            f.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
            f.add(game);
            f.pack();
            f.setLocationRelativeTo(null);
            f.setVisible(true);
            game.requestFocusInWindow();
            long[] last = {System.nanoTime()};
            new javax.swing.Timer(15, e -> {
                long now = System.nanoTime();
                game.tick(Math.min(0.05, (now - last[0]) / 1e9));
                last[0] = now;
                game.repaint();
            }).start();
        });
    }
}
