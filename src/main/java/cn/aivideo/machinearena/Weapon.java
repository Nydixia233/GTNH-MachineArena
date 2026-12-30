package cn.aivideo.machinearena;

import java.util.Locale;

/** Shared by the combat trajectory, HUD glyph, shot effects and client sound cues.
 * Sound names are identifiers from the running game. No client classes are loaded here. */
public enum Weapon {
    HAMMER(0.89, 0.78f, "dig.stone", "random.anvil_land", 0.72f, "random.explode", 0.18f, 0.63f),
    FROST(2.29, 0.96f, "step.snow", "dig.glass", 0.88f, "random.fizz", 0.23f, 1.26f),
    BLADE(1.87, 1.14f, "mob.sheep.shear", "mob.sheep.shear", 0.76f, "random.anvil_use", 0.11f, 1.26f),
    ARC(2.72, 1.32f, "random.fizz", "fireworks.blast", 0.78f, "random.fizz", 0.21f, 0.67f),
    VORTEX(1.60, 0.85f, "game.neutral.swim", "game.neutral.swim.splash", 0.77f, "liquid.lavapop", 0.23f, 0.64f),
    DISC(2.41, 1.30f, "dig.stone", "random.anvil_use", 1.44f, "tile.piston.out", 0.25f, 1.12f),
    WIRE(1.25, 1.20f, "random.bowhit", "random.successful_hit", 0.91f, "tile.piston.in", 0.17f, 1.55f),
    LASER(1.92, 1.55f, "random.fizz", "fireworks.largeBlast", 1.28f, "random.orb", 0.18f, 1.78f);

    public final double height;
    public final String strike, impact, echo;
    public final String chargeSound, fireSound;
    public final String driveSound, motionSound, contactSound, heavySound;
    public final float launchPitch, impactPitch, echoVolume, echoPitch;

    Weapon(double height, float launchPitch, String strike, String impact, float impactPitch,
           String echo, float echoVolume, float echoPitch) {
        this.height = height;
        String prefix = "machinearena:" + name().toLowerCase(Locale.ROOT);
        chargeSound = prefix + ".charge";
        fireSound = prefix + ".fire";
        driveSound = prefix + ".drive";
        motionSound = prefix + ".move";
        contactSound = prefix + ".hit";
        heavySound = prefix + ".impact";
        this.launchPitch = launchPitch;
        this.strike = strike;
        this.impact = impact;
        this.impactPitch = impactPitch;
        this.echo = echo;
        this.echoVolume = echoVolume;
        this.echoPitch = echoPitch;
    }
}
