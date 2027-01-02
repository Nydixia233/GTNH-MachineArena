package cn.aivideo.machinearena;

import static cn.aivideo.machinearena.Movement.square;

/** Each pilot uses the last completed positions. Neither side can see this tick's rival velocity. */
final class Pilot {
    static final double CHILLED = 0.70;
    private final Movement body;
    private final Loadout kit;
    private final Avoidance avoidance;
    final LaserPlan laser;
    final HammerPlan hammer;
    DefensePlan defense;
    final Observation rival = new Observation();
    boolean coordinated;
    boolean expectMallet;
    int evadedMalletAt = -1;
    Order order;
    // Used only by a replay to compare legal attacks at one full-charge decision.
    Order replayAttack;
    // Reflect the random lateral preference, preserving the draw order and wall constraints.
    boolean mirrorFlank;

    enum Order {
        BUSY, BASIC, SPECIAL, FINISH_DEFENSE, LOCKED_ATTACK, LETHAL, REPOSITION, INTERRUPT_RISK,
        SAVE_SWING, TOO_LATE, COUNTER, FINISH
    }
    private int turn, flank, burst, rest, retreat, escape, circleDelay;
    private double exitX, exitZ;
    private double variation, forward, side, pace;

    Pilot(Movement body) {
        this.body = body;
        kit = body.kind.kit;
        laser = kit == Loadout.LASER ? new LaserPlan(body, rival) : null;
        hammer = kit == Loadout.HAMMER ? new HammerPlan(body, rival) : null;
        avoidance = new Avoidance(body);
        avoidance.reaction = body.kind.tactic.reaction;
    }

    private double roll() { return body.random.getAsDouble(); }

    void observe(Duel.Fighter enemy, int tick) {
        coordinated = kit == Loadout.LASER || kit == Loadout.HAMMER && enemy.kind == Machine.LASER;
        rival.read(enemy, tick);
        order = Order.BUSY;
    }

    private void course(double lateralRoom) {
        variation = roll() * 2 - 1;
        flank = roll() < 0.5 ? 1 : -1;
        if (mirrorFlank) flank = -flank;
        if (Math.abs(lateralRoom) > 0.48 * body.limit) flank = lateralRoom > 0 ? 1 : -1;
        turn = 27 + (int) (roll() * 33);
        avoidance.reaction = body.kind.tactic.reaction + (int) (roll() * 3);
    }

    void steer(Duel.Fighter self, Duel.Fighter enemy, double gap, int tick) {
        if (body.cruise != null) {
            Cruise drive = body.cruise;
            drive.steer(tick, gap);
            if (body.ricochet || body.hydraulicPhase > 0) {
                // The dash keeps its locked bearing. Its weapon can still swing on approach.
                if (coordinated) commit(self, enemy, tick, false);
                if (body.hydraulicPhase != 7) {
                    body.vx = drive.dx;
                    body.vz = drive.dz;
                }
            } else {
                avoidance.drive(self, enemy, tick, drive.dx, drive.dz);
            }
            return;
        }
        if (body.course != null) {
            avoidance.drive(self, enemy, tick, body.course.vx(), body.course.vz());
            return;
        }
        double center = -body.x * body.faceX - body.z * body.faceZ;
        double cross = body.x * body.faceZ - body.z * body.faceX;
        if (--turn <= 0) course(cross);
        if (rest > 0) rest--;
        if (burst > 0) burst--;
        if (retreat > 0) retreat--;
        if (circleDelay > 0) circleDelay--;
        if (escape > 0) escape--;
        Movement other = enemy.motion;
        double across = (other.z - other.prevZ) * body.faceX - (other.x - other.prevX) * body.faceZ;
        pace = body.kind.speed;
        boolean charging = coordinated ? rival.charging(avoidance.reaction) : rival.casting == Duel.SPECIAL;
        boolean ready = self.casting == Duel.NONE && body.guard == 0 && body.dodge == 0;
        if (laser != null && enemy.kind.kit.melee()) {
            boolean heavy = enemy.kind == Machine.HAMMER ? charging : rival.casting == Duel.SPECIAL;
            laser.steer(self, enemy, gap, tick, ready, heavy, variation, flank);
            // A lethal mallet may leave only two flight ticks. Recognize the visible lift
            // before committing to a long charge. Its aim is still free until release.
            expectMallet = self.energy() == Duel.MAX_EU && enemy.kind == Machine.HAMMER
                && rival.casting == Duel.NORMAL
                && rival.basicAge >= 2 && laser.contact <= rival.windup + 1
                && self.kit.malletLethal(tick + rival.windup + 1, rival.stacks);
            avoidance.drive(self, enemy, tick, laser.dx, laser.dz);
            return;
        }
        if (hammer != null && coordinated) {
            hammer.steer(self, enemy, gap, tick, charging, ready, variation, flank);
            avoidance.drive(self, enemy, tick, hammer.dx, hammer.dz);
            return;
        }
        switch (kit) {
            case HAMMER:
                if (ready && self.lastStrike == tick - 1 && gap < 3.6 && !charging) {
                    retreat = 6 + (int) (roll() * 11);
                    burst = 0;
                }
                if (ready && rest == 0 && (gap > 5 || charging && gap > 2)) {
                    retreat = 0;
                    burst = charging ? 13 : 10;
                    rest = 54;
                }
                forward = gap - (charging ? 0.4 : 1.85 + variation * 1.1);
                side = flank * 0.42 + across * 1.8;
                if (burst > 0) {
                    forward = 1.65;
                    pace *= 1.99;
                } else if (retreat > 0) {
                    forward = -0.71;
                    side = 0.84 * flank;
                    pace *= 0.7;
                } else if (gap > kit.reach) pace *= 1.4;
                break;
            case CUTTER:
                boolean hot = self.kit.boost > 0;
                if (ready && !hot && self.lastStrike == tick - 1 && gap < 3 && roll() < 0.28) {
                    retreat = 9 + (int) (roll() * 6);
                    flank = -flank;
                }
                if (hot) retreat = 0;
                forward = retreat > 0 ? -1.12 : (gap - (hot ? 0.9 : 1.9 + variation * 0.8)) * 0.85;
                side = flank * (hot ? 0.7 : 1.25) + across * 0.83;
                if (gap > kit.reach && retreat == 0) pace *= 1.49;
                else if (hot || retreat > 0) pace *= 1.16;
                break;
            case MIXER:
                boolean pulling = !self.kit.locked(tick) && active(self, AttackShape.VORTEX, tick) != null;
                forward = (gap - (pulling ? 1.15 : 2.15 + 0.85 * variation)) * 0.89;
                side = across * 1.82 + 0.85 * flank;
                if (gap > kit.reach) pace *= gap > 8 ? 1.42 : 1.08;
                if (gap < 2) pace *= 0.71;
                if (self.chill > 0) pace *= 1.29;
                if (pulling) pace *= 0.81;
                break;
            case CRYO:
                forward = (gap - 7.4 - variation * 2.6) * 0.4;
                side = flank * 0.94;
                // Keep the ice sheet between the nozzle and the pursuer.
                Projectile ice = active(self, AttackShape.ICE, tick);
                if (ice != null) {
                    double dx = ice.x - body.x, dz = ice.z - body.z;
                    side = (dx * body.faceZ - dz * body.faceX) * 0.43 + flank * 0.28;
                    forward = (gap - 8.4) * 0.55;
                }
                break;
            case CENTRIFUGE:
                forward = (gap - 10.4 - variation * 3.5) * 0.24;
                side = flank * 1.36;
                Projectile disc = active(self, AttackShape.DISC_BACK, tick);
                if (disc != null && disc.variant == 0 && !disc.hit) {
                    double offset = (disc.z - other.z) * body.faceX - (disc.x - other.x) * body.faceZ;
                    side = Math.max(-1.6, Math.min(1.6, 2.4 * across - 0.55 * offset));
                }
                break;
            case ARC:
                forward = center * 0.18 + (gap - 9) * 0.05;
                side = cross * 0.18 + 0.39 * flank;
                pace *= charging ? 0.78 : 0.65;
                break;
            case WIRE:
                forward = (gap - 8.8 - variation * 2.15) * 0.41;
                side = flank;
                Projectile grid = active(self, AttackShape.GRID, tick);
                if (grid != null) {
                    // Move around the perimeter to put a live segment in the path of pursuit.
                    int route = grid.cutEdge < 0 ? flank : (grid.cutEdge + 2) % 3;
                    double angle = grid.variant * 0.001 + route * AttackShape.TRIANGLE;
                    double dx = grid.x + 10.6 * Math.cos(angle) - body.x;
                    double dz = grid.z + 10.6 * Math.sin(angle) - body.z;
                    forward = (dx * body.faceX + dz * body.faceZ) * 0.17 + (gap - 8) * 0.26;
                    side = (dz * body.faceX - dx * body.faceZ) * 0.21 + flank * 0.41;
                }
                break;
            case LASER:
                if (ready && gap < 5.4 && rest == 0) {
                    burst = 12;
                    rest = 68;
                    if (Math.abs(cross) > 2) flank = cross > 0 ? 1 : -1;
                }
                forward = (gap - 17 - variation * 3.1) * 0.27;
                side = flank * (tick - self.kit.lastFired <= 14 ? 1.26 : 0.53);
                if (burst > 0) {
                    pace *= 1.72;
                    side = flank * 1.46;
                }
                break;
            default: throw new AssertionError(kit);
        }

        forward = Math.max(-1.65, Math.min(2.6, forward));
        double distance = Math.sqrt(square(body.x, body.z));
        double rim = Math.max(0, (distance - body.limit + 5.5) / 5.5);
        if (rim > 0) {
            // A retreating pilot needs a tangent before it runs out of room.
            if (!kit.melee() && forward < 0 && Math.abs(cross) > 3) {
                flank = cross > 0 ? 1 : -1;
                side += flank * 1.25 * rim;
            }
            forward += center / distance * rim * 2.35;
            side += cross / distance * rim * 2.35;
        }
        if (!coordinated && self.casting == Duel.SPECIAL) pace *= 0.44;
        if (self.chill > 0) pace *= CHILLED;
        if (self.bound > 0) pace *= 0.76;
        double scale = pace / Math.max(0.65, Math.sqrt(square(forward, side)));
        double dx = (forward * body.faceX - side * body.faceZ) * scale;
        double dz = (forward * body.faceZ + side * body.faceX) * scale;
        if (!kit.melee() && kit != Loadout.ARC && gap < 8 && distance > body.limit - 8.5
                && circleDelay == 0 && ready && self.bound == 0) {
            bypass(distance, cross);
        }
        if (escape > 0 && self.casting != Duel.SPECIAL && self.bound == 0) {
            double speed = pace * (kit == Loadout.LASER ? 1.58 : 1.29);
            dx = exitX * speed;
            dz = exitZ * speed;
        }
        avoidance.drive(self, enemy, tick, dx, dz);
    }

    // Decide after the defensive move is known, before either body advances.
    void commit(Duel.Fighter self, Duel.Fighter enemy, int tick, boolean escaping) {
        Order override = replayAttack;
        replayAttack = null;
        if (!self.canStart()) return;
        if (defense != null && tick < defense.counterUntil) {
            order = Order.COUNTER;
        } else if (hammer != null && hammer.savingSwing(self)) {
            order = Order.SAVE_SWING;
        } else if (hammer != null && hammer.waitForContact && self.energy() < Duel.MAX_EU) {
            order = Order.REPOSITION;
        } else if (self.energy() < Duel.MAX_EU) {
            order = Order.BASIC;
        } else if (escaping || body.dodge > 0 || body.guard > 0 || body.cruise != null && body.hydraulicPhase > 0) {
            order = Order.FINISH_DEFENSE;
        } else if (override == Order.SPECIAL || override == Order.BASIC && inBasicRange(self, enemy)) {
            order = override;
        } else if (expectMallet) {
            order = Order.LETHAL;
        } else if (canFinish(self, enemy, tick)) {
            // A short attack can end a duel before the long wind-up would finish.
            order = Order.FINISH;
        } else {
            order = opening(self, enemy, tick);
        }
        if (order == Order.BASIC || order == Order.FINISH || order == Order.SPECIAL) {
            self.beginAttack(tick, order == Order.SPECIAL);
        } else self.waitForOpening();
    }

    private boolean canFinish(Duel.Fighter self, Duel.Fighter enemy, int tick) {
        if (!inBasicRange(self, enemy)) return false;
        if (hammer == null && enemy.kind != Machine.HAMMER) {
            return enemy.hp <= kit.power * 0.45;
        }
        int preparation = kit.preparation(self.kit.boost, self.kit.stacks);
        int delay = preparation + DefensePlan.flight(kit);
        int impact = tick + delay;
        if (impact > Duel.LIMIT) return false;
        boolean hammerLocked = laser != null && rival.charging(avoidance.reaction);
        if (hammerLocked && rival.windup - 1 < preparation) return false;
        double power = kit.power * (hammer != null ? 0.70 : 0.80);
        if (hammer != null && body.ricochet) {
            power = Ricochet.HAMMER_POWER;
        } else if (hammer != null && self.hp <= Rework.amount(Loadout.LASER.power, self.kind.armor, impact, true)) {
            double drift = rival.vx * body.faceX + rival.vz * body.faceZ;
            power = kit.power * Math.max(0.70, Math.min(1.32, 1.0 - 1.24 * drift));
        }
        if (hammer != null && self.kit.stacks > 0) power += 13;
        if (body.ricochet && hammer != null) power = self.kit.clash.counterPower(power, tick + preparation);
        int estimate = self.kit.strikeAmount(kit, power * 0.90, enemy.kind.armor, impact, true);
        if (body.ricochet && hammer != null) estimate = enemy.kit.clash.shieldDamage(estimate, impact);
        // Guard cannot start before the end of the opposing wind-up. On the release
        // tick both sides steer before firing, so that tick is still locked.
        if (!body.ricochet && laser != null && (!hammerLocked || rival.windup - 1 < delay || rival.guard > delay + 1)) {
            estimate = enemy.kit.guardDamage(AttackShape.BEAM, estimate);
        }
        return enemy.hp <= estimate;
    }

    boolean inBasicRange(Duel.Fighter self, Duel.Fighter enemy) {
        double reach = self.kit.basicReach() + self.kind.bodyRadius + enemy.kind.bodyRadius + 0.55;
        return square(body.x - enemy.motion.x, body.z - enemy.motion.z) <= reach * reach;
    }

    private Order opening(Duel.Fighter self, Duel.Fighter enemy, int tick) {
        if (hammer != null && hammer.late()) return Order.TOO_LATE;
        for (int i = 0; i < enemy.shots.size(); i++) {
            Projectile shot = enemy.shots.get(i);
            if (shot.finished >= 0 || shot.fired >= tick) continue;
            if (shot.shape.locked()) return Order.LOCKED_ATTACK;
            if (shot.part == 0 && self.kit.threatenedByBasic(enemy.kind, shot, tick, rival.stacks)) return Order.LETHAL;
        }
        if (enemy.kind == Machine.HAMMER && rival.charging(avoidance.reaction)) return Order.LOCKED_ATTACK;
        if (hammer != null || enemy.kind == Machine.HAMMER) {
            if (tick + kit.windup > Duel.LIMIT) {
                int delay = DefensePlan.basicTime(kit);
                return tick + delay <= Duel.LIMIT && inBasicRange(self, enemy) ? Order.BASIC : Order.TOO_LATE;
            }
            if (laser != null && lastPulseCanLead(self, enemy, tick)) return Order.BASIC;
        }
        if (body.cruise != null && laser != null) return body.cruise.laserOpening(tick);
        // A fixed course has no dash, withdrawal or repositioning window to wait for.
        if (!body.ricochet && laser != null && enemy.kind.kit.melee()) return laser.opening(self, enemy, tick);
        return Order.SPECIAL;
    }

    // On the final attack cycle a pulse can win on remaining health while
    // the hammer recovers, keeping the drive free for the last exchange.
    private boolean lastPulseCanLead(Duel.Fighter self, Duel.Fighter enemy, int tick) {
        int delay = DefensePlan.basicTime(kit);
        if (tick + delay + (body.ricochet ? self.kit.basicInterval() : kit.interval) <= Duel.LIMIT || rival.recovery <= delay
                || rival.guard > delay + 1 || !inBasicRange(self, enemy)) return false;
        int pulse = self.kit.strikeAmount(kit, kit.power * 0.8 * 0.9, enemy.kind.armor, tick + delay, true);
        long deficit = (long) enemy.hp * self.kind.health - (long) self.hp * enemy.kind.health;
        return deficit >= 0 && deficit < (long) pulse * self.kind.health;
    }

    // Commit to a course in arena coordinates. A turn of the rival must not drag us back to the rim.
    private void bypass(double distance, double cross) {
        int sign = body.x * body.faceX + body.z * body.faceZ > 0 ? flank : -flank;
        if (Math.abs(cross) > 2.4) sign = cross < 0 ? 1 : -1;
        double inward = 0.49 + 0.35 * roll();
        double tangent = sign * Math.sqrt(1 - inward * inward);
        exitX = (-body.x * inward - body.z * tangent) / distance;
        exitZ = (-body.z * inward + body.x * tangent) / distance;
        escape = 20 + (int) (roll() * 13);
        circleDelay = escape + 18 + (int) (roll() * 27);
    }

    private static Projectile active(Duel.Fighter self, AttackShape shape, int tick) {
        for (int i = self.shots.size() - 1; i >= 0; i--) {
            Projectile p = self.shots.get(i);
            if (p.shape == shape && !p.intercepted && tick <= p.fired + p.duration) return p;
        }
        return null;
    }
}
