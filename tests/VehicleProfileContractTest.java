package one.ndash;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;

/** Optional metadata cannot replace V9 evidence or the independently qualified consent rule. */
public final class VehicleProfileContractTest {
    private static void require(boolean accepted,String msg) { if (!accepted) throw new AssertionError(msg); }
    public static void main(String[] args) throws Exception {
        File dir = new File(args[0]);
        GearFeedback f = new GearFeedback();
        f.startAdvanced(OctaneEvidence.Phase.UNMARKED, OctaneEvidence.DriveModeNote.UNKNOWN, OctaneEvidence.CalibrationNote.UNKNOWN,
                "diag_fixture", "fixture.profile", 1000, "one.ndash", 2, GearFeedback.Transmission.UNSPECIFIED,
                new UnifiedEvidence.Device("fixture", "fixture_local", "4.4.2", 19));
        f.stop(1800, GearFeedback.End.USER);
        String v9=f.text();
        ListenerEvidence.Snapshot survey=new ListenerEvidence(1000).seal(1800);
        String old=DiagReport.finish(v9,survey,"issue");
        require(DiagReport.complete(old) && !DiagReport.manual(old),"legacy-style V10 positive control rejected");
        Class<?> type;
        try { type=Class.forName("one.ndash.VehicleProfile"); }
        catch (ClassNotFoundException absent) { throw new AssertionError("Optional owner-reported vehicle profile is missing",absent); }
        Constructor<?> build=type.getDeclaredConstructor(String.class,String.class,String.class,String.class,String.class); build.setAccessible(true);
        Method finish=DiagReport.class.getDeclaredMethod("finish",String.class,ListenerEvidence.Snapshot.class,String.class,type); finish.setAccessible(true);
        Method read=DiagReport.class.getDeclaredMethod("vehicleProfile",String.class); read.setAccessible(true);
        Method block=type.getDeclaredMethod("reportBlock"); block.setAccessible(true);
        Method decode=type.getDeclaredMethod("fromReportBlock",String.class); decode.setAccessible(true);
        Object blank=build.newInstance("","","","","");
        Object chosen=build.newInstance("2021"," Hyundai ","Veloster N","dct","2.0T");
        String annotated=(String)finish.invoke(null,v9,survey,"issue",chosen);
        String empty=(String)finish.invoke(null,v9,survey,"issue",blank);
        require(empty.equals(old),"skipping changed the report bytes");
        require(DiagReport.complete(annotated) && DiagReport.v9Core(annotated).equals(v9),"optional metadata changed the V9 evidence");
        require(!DiagReport.manual(annotated),"owner metadata changed the Park rule");
        require(AdvancedLog.summary(annotated).contains("Vehicle (owner-reported): 2021 Hyundai Veloster N")
                && !AdvancedLog.summary(empty).contains("owner-reported"),"review must show only the captured vehicle details");
        String expected="# Owner-reported vehicle details\nowner_vehicle_year=2021\nowner_vehicle_make=Hyundai\nowner_vehicle_model=Veloster N\nowner_vehicle_transmission=dct\nowner_vehicle_engine=2.0T\n";
        require(block.invoke(chosen).equals(expected)&&annotated.endsWith(expected+DiagReport.FOOT),"optional profile block missing or misplaced");
        require(block.invoke(read.invoke(null,annotated)).equals(expected) && block.invoke(read.invoke(null,old)).equals(""),"report review did not recover the captured profile or distinguish a skip");
        require(block.invoke(decode.invoke(null,expected)).equals(expected),"V10 owner details roundtrip changed fields");
        require(block.invoke(decode.invoke(null,"")).equals(""),"an absent owner block did not reopen as empty");
        Object partial=build.newInstance("","","Kona N","manual","");
        String partialReport=(String)finish.invoke(null,v9,survey,"issue",partial);
        require(DiagReport.complete(partialReport) && !DiagReport.manual(partialReport),"partially entered profile or manual description changed the capture rule");
        Object french=build.newInstance("","Citroën","C4 Électrique","other","");
        require(DiagReport.complete((String)finish.invoke(null,v9,survey,"issue",french)),"legitimate accented name refused");
        for (String[] wrong : new String[][] {{"021","Hyundai","Kona N","dct",""}, {"2021","Hyundai","Veloster\nN","dct",""},
                {"2021","Hyundai","Veloster N","park",""}, {"2021","Hyundai","Veloster N","dct","KMHT36AH1MU000123"},
                {"2021","Hyundai","Veloster N","dct","1.0=header"}, {"2021","Hyundai","012345678901234567890123456789012345678901234567890123456789","dct",""}}) {
            try { build.newInstance((Object[])wrong);throw new AssertionError("invalid owner metadata entered the report"); }
            catch (InvocationTargetException refused) { require(refused.getCause() instanceof IllegalArgumentException,"unexpected validation failure"); }
        }
        for (String bad : new String[]{annotated.replace("owner_vehicle_make=Hyundai\n",""),
                annotated.replace("owner_vehicle_year=2021\n", "owner_vehicle_year=2021\nowner_vehicle_year=2020\n"),
                annotated.replace("owner_vehicle_year=2021\n", "owner_vehicle_year=vendor\n"),
                annotated.replace("owner_vehicle_engine=2.0T\n", "owner_vehicle_engine=2.0T\ndiag_event,hscan,200,factoryRound,,\n"),
                old.replace(DiagReport.FOOT, "\n" + expected + DiagReport.FOOT),
                annotated.replace(DiagReport.FOOT, expected+DiagReport.FOOT),
                old.replace("# V10 passive signal observations",expected+"# V10 passive signal observations")}) {
            require(!DiagReport.complete(bad),"truncated, duplicated, misplaced or injected owner metadata accepted");
        }
        GearReportStore store=new GearReportStore(dir);
        store.save(old);
        byte[] legacy=Files.readAllBytes(new File(dir,"volunteer-gear-report.txt").toPath());
        require(store.load().equals(old),"saved V10 report without details did not reopen");
        try { store.save(annotated);throw new AssertionError("new profile rewrote a reviewed capture"); }
        catch(IOException occupied) {require(Arrays.equals(legacy,Files.readAllBytes(new File(dir,"volunteer-gear-report.txt").toPath())),"existing report changed");}
        store.discard();store.save(annotated);
        require(Arrays.equals(annotated.getBytes(StandardCharsets.UTF_8),Files.readAllBytes(new File(dir,"volunteer-gear-report.txt").toPath())),"captured metadata was not stored exactly");
        require(store.load().equals(annotated),"annotated capture did not reopen");
        System.out.println("PASS skipped, partial, and saved vehicle details; reject malformed metadata; preserve V9 bytes, old reports and Park authority");
    }
}
