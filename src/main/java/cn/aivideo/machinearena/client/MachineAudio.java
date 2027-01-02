package cn.aivideo.machinearena.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.MovingSound;
import net.minecraft.client.audio.SoundCategory;
import net.minecraft.client.audio.SoundHandler;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.ResourceLocation;

import cn.aivideo.machinearena.AttackShape;
import cn.aivideo.machinearena.Clash;
import cn.aivideo.machinearena.CombatEvent;
import cn.aivideo.machinearena.Duel;
import cn.aivideo.machinearena.MachineEntity;
import cn.aivideo.machinearena.Projectile;
import cn.aivideo.machinearena.Weapon;

import static cn.aivideo.machinearena.MachineEntity.*;

/** One mix per viewed match. Channels originate on the machine or on the struck casing. */
final class MachineAudio {
    private final Minecraft mc;
    private final Random variation = new Random();
    private final List<Voice> voices = new ArrayList<>();
    private final Channel gold = new Channel(), blue = new Channel();
    private int previous, now, duckUntil = -1;
    private boolean watching;
    private ArenaCamera camera;
    private int mixTick;

    MachineAudio(Minecraft mc) {
        this.mc = mc;
    }

    void stop() {
        for (Voice voice : voices) voice.stop();
        voices.clear();
        gold.reset();
        blue.reset();
        duckUntil = -1;
        camera = null;
    }

    void tick(MachineEntity left, MachineEntity right, int last, boolean viewing, ArenaCamera view) {
        if ((!viewing && mc.thePlayer.getDistanceSqToEntity(left) > 400
                && mc.thePlayer.getDistanceSqToEntity(right) > 400)
                || mc.gameSettings.getSoundLevel(SoundCategory.MASTER) == 0
                || mc.gameSettings.getSoundLevel(SoundCategory.BLOCKS) == 0) {
            if (!voices.isEmpty()) stop();
            return;
        }
        watching = viewing;
        camera = view;
        mixTick++;
        previous = last;
        now = left.value(TIME);
        SoundHandler handler = mc.getSoundHandler();
        voices.removeIf(v -> v.expired(handler));
        if (left.value(CAST) == Duel.SPECIAL || right.value(CAST) == Duel.SPECIAL) duckUntil = now + 5;
        if (left.value(SLOW_FRAME) >= 0) duckUntil = now + 4;
        if (reached(Duel.OVERCLOCK + 1)) cue(left, "case.boost", 0.41f);
        gold.update(left, right);
        blue.update(right, left);
    }

    private boolean reached(int event) {
        return previous < event && event <= now && now - event <= 2;
    }

    private float pitch(float base, float spread) {
        return base + spread * (variation.nextFloat() - 0.5f);
    }

    private Voice play(MachineEntity source, String sound, float gain, float pitch, boolean loop) {
        Voice v = new Voice(source, sound, gain, pitch, loop);
        voices.add(v);
        mc.getSoundHandler().playSound(v);
        return v;
    }

    private void cue(MachineEntity source, String key, float gain) {
        play(source, "machinearena:" + key, gain, pitch(1, 0.09f), false);
    }

    private final class Channel {
        private Voice drive, charge;
        private int guard, dash, lastMetal, lastField;
        private Clash.Cue reaction;

        void reset() {
            drive = charge = null;
            guard = dash = 0;
            reaction = Clash.Cue.NONE;
            lastMetal = lastField = -100;
        }

        void update(MachineEntity actor, MachineEntity target) {
            Weapon weapon = actor.kind().weapon;
            for (CombatEvent event : actor.events()) {
                if (reached(event.tick)) action(actor, event.type);
                if (event.type == CombatEvent.Type.SIDECUT && reached(event.tick + 2)) cue(actor, "blade.move", 0.40f);
            }
            int end = actor.value(FINISH);
            if (end >= 0) {
                if (drive != null) drive.stop();
                if (charge != null) charge.stop();
                if (actor.destroyed()) {
                    if (reached(end + 1)) failure(actor);
                    if (reached(end + BattleEffects.BREAK_TICK)) cue(actor, "rupture", 0.81f);
                    if (reached(end + 12)) cue(actor, "case.spill", 0.44f);
                }
                if (now > end) return;
            } else if (now >= -23 && (drive == null || drive.expired(mc.getSoundHandler()))) {
                drive = play(actor, weapon.driveSound, 0.07f, 1, true);
            }
            if (now < 0) return;
            if (reached(actor.value(CAST_START))) {
                String sound = weapon == Weapon.LASER ? "machinearena:laser.focus" : weapon.chargeSound;
                charge = play(actor, sound, 0.50f, 1, false);
            }
            if (reached(actor.value(INTERRUPT))) {
                if (charge != null) charge.stop();
                cue(actor, "case.break", 0.48f);
            }
            if (actor.lastGraze() >= 0 && reached(actor.lastGraze())) cue(actor, "graze", 0.42f);
            if (actor.guard() > guard && !actor.hasEvent(CombatEvent.Type.LOCK, 2)) {
                cue(actor, weapon == Weapon.ARC ? "case.shield" : "case.brace", 0.41f);
            }
            if (actor.dodge() > dash) cue(actor, "case.dash", 0.28f);
            guard = actor.guard();
            dash = actor.dodge();
            if (actor.boost() > 0 && reached(actor.value(CAST_START) + actor.kind().kit.windup)) {
                play(actor, "machinearena:blade.engage", 0.67f, 1, false);
            }
            if (reaction != actor.reaction()) {
                reaction = actor.reaction();
                switch (reaction) {
                    case PRISM: cue(actor, "case.shield", 0.33f); break;
                    case BRACE: cue(actor, "case.brace", 0.32f); break;
                    case MISS: cue(actor, "case.miss", 0.41f); break;
                    default: break;
                }
            }
            strike(actor, target, weapon);
            if (reached(actor.value(HIT))) contact(actor);
        }

        private void failure(MachineEntity actor) {
            if (actor.rules() != cn.aivideo.machinearena.Rules.REWORK) return;
            switch (actor.kind()) {
                case HAMMER: cue(actor, "case.heavy", 0.54f); break;
                case LASER: cue(actor, "case.glass", 0.53f); break;
                case CUTTER: play(actor, "machinearena:blade.hit", 0.47f, 0.64f, false); break;
                case ARC: cue(actor, "arc.hit", 0.54f); break;
                case MIXER: play(actor, "machinearena:vortex.hit", 0.53f, 0.72f, false); break;
                case CRYO: play(actor, "machinearena:frost.hit", 0.51f, 1.24f, false); break;
                case WIRE: play(actor, "machinearena:wire.move", 0.43f, 0.71f, false); break;
                case CENTRIFUGE: play(actor, "machinearena:case.brace", 0.55f, 0.68f, false); break;
            }
        }

        private void action(MachineEntity actor, CombatEvent.Type action) {
            switch (action) {
                case BRACE: case REFRACT: cue(actor, "case.block", 0.44f); break;
                case GLIDE: case CALIBRATE: case RUSH:
                case SIDECUT: cue(actor, "case.dash", 0.54f); break;
                case SHIELD: cue(actor, "case.shield", 0.50f); break;
                case DISCHARGE: cue(actor, "arc.hit", 0.74f); break;
                case BRITTLE: case VENT: cue(actor, "frost.hit", 0.42f); break;
                case FRACTURE: cue(actor, "case.glass", 0.65f); break;
                case CAPACITOR: cue(actor, "case.boost", 0.28f); break;
                case RETURN_FIRE: cue(actor, "arc.hit", 0.47f); break;
                case INSULATE: cue(actor, "case.shield", 0.51f); break;
                case RESIST: cue(actor, "case.heavy", 0.59f); break;
                case LOCK: play(actor, "machinearena:case.brace", 0.45f, 0.72f, false); break;
                case ABSORB: cue(actor, "case.heavy", 0.39f); break;
                case ARMOR: play(actor, "machinearena:frost.hit", 0.54f, 0.68f, false); break;
                case SHATTER: cue(actor, "case.glass", 0.56f); break;
                case REEL:
                    cue(actor, "case.break", 0.42f);
                    play(actor, "machinearena:wire.move", 0.57f, 1.39f, false);
                    break;
                case RECALL: cue(actor, "case.brace", 0.30f); break;
                case SNARE: cue(actor, "case.block", 0.74f); break;
                case ESCAPE: cue(actor, "case.break", 0.78f); break;
                case FRAY: play(actor, "machinearena:disc.hit", 0.53f, 1.53f, false); break;
                case SEVER:
                    play(actor, "machinearena:case.break", 0.73f, 1.29f, false);
                    cue(actor, "case.glass", 0.37f);
                    break;
                case INTERCEPT:
                    play(actor, "machinearena:case.block", 0.62f, 1.29f, false);
                    cue(actor, "disc.hit", 0.43f);
                    break;
            }
        }

        private void contact(MachineEntity actor) {
            boolean blocked = actor.guard() > 0;
            boolean heavy = actor.value(DAMAGE) >= 42;
            if (!heavy && now - lastMetal < (blocked ? 6 : 10)) return;
            lastMetal = now;
            if (blocked) cue(actor, "case.block", heavy ? 0.46f : 0.27f);
            Weapon weapon = actor.kind().weapon;
            String shell = weapon == Weapon.FROST || weapon == Weapon.LASER ? "case.glass"
                : actor.kind().height >= 7 ? "case.heavy" : "case.light";
            float gain = heavy ? 0.33f : actor.value(DAMAGE) >= 14 ? 0.18f : 0.10f;
            cue(actor, shell, gain * (duckUntil >= now && !heavy ? 0.53f : 1));
        }

        private void strike(MachineEntity actor, MachineEntity target, Weapon weapon) {
            float accent = 0, contact = 0, rate = 1;
            boolean field = false, volley = false, dock = false;
            float normal = now <= duckUntil ? 0.50f : 1;
            // Several discs or samples can arrive together, particularly on a three-step film frame.
            for (Projectile shot : actor.shots()) {
                AttackShape shape = shot.shape;
                if (shape == AttackShape.DISC_BACK && reached(shot.fired + (int) shot.duration)) dock = true;
                if (shot.focused() && reached(shot.fired)) cue(actor, "laser.focus", 0.24f * normal);
                if (reached(shot.fired + (shot.focused() ? Clash.LEAD : 0))) {
                    if (shape == AttackShape.DISC_BACK) {
                        if (shot.variant == 0 && !shot.intercepted) cue(actor, "disc.recall", 0.23f * normal);
                    } else if (shot.part <= 0) {
                        play(actor, weapon.motionSound, 0.29f * normal, pitch(1, 0.16f), false);
                    } else if (shape == AttackShape.DISC_OUT && shot.variant == 0 || shape == AttackShape.CROSS) {
                        play(actor, weapon.fireSound, 0.52f, 0.88f, false);
                    } else if (shape.field() && shape != AttackShape.ELECTRIC) {
                        play(actor, weapon.fireSound, 0.28f, 0.86f, false);
                    }
                }
                if (shot.finished >= 0 && reached(shot.finished) && (shape.locked() || shape == AttackShape.CROSS)) {
                    if (shot.hit) {
                        accent = 0.82f;
                        if (shape == AttackShape.STORM) {
                            rate = 1.21f - 0.12f * shot.part;
                            if (shot.part < 3) accent *= 0.77f;
                        }
                    } else {
                        cue(actor, "case.miss", 0.38f);
                    }
                }
                if (shot.contactTick < 0 || !reached(shot.contactTick)) continue;
                if (shape.field() && shape != AttackShape.ELECTRIC && lastField != shot.fired
                        && !(shape == AttackShape.VORTEX && actor.hasEvent(CombatEvent.Type.LOCK, 16))) {
                    field = true;
                    lastField = shot.fired;
                    accent = 0.66f;
                }
                if (shape.disc() && shot.part > 0) volley = true;
                float gain = shape.period > 0 ? 0.16f : shape == AttackShape.ECHO ? 0.23f : 0.32f;
                contact = Math.max(contact, gain);
            }
            if (dock) play(actor, "machinearena:case.brace", 0.23f * normal, 1.40f, false);
            if (volley && actor.value(SLOW_FRAME) == 0) accent = 0.66f;
            if (accent > 0) {
                play(field && weapon == Weapon.VORTEX ? actor : target, weapon.heavySound, accent, rate, false);
            } else if (contact > 0) {
                boolean proc = reached(actor.value(PASSIVE));
                play(target, weapon.contactSound, contact * (proc ? 1.24f : normal), pitch(proc ? 1.09f : 1, 0.13f), false);
            }
        }
    }

    private final class Voice extends MovingSound {
        private final MachineEntity source;
        private final int started = mixTick;
        private int age;

        Voice(MachineEntity source, String name, float gain, float pitch, boolean loop) {
            super(new ResourceLocation(name));
            this.source = source;
            volume = gain;
            field_147663_c = pitch;
            repeat = loop;
            locate();
        }

        // An unloaded resource never receives update(). Allow vanilla's initial 20 ticks
        // before retrying the loop after a sound system reload.
        boolean expired(SoundHandler handler) {
            return donePlaying || mixTick - started > 20 && !handler.isSoundPlaying(this);
        }

        void stop() {
            if (donePlaying) return;
            donePlaying = true;
            repeat = false;
            mc.getSoundHandler().stopSound(this);
        }

        @Override
        public void update() {
            if (donePlaying) return;
            if (source.isDead || source.worldObj != mc.theWorld || mc.thePlayer == null) {
                donePlaying = true;
                repeat = false;
                return;
            }
            age++;
            if (repeat) {
                float speed = (float) Math.min(1, Math.hypot(source.posX - source.lastTickPosX,
                    source.posZ - source.lastTickPosZ) / source.kind().speed);
                boolean active = source.boost() > 0 || source.dodge() > 0 || source.value(CAST) == Duel.SPECIAL;
                float gain = 0.058f + 0.037f * speed + (active ? 0.034f : 0);
                if (source.value(STUN) > 0 || now <= duckUntil) gain *= 0.42f;
                float pitch = 0.80f + 0.19f * speed + (active ? 0.21f : 0);
                if (source.hasEvent(CombatEvent.Type.LOCK, 16)) pitch *= 0.63f;
                if (source.hasEvent(CombatEvent.Type.REEL, 10)) pitch *= 1.24f;
                if (source.value(HP) * 10 <= source.kind().health) {
                    double fault = Mechanism.fault(source, source.value(TIME));
                    pitch *= 1 - 0.24 * fault;
                    gain *= 1 - 0.56 * fault;
                }
                field_147663_c += (pitch - field_147663_c) * 0.19f;
                volume += (gain - volume) * 0.31f;
            }
            locate();
        }

        private void locate() {
            if (!watching) {
                xPosF = (float) source.posX;
                yPosF = (float) (source.posY + source.kind().height * 0.42);
                zPosF = (float) source.posZ;
                return;
            }
            EntityPlayer player = mc.thePlayer;
            double heading = Math.toRadians(camera == null ? player.rotationYaw : camera.rotationYaw);
            double dx = source.posX - (camera == null ? player.posX : camera.posX);
            double dz = source.posZ - (camera == null ? player.posZ : camera.posZ);
            double right = -dx * Math.cos(heading) - dz * Math.sin(heading);
            double pan = 0.61 * Math.tanh(right / 7);
            // Vanilla still listens at the player during a broadcast. Rotate the screen's
            // horizontal offset into the listener's frame and keep a constant attenuation.
            double yaw = Math.toRadians(player.rotationYaw), pitch = Math.toRadians(player.rotationPitch);
            double ahead = Math.sqrt(1 - pan * pan);
            double planar = ahead * Math.cos(pitch);
            xPosF = (float) (player.posX - 2.4 * (planar * Math.sin(yaw) + pan * Math.cos(yaw)));
            zPosF = (float) (player.posZ + 2.4 * (planar * Math.cos(yaw) - pan * Math.sin(yaw)));
            yPosF = (float) (player.posY - 2.4 * ahead * Math.sin(pitch));
        }
    }
}
