import java.util.*;

/** Game rules and physics for one race. No drawing here, so it can be tested headless. */
public final class Race {
    static final class Car {
        Vehicle v;
        double x, z, yaw, speed, lean, lane, skill;
        Mesh mesh;
        int sample, travelled, lap, place;
        double finishTime = -1;
    }

    static final int LAPS = 3, COIN_VALUE = 10;
    static final int[] RIVAL_PAINT = {0x1d8cf8, 0xffb703, 0x8338ec, 0x2a9d4b, 0xf1f1f1};
    static final int[] PRIZE = {300, 200, 140, 90, 60, 40};

    final Track track;
    final Car player;
    final List<Car> cars = new ArrayList<>();
    final boolean[] taken;
    double countdown = 3.0, time, nitro = 1.0;
    int coins, coinsThisFrame, reward;
    boolean finished, boosting, offRoad;

    Race(Track track, Vehicle mine, long seed) {
        this.track = track;
        this.taken = new boolean[track.coins.size()];
        Random rnd = new Random(seed);
        int me = Vehicle.ALL.indexOf(mine);
        for (int i = 0; i < 6; i++) {
            Car c = new Car();
            // rivals are picked from vehicles close to yours, so races stay fair
            c.v = i == 5 ? mine : Vehicle.ALL.get(Math.max(0, Math.min(Vehicle.ALL.size() - 1, me + rnd.nextInt(7) - 3)));
            c.skill = 0.955 + i * 0.022;
            c.mesh = i == 5 ? mine.mesh() : c.v.repainted(RIVAL_PAINT[i]);
            c.lane = i % 2 == 0 ? -3.5 : 3.5;
            c.sample = Math.floorMod(-4 - (i / 2) * 3, Track.SAMPLES);
            float[] q = track.side(c.sample, c.lane, 0);
            c.x = q[0];
            c.z = q[2];
            c.yaw = track.heading(c.sample);
            c.travelled = -4 - (i / 2) * 3;
            cars.add(c);
        }
        player = cars.get(5);
        rank();
    }

    /** steer: -1 left .. +1 right. */
    void update(double dt, double steer, boolean gas, boolean brake, boolean boost) {
        coinsThisFrame = 0;
        if (countdown > 0) {
            countdown -= dt;
            return;
        }
        time += dt;
        drive(player, dt, steer, gas && !finished, brake || finished, boost && !finished);
        for (Car c : cars)
            if (c != player) driveAi(c, dt);
        collide();
        collect();
        for (Car c : cars) {
            progress(c);
            if (c.finishTime < 0 && c.travelled >= LAPS * Track.SAMPLES) c.finishTime = time;
        }
        rank();
        if (!finished && player.finishTime >= 0) {
            finished = true;
            reward = PRIZE[player.place - 1] + coins * COIN_VALUE;
        }
    }

    private void drive(Car c, double dt, double steer, boolean gas, boolean brake, boolean boost) {
        double top = c.v.top, acc = c.v.accel;
        boosting = boost && nitro > 0.02 && gas;
        if (boosting) {
            top *= 1.3;
            acc *= 1.8;
            nitro = Math.max(0, nitro - dt * 0.4);
        } else {
            nitro = Math.min(1, nitro + dt * 0.06);
        }
        double[] off = offset(c);
        offRoad = Math.abs(off[0]) > Track.HALF_WIDTH + 1;
        if (offRoad) top *= 0.45;

        if (gas) c.speed += acc * dt * Math.max(0, 1 - c.speed / top);
        else c.speed -= 5 * dt;
        if (brake) c.speed -= 32 * dt;
        if (c.speed > top) c.speed -= 22 * dt;
        c.speed = Math.max(brake && !gas && !finished ? -8 : 0, c.speed);

        double bite = Math.min(1, Math.abs(c.speed) / 9);
        double fade = 1 - 0.35 * Math.min(1, Math.abs(c.speed) / 80);
        c.yaw += steer * c.v.grip * bite * fade * dt * Math.signum(c.speed);
        c.lean += (steer * (c.v.bike ? -0.45 : 0.05) * Math.min(1, c.speed / 25) - c.lean) * Math.min(1, dt * 8);
        c.x += Math.sin(c.yaw) * c.speed * dt;
        c.z += Math.cos(c.yaw) * c.speed * dt;

        // invisible wall well outside the kerbs so you can't get lost
        off = offset(c);
        double limit = Track.HALF_WIDTH + 6;
        if (Math.abs(off[0]) > limit) {
            double h = track.heading(c.sample), push = off[0] - Math.signum(off[0]) * limit;
            c.x -= Math.cos(h) * push;
            c.z += Math.sin(h) * push;
            c.speed *= 1 - Math.min(1, dt * 2);
        }
    }

    /** {sideways distance from the centre line}. */
    private double[] offset(Car c) {
        c.sample = track.nearest(c.x, c.z, c.sample);
        double h = track.heading(c.sample);
        return new double[] {(c.x - track.x[c.sample]) * Math.cos(h) - (c.z - track.z[c.sample]) * Math.sin(h)};
    }

    private void driveAi(Car c, double dt) {
        c.sample = track.nearest(c.x, c.z, c.sample);
        float[] target = track.side(c.sample + 5 + (int) (c.speed / 12), c.lane, 0);
        double want = Math.atan2(target[0] - c.x, target[2] - c.z);
        double diff = Math.atan2(Math.sin(want - c.yaw), Math.cos(want - c.yaw));
        c.yaw += Math.max(-2.6 * dt, Math.min(2.6 * dt, diff * 4 * dt));
        double turn = Math.abs(Math.atan2(Math.sin(track.heading((c.sample + 14) % Track.SAMPLES) - track.heading(c.sample)),
                                          Math.cos(track.heading((c.sample + 14) % Track.SAMPLES) - track.heading(c.sample))));
        double goal = c.v.top * c.skill * (1 - Math.min(0.3, turn * 0.35));
        c.speed += Math.max(-25 * dt, Math.min(c.v.accel * 0.7 * dt, goal - c.speed));
        c.lean = c.v.bike ? Math.max(-0.45, Math.min(0.45, -diff * 2)) : 0;
        c.x += Math.sin(c.yaw) * c.speed * dt;
        c.z += Math.cos(c.yaw) * c.speed * dt;
    }

    private void progress(Car c) {
        int now = track.nearest(c.x, c.z, c.sample);
        c.sample = now;
        int prev = Math.floorMod(c.travelled, Track.SAMPLES);
        int step = Math.floorMod(now - prev + Track.SAMPLES / 2, Track.SAMPLES) - Track.SAMPLES / 2;
        c.travelled += step;
        c.lap = Math.max(1, Math.min(LAPS, Math.floorDiv(c.travelled, Track.SAMPLES) + 1));
    }

    private void collide() {
        for (int i = 0; i < cars.size(); i++)
            for (int j = i + 1; j < cars.size(); j++) {
                Car a = cars.get(i), b = cars.get(j);
                double dx = b.x - a.x, dz = b.z - a.z, d = Math.hypot(dx, dz);
                double min = (a.v.bike ? 1.0 : 1.5) + (b.v.bike ? 1.0 : 1.5);
                if (d >= min || d == 0) continue;
                double push = (min - d) / 2 / d;
                a.x -= dx * push; a.z -= dz * push;
                b.x += dx * push; b.z += dz * push;
                a.speed *= 0.995; b.speed *= 0.995;
            }
    }

    private void collect() {
        for (int i = 0; i < taken.length; i++) {
            if (taken[i]) continue;
            double[] q = track.coins.get(i);
            if (Math.hypot(q[0] - player.x, q[1] - player.z) < 2.2) {
                taken[i] = true;
                coins++;
                coinsThisFrame++;
                nitro = Math.min(1, nitro + 0.08);
            }
        }
        // coins come back once you're half a lap away
        for (int i = 0; i < taken.length; i++) {
            double[] q = track.coins.get(i);
            if (taken[i] && Math.hypot(q[0] - player.x, q[1] - player.z) > 250) taken[i] = false;
        }
    }

    private void rank() {
        List<Car> order = new ArrayList<>(cars);
        order.sort((a, b) -> {
            if (a.finishTime >= 0 || b.finishTime >= 0) {
                if (a.finishTime < 0) return 1;
                if (b.finishTime < 0) return -1;
                return Double.compare(a.finishTime, b.finishTime);
            }
            return Integer.compare(b.travelled, a.travelled);
        });
        for (int i = 0; i < order.size(); i++) order.get(i).place = i + 1;
    }
}
