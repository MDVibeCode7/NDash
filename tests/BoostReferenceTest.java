package one.ndash;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import one.ndash.PerformanceTelemetry.Metric;
import static one.ndash.NDashSettingsTest.require;

final class BoostReferenceTest {
    public static void main(String[] args) throws Exception {
        SessionLog.Data psi = read("\ufeff\"elapsed_ms\",speed_kmh,\"boost_psi\"\r\n0,0,\"0.0\"\r\n125,4,6.0\r\n250,8,\r\n375,12,12.0\r\n1625,36,20\r\n");
        require(psi.size() == 5 && psi.valueAt(1, Metric.BOOST) == 6, "quoted fields, UTF-8 BOM and extra numeric columns");
        require(Float.isNaN(psi.valueAt(2, Metric.BOOST)), "empty pressure is a gap");
        Timeline aligned = TraceAlignment.shifted(psi, 125);
        require(aligned.timeAt(0) == 125 && aligned.timeAt(1) == 250, "positive offset moves the reference right");
        require(TraceAlignment.at(aligned, Metric.BOOST, 250) == 6, "exact aligned sample");
        require(Math.abs(TraceAlignment.at(aligned, Metric.BOOST, 175) - 2.4f) < .001f, "interpolate adjacent valid readings");
        require(Float.isNaN(TraceAlignment.at(aligned, Metric.BOOST, 124)), "no extrapolation before the reference starts");
        require(Float.isNaN(TraceAlignment.at(aligned, Metric.BOOST, 300)), "no interpolation through a blank reading");
        require(Float.isNaN(TraceAlignment.at(aligned, Metric.BOOST, 900)), "no interpolation across a long gap");
        require(TraceAlignment.shifted(psi, -250).timeAt(0) == -250, "negative offset clips pre-roll, not samples");
        SessionLog.Data abs = read("time_s,map_kpa,baro_kpa\n0,90,100\n0.125,168.94757,100\n0.25,130,\n");
        require(abs.timeAt(1) == 125 && Math.abs(abs.valueAt(1, Metric.BOOST) - 10) < .001, "subtract barometric pressure and convert to gauge psi");
        require(abs.valueAt(0, Metric.BOOST) < 0 && Float.isNaN(abs.valueAt(2, Metric.BOOST)), "vacuum is valid; missing baro is not a guess");
        SessionLog.Data kpa = read("elapsed_ms,boost_kpa\n0,0\n250,68.94757\n");
        require(Math.abs(kpa.valueAt(1, Metric.BOOST) - 10) < .001, "explicit gauge kPa accepted");
        reject("elapsed_ms,map_kpa\n0,100\n125,158\n");
        reject("elapsed_ms,boost_psi\n0,NaN\n125,Infinity\n");
        reject("elapsed_ms,boost_psi\n125,0\n1,10\n");
        reject("elapsed_ms,boost_psi\n0,0\n125,6\n" + new String(new char[5000]).replace('\0','x'));
        System.out.println("NDash boost reference import, explicit units, offset and missing-data checks passed.");
    }

    private static SessionLog.Data read(String csv) throws IOException {
        return BoostReference.read(new ByteArrayInputStream(csv.getBytes(StandardCharsets.UTF_8)));
    }

    private static void reject(String csv) throws IOException {
        try { read(csv); throw new AssertionError("bad reference accepted"); }
        catch (IOException expected) { /* invalid format */ }
    }
}
