package cn.aivideo.machinearena;

/** Compile against the contour preview only. Check both vertical contact levels per tick. */
public final class ContourAudit {
    public static void main(String[] args) {
        BalanceAudit.audit(args, (a, b) -> {
            if (a.path == null || b.path == null) return BalanceAudit.roundClearance(a, b);
            Movement hammer = a.kind == Machine.HAMMER ? a : b;
            return hammer.height < Ricochet.PLINTH ? Ricochet.BASE : Ricochet.UPPER;
        });
    }
}
