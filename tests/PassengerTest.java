package one.ndash;

import static one.ndash.NDashSettingsTest.require;

final class PassengerTest {
    public static void main(String[] args) throws Exception {
        GearFeedback g = new GearFeedback();
        require(g.passengerStatus( 100).equals("No private capture running") && !g.active() && g.text()==null,"idle never opts in");
        AdvancedLog a=AdvancedLogTest.start(g,"other",100);
        a.mode(100,6);
        require(g.passengerStatus( 101).contains("0 mode events"),"no preconsent event");
        a.mode(111,13); a.mode(200,1); a.mode(205,6); a.mode(207,2); a.mode(225,15);
        a.mode(218,4);
        String active=g.passengerStatus( 1300);
        require(active.startsWith("Advanced  ·  00:01") && active.contains("5 mode events"),"active status and count");
        require(active.contains("00:00.125  ·  Unknown (15)") && active.indexOf("Unknown")<active.indexOf("Eco")
                && active.indexOf("Eco")<active.indexOf("00:00.105  ·  N") && active.contains("Sport")
                && !active.contains("Custom"),"only latest four accepted events, newest first");
        require(g.passengerStatus(1300).equals(active) && g.active() && g.text()==null,"reading doesn't finish or change recording");
        g.stop(1420, GearFeedback.End.USER);
        require(g.text().contains("\nmode,11,13,CUSTOM_2\n") && g.text().contains("\nmode_events=5\n"),"full recording unchanged");
        require(g.passengerStatus( 1450).equals("Private report ready  ·  Review when parked"),"no stored event access");
        g.discard(); g.restore("NDash Advanced Log v2\nprivate-note\n");
        require(!g.passengerStatus(1451).contains("private-note"),"no private contents");
        g.discard(); AdvancedLogTest.start(g,"other",1500);
        require(!g.passengerStatus(1800).contains("Sport"),"latest events do not cross sessions");
        g.discard(); g.start(GearFeedback.Transmission.DCT,"x","y",2000);
        require(g.passengerStatus(4000).startsWith("Gear  ·  00:02"),"gear has its own clock");
        g.discard(); g.startOctane(OctaneEvidence.Phase.UNMARKED, OctaneEvidence.DriveModeNote.values()[0],
                OctaneEvidence.CalibrationNote.UNKNOWN,"x","y",5000);
        require(g.passengerStatus(8500).startsWith("Octane test  ·  00:03"),"octane clock");
        g.discard(); g.startManualTest("x","y",9000,56);
        require(g.passengerStatus(10000).startsWith("6MT  ·  00:01"),"manual clock");
        g.discard();require(!g.active() && !g.passengerStatus(11000).contains("6MT"),"no residual capture");
        System.out.println("PASS: passenger activity is read-only, bounded and session-specific; private reports stay private.");
    }
}
