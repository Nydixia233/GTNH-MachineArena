package cn.aivideo.machinearena;

public final class LabChecks {
    static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }

    public static void main(String[] args) {
        for (Machine m : Machine.ROSTER) {
            ArenaLab lab = ArenaLab.open(new String[]{"lab","new",m.key,"arc","467"});
            lab.advance();
            check(lab.duel.tick == -60);
            lab.command("lab", "step");
            check(lab.duel.tick == -59);
            lab.command("lab","until","200","32");
            for (int i=0; i<10; i++) lab.advance();
            Duel expected = lab.command("lab","seek","200").duel;
            check(lab.duel.tick == 200 && expected.left.hp == lab.duel.left.hp
                && expected.left.motion.x == lab.duel.left.motion.x && expected.right.motion.z == lab.duel.right.motion.z);
            lab = lab.command("lab","place","-13","0","13","0");
            check(lab.duel.left.motion.x == -13 && lab.duel.right.motion.x == 13);
            lab = lab.command("lab","seek","0");
            lab.command("lab","charge","g","100");
            lab.command("lab","hp","b","500");
            check(lab.duel.right.hp == 500 && lab.duel.left.energy() == 100);
            lab.command("lab","skill","g","off");
            lab.duel.left.beginAttack(0,true);
            check(lab.duel.left.casting == Duel.NORMAL);
            lab.command("lab","skill","g","on");
            lab.command("lab","cast","g");
            check(lab.duel.left.casting == Duel.SPECIAL);
            lab = lab.command("lab","restart");
            check(lab.duel.right.hp == Machine.ARC.health && lab.duel.tick == -60);
        }
        System.out.println("lab controls passed " + Machine.ROSTER.length);
    }
}
