import com.demerstech.openfit.protocol.ZoneController;

public class ZoneTest {
    static int fails = 0;
    static void check(String name, boolean ok) {
        System.out.println((ok ? "PASS " : "FAIL ") + name);
        if (!ok) fails++;
    }
    public static void main(String[] args) {
        check("age 24", ZoneController.ageFromBirthYear(2002, 2026) == 24);
        check("max hr 196", ZoneController.maxHr(2002, 2026, 0) == 196);
        check("override", ZoneController.maxHr(2002, 2026, 180) == 180);
        int max = 196;
        check("z1", ZoneController.zoneForHr(100, max) == 1);
        check("z2", ZoneController.zoneForHr(125, max) == 2);
        check("z3", ZoneController.zoneForHr(145, max) == 3);
        check("z4", ZoneController.zoneForHr(165, max) == 4);
        check("z5", ZoneController.zoneForHr(185, max) == 5);
        check("no hr zone 0", ZoneController.zoneForHr(0, max) == 0);

        ZoneController z = new ZoneController();
        z.targetZone = 3;
        int next = z.maybeAdjust(20, 110, max, 5, 24);
        check("below zone increases", next == 6);
        int again = z.maybeAdjust(30, 110, max, 6, 24);
        check("no adjust within 20s", again == -1);
        int later = z.maybeAdjust(40, 110, max, 6, 24);
        check("adjust after 20s", later == 7);

        ZoneController hi = new ZoneController();
        hi.targetZone = 2;
        int down = hi.maybeAdjust(20, 180, max, 8, 24);
        check("above zone decreases", down == 7);

        ZoneController hold = new ZoneController();
        hold.targetZone = 2;
        check("in zone holds", hold.maybeAdjust(20, 125, max, 8, 24) == -1);
        check("no hr holds", hold.maybeAdjust(40, 0, max, 8, 24) == -1);

        ZoneController cap = new ZoneController();
        cap.targetZone = 4;
        check("never exceeds 24", cap.maybeAdjust(20, 100, max, 24, 30) == -1);
        ZoneController floor = new ZoneController();
        floor.targetZone = 2;
        check("never below 1", floor.maybeAdjust(20, 190, max, 1, 24) == -1);

        System.out.println(fails == 0 ? "ALL ZONE TESTS PASSED" : ("ZONE FAILURES " + fails));
        if (fails != 0) System.exit(1);
    }
}
