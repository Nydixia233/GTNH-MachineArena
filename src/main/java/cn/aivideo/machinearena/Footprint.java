package cn.aivideo.machinearena;

/** The rotating casing used by both collision tests and short-horizon steering predictions. */
class Footprint {
    final Machine kind;
    MachineHull.Strip[] strips;
    double x, z, faceX, faceZ;

    Footprint(Machine kind) {
        this.kind = kind;
        strips = kind.hull.strips;
    }
}
