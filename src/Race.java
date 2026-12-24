import java.util.*;

/** Game rules and physics for one race. No drawing here, so it can be tested headless. */
public final class Race {
    static final class Car {
        Vehicle v;
        double x, z, yaw, speed, lean, lane, skill, nitro = 1;
        Mesh mesh;
        int sample, travelled, lap, place;
        double finishTime = -1;
    }

    static final int LAPS = 3, COIN_VALUE = 10;
    static final int RIVALS = 18;
    static final int[] RIVAL_PAINT = {0x1d8cf8, 0xffb703, 0x8338ec, 0x2a9d4b, 0xf1f1f1, 0xff6b1a,
        0x14b8a6, 0xff4d8d, 0x2b2d42, 0x9bdb2b, 0x7a1f2b, 0x00d9ff, 0xc77dff, 0x8d6e63,
        0x0b5d1e, 0xfff275, 0x3a0ca3, 0xadb5bd};
    static final int[] PRIZE = {300, 200, 140, 90, 60, 40};   // 7th and below get the last one
    static final int[] BONUS = {100, 50, 25, 10};               // 4th and below get the last one

    final Track track;
    final Car player;
    final List<Car> cars = new ArrayList<>();
    final boolean[] taken;
    double countdown = 3.0, time, nitro = 1.0;
    int coins, coinsThisFrame, reward;
    boolean finished, boosting, offRoad;

    static int reward(int place, int coins) {
        return PRIZE[Math.min(place, PRIZE.length) - 1] + BONUS[Math.min(place, BONUS.length) - 1]
                + coins * COIN_VALUE;
    }

    Race(Track track, Vehicle mine, long seed) {
        this(track, mine, seed, Rank.COPPER);
    }

    Race(Track track, Vehicle mine, long seed, Rank rank) {
        this.track = track;
        this.taken = new boolean[track.coins.size()];
        Random rnd = new Random(seed);
        int me = Vehicle.ALL.indexOf(mine);
        int meSlot = RIVALS / 2;              // you start in the middle of the grid
        for (int i = 0, paint = 0; i <= RIVALS; i++) {
            Car c = new Car();
            boolean isMe = i == meSlot;
            // rivals drive vehicles priced close to yours, so races stay fair
            c.v = isMe ? mine : Vehicle.ALL.get(Math.max(0, Math.min(Vehicle.ALL.size() - 1, me + rnd.nextInt(7) - 3)));
            c.skill = 0.95 + 0.09 * rnd.nextDouble() + 0.012 * rank.ordinal();
            c.lane = (rnd.nextDouble() - 0.5) * 9;
            if (!isMe) c.mesh = c.v.repainted(RIVAL_PAINT[paint++]);
            else c.mesh = mine.mesh();
            int row = -3 - (i / 3) * 3;
            c.sample = Math.floorMod(row, Track.SAMPLES);
            float[] q = track.side(c.sample, (i % 3 - 1) * 4.5, 0);
            c.x = q[0];
            c.z = q[2];
            c.yaw = track.heading(c.sample);
            c.travelled = row;
            cars.add(c);
        }
        player = cars.get(meSlot);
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
            reward = reward(player.place, coins);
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

    private static double angle(double a) {
        return Math.atan2(Math.sin(a), Math.cos(a));
    }

    /** Rivals take the inside of corners, go round slower cars, ease off for bends and use nitro. */
    private void driveAi(Car c, double dt) {
        c.sample = track.nearest(c.x, c.z, c.sample);
        double here = track.heading(c.sample);
        double bend = angle(track.heading((c.sample + 16) % Track.SAMPLES) - here);
        double lane = c.lane * 0.6 + Math.max(-4.5, Math.min(4.5, bend * 14));

        // is somebody in the way?
        double fx = Math.sin(c.yaw), fz = Math.cos(c.yaw);
        for (Car o : cars) {
            if (o == c) continue;
            double dx = o.x - c.x, dz = o.z - c.z;
            double ahead = dx * fx + dz * fz, across = dx * fz - dz * fx;
            if (ahead > 0 && ahead < 8 + c.speed * 0.25 && Math.abs(across) < 3.2 && o.speed < c.speed + 2) {
                double h = track.heading(o.sample);
                double theirs = (o.x - track.x[o.sample]) * Math.cos(h) - (o.z - track.z[o.sample]) * Math.sin(h);
                lane = theirs > 0 ? theirs - 4.2 : theirs + 4.2;
                break;
            }
        }
        lane = Math.max(-6.5, Math.min(6.5, lane));

        float[] target = track.side(c.sample + 4 + (int) (c.speed / 14), lane, 0);
        double diff = angle(Math.atan2(target[0] - c.x, target[2] - c.z) - c.yaw);
        c.yaw += Math.max(-2.8 * dt, Math.min(2.8 * dt, diff * 5 * dt));

        boolean boost = Math.abs(bend) < 0.22 && c.nitro > (boostingAi(c) ? 0.05 : 0.7);
        if (boost) c.nitro = Math.max(0, c.nitro - dt * 0.4);
        else c.nitro = Math.min(1, c.nitro + dt * 0.07);
        double goal = c.v.top * c.skill * (1 - Math.min(0.3, Math.abs(bend) * 0.3 / (c.v.grip / 2)));
        if (boost) goal *= 1.2;
        double acc = c.v.accel * (boost ? 1.4 : 0.75);
        c.speed += Math.max(-25 * dt, Math.min(acc * dt * Math.max(0.15, 1 - c.speed / goal), goal - c.speed));
        c.lean = c.v.bike ? Math.max(-0.45, Math.min(0.45, -diff * 2)) : 0;
        c.x += Math.sin(c.yaw) * c.speed * dt;
        c.z += Math.cos(c.yaw) * c.speed * dt;
    }

    private boolean boostingAi(Car c) {
        return c.speed > c.v.top * c.skill;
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
