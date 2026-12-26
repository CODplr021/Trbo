import java.util.*;

/** Game rules and physics for one race. No drawing here, so it can be tested headless. */
public final class Race {
    static final class Car {
        Vehicle v;
        double x, z, yaw, speed, lean, lane, skill;
        double held, wheelie, aim, passLane, passTime, damage, hurtTime;
        private Mesh dented;
        private int dentLevel;

        /** The model to draw: the original, or a dented copy once damaged. */
        Mesh look() {
            int level = (int) Math.ceil(damage * 3 - 1e-9);
            if (level <= 0) return mesh;
            if (level != dentLevel) {
                dentLevel = level;
                dented = mesh.dented(level);
            }
            return dented;
        }
        Mesh mesh;
        int sample, travelled, lap, place;
        double finishTime = -1;
    }

    static final int COIN_VALUE = 10;
    static final int[] LAP_CHOICES = {1, 3, 5, 10, 20};
    static final double BUILD_TIME = 12, BUILD_BONUS = 0.3, WHEELIE_ANGLE = 0.65;
    final int laps;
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
    double countdown = 3.0, time;
    int coins, coinsThisFrame, reward;
    boolean finished, offRoad;

    static int reward(int place, int coins) {
        return PRIZE[Math.min(place, PRIZE.length) - 1] + BONUS[Math.min(place, BONUS.length) - 1]
                + coins * COIN_VALUE;
    }

    Race(Track track, Vehicle mine, long seed) {
        this(track, mine, seed, Rank.COPPER, 3);
    }

    Race(Track track, Vehicle mine, long seed, Rank rank, int laps) {
        this.laps = laps;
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
            c.aim = (i % 3 - 1) * 4.5;
            c.yaw = track.heading(c.sample);
            c.travelled = row;
            cars.add(c);
        }
        player = cars.get(meSlot);
        rank();
    }

    /** steer: -1 left .. +1 right. */
    void update(double dt, double steer, boolean gas, boolean brake, boolean wheelie) {
        coinsThisFrame = 0;
        if (countdown > 0) {
            countdown -= dt;
            return;
        }
        time += dt;
        drive(player, dt, steer, gas && !finished, brake || finished, wheelie && !finished);
        for (Car c : cars)
            if (c != player) driveAi(c, dt);
        for (Car c : cars) c.hurtTime -= dt;
        collide();
        hitScenery();
        collect();
        for (Car c : cars) {
            progress(c);
            if (c.finishTime < 0 && c.travelled >= laps * Track.SAMPLES) c.finishTime = time;
        }
        rank();
        if (!finished && player.finishTime >= 0) {
            finished = true;
            reward = reward(player.place, coins);
        }
    }

    /** The longer the throttle is held, the higher the speed it can climb to. */
    static double reach(Car c) {
        return c.v.top * (1 - 0.06 * c.damage) * (1 + BUILD_BONUS * Math.min(1, c.held / BUILD_TIME));
    }

    private void drive(Car c, double dt, double steer, boolean gas, boolean brake, boolean wheelie) {
        double[] off = offset(c);
        offRoad = Math.abs(off[0]) > Track.HALF_WIDTH + 1;
        if (brake) c.held = 0;
        else if (gas && !offRoad) c.held = Math.min(BUILD_TIME, c.held + dt);
        else c.held = Math.max(0, c.held - dt * 4);
        double top = reach(c), acc = c.v.accel * 0.85;
        if (offRoad) top *= 0.45;

        boolean up = wheelie && c.v.bike && c.speed > 8;
        c.wheelie += ((up ? WHEELIE_ANGLE : 0) - c.wheelie) * Math.min(1, dt * 6);
        steer *= 1 - 0.5 * c.wheelie / WHEELIE_ANGLE;      // less grip with the front wheel up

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
        double limit = Track.HALF_WIDTH + 20;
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

    /** Rivals take the inside of corners, go round slower cars and ease off for bends. */
    private void driveAi(Car c, double dt) {
        c.sample = track.nearest(c.x, c.z, c.sample);
        double here = track.heading(c.sample);
        double bend = angle(track.heading((c.sample + 16) % Track.SAMPLES) - here);
        double lane = c.lane * 0.6 + Math.max(-4.5, Math.min(4.5, bend * 14));

        // is somebody in the way? pick a side and stick with it, so nobody twitches
        c.passTime -= dt;
        double fx = Math.sin(c.yaw), fz = Math.cos(c.yaw);
        if (c.passTime <= 0) {
            for (Car o : cars) {
                if (o == c) continue;
                double dx = o.x - c.x, dz = o.z - c.z;
                double ahead = dx * fx + dz * fz, across = dx * fz - dz * fx;
                if (ahead > 0 && ahead < 8 + c.speed * 0.25 && Math.abs(across) < 3.2 && o.speed < c.speed + 2) {
                    double h = track.heading(o.sample);
                    double theirs = (o.x - track.x[o.sample]) * Math.cos(h) - (o.z - track.z[o.sample]) * Math.sin(h);
                    c.passLane = theirs > 0 ? theirs - 4.2 : theirs + 4.2;
                    c.passTime = 1.0;
                    break;
                }
            }
        }
        if (c.passTime > 0) lane = c.passLane;
        lane = Math.max(-6.5, Math.min(6.5, lane));
        c.aim += Math.max(-5 * dt, Math.min(5 * dt, lane - c.aim));    // change lanes gradually

        float[] target = track.side(c.sample + 4 + (int) (c.speed / 14), c.aim, 0);
        double diff = angle(Math.atan2(target[0] - c.x, target[2] - c.z) - c.yaw);
        c.yaw += Math.max(-2.8 * dt, Math.min(2.8 * dt, diff * 4 * dt));

        c.held = Math.min(BUILD_TIME, c.held + dt);
        double goal = reach(c) * c.skill * (1 - Math.min(0.15, Math.abs(bend) * 0.12 / (c.v.grip / 2)));
        double acc = c.v.accel * 0.85;
        c.speed += Math.max(-25 * dt, Math.min(acc * dt * Math.max(0.15, 1 - c.speed / goal), goal - c.speed));
        double lean = c.v.bike ? Math.max(-0.45, Math.min(0.45, -diff * 2)) : 0;
        c.lean += (lean - c.lean) * Math.min(1, dt * 8);
        c.x += Math.sin(c.yaw) * c.speed * dt;
        c.z += Math.cos(c.yaw) * c.speed * dt;
    }

    private void progress(Car c) {
        int now = track.nearest(c.x, c.z, c.sample);
        c.sample = now;
        int prev = Math.floorMod(c.travelled, Track.SAMPLES);
        int step = Math.floorMod(now - prev + Track.SAMPLES / 2, Track.SAMPLES) - Track.SAMPLES / 2;
        c.travelled += step;
        c.lap = Math.max(1, Math.min(laps, Math.floorDiv(c.travelled, Track.SAMPLES) + 1));
    }

    /** Each vehicle is a few circles in a line, so long cars can't sink into each other. */
    private void collide() {
        for (int i = 0; i < cars.size(); i++)
            for (int j = i + 1; j < cars.size(); j++) {
                Car a = cars.get(i), b = cars.get(j);
                if (Math.abs(a.x - b.x) > 7 || Math.abs(a.z - b.z) > 7) continue;
                double worst = 0, nx = 0, nz = 0;
                for (double p : spine(a))
                    for (double q : spine(b)) {
                        double dx = b.x + Math.sin(b.yaw) * q - a.x - Math.sin(a.yaw) * p;
                        double dz = b.z + Math.cos(b.yaw) * q - a.z - Math.cos(a.yaw) * p;
                        double d = Math.hypot(dx, dz), overlap = radius(a) + radius(b) - d;
                        if (overlap > worst && d > 0.001) { worst = overlap; nx = dx / d; nz = dz / d; }
                    }
                if (worst == 0) continue;
                double closing = (Math.sin(a.yaw) * a.speed - Math.sin(b.yaw) * b.speed) * nx
                        + (Math.cos(a.yaw) * a.speed - Math.cos(b.yaw) * b.speed) * nz;
                if (closing > 7) {          // gentle bumps and rubbing do no harm
                    hurt(a, closing / 300);
                    hurt(b, closing / 300);
                }
                double push = worst / 2;
                a.x -= nx * push; a.z -= nz * push;
                b.x += nx * push; b.z += nz * push;
                a.speed *= 0.998; b.speed *= 0.998;
            }
    }

    private void hurt(Car c, double amount) {
        if (c.hurtTime > 0) return;
        c.damage = Math.min(1, c.damage + Math.min(0.15, amount));
        c.hurtTime = 1.5;
    }

    /** Trees, towers, rocks and posts are solid. */
    private void hitScenery() {
        for (Car c : cars)
            for (double[] o : track.solids) {
                if (Math.abs(o[0] - c.x) > 7 || Math.abs(o[1] - c.z) > 7) continue;
                for (double p : spine(c)) {
                    double dx = c.x + Math.sin(c.yaw) * p - o[0], dz = c.z + Math.cos(c.yaw) * p - o[1];
                    double d = Math.hypot(dx, dz), overlap = o[2] + radius(c) - d;
                    if (overlap <= 0 || d < 0.001) continue;
                    double nx = dx / d, nz = dz / d;
                    double into = -(Math.sin(c.yaw) * nx + Math.cos(c.yaw) * nz) * c.speed;
                    c.x += nx * overlap;
                    c.z += nz * overlap;
                    if (into > 4) {
                        hurt(c, into / 160);
                        c.speed *= 0.5;
                        c.held = 0;
                    }
                }
            }
    }

    private static final double[] BIKE_SPINE = {-0.75, 0, 0.75}, CAR_SPINE = {-1.3, 0, 1.3};

    static double[] spine(Car c) {
        return c.v.bike ? BIKE_SPINE : CAR_SPINE;
    }

    static double radius(Car c) {
        return c.v.bike ? 0.6 : 1.1;
    }

    private void collect() {
        for (int i = 0; i < taken.length; i++) {
            if (taken[i]) continue;
            double[] q = track.coins.get(i);
            if (Math.hypot(q[0] - player.x, q[1] - player.z) < 2.2) {
                taken[i] = true;
                coins++;
                coinsThisFrame++;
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
