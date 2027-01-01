package cn.aivideo.machinearena;

/** Two alternating watcher entries keep a newer write from replacing the preceding pose in transit. */
final class FrameWindow {
    private int consumed = -1;

    static String packet(int serial, String pair) {
        return serial + "#" + pair;
    }

    private static int serial(String packet) {
        if (packet.isEmpty()) return -1;
        return Integer.parseInt(packet.substring(0, packet.indexOf('#')));
    }

    // Consume a contiguous pair in order. A spectator joining midway starts at the latest frame.
    // Once the report is on screen, drain any outstanding delay before the entities despawn.
    String next(String even, String odd, boolean ending) {
        if (odd.isEmpty() && even.indexOf('#') < 0) return even.isEmpty() ? null : even;
        int a = serial(even);
        int b = serial(odd);
        int latest = Math.max(a, b);
        if (latest <= consumed) return null;
        int older = Math.min(a, b);
        consumed = !ending && older == consumed + 1 ? older : latest;
        String packet = consumed == a ? even : odd;
        return packet.substring(packet.indexOf('#') + 1);
    }
}
