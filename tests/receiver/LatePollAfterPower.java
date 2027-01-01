package one.ndash;

import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import static android.os.SystemClock.ms;
import static com.hkmc.micom.NModeManager.current;
import static one.ndash.RecoveryTest.*;
import one.ndash.PerformanceTelemetry.FactoryChannel;
import one.ndash.PerformanceTelemetry.Frame;
import one.ndash.PerformanceTelemetry.Metric;

/** Off-car reproduction only: compile with each untouched receiver, clock and listener fixture. */
final class LatePollAfterPower {
    static final String NONE = PerformanceTelemetry.UNAVAILABLE;
    static long base;
    static void clock(long dt) {
        require(base+dt >= ms, "nonmonotonic clock");
        ms=base+dt;
    }
    static void power(long dt,int value) {
        clock(dt);
        int word=value*4;
        current.onPowerTorqueTurboBoostReceived(new byte[]{0,(byte)(word>>>8),(byte)word,0,0,0,0,0});
    }
    static void speed(long at,long delivered,int value) {
        clock(delivered);
        require(at<=delivered,"delivery precedes sample");
        float ordinary=FactoryChannel.SELECTOR.displayValue(0);
        Frame frame=Frame.fromValues(new Metric[]{Metric.SPEED,Metric.GEAR_SELECTOR},new float[]{value,ordinary});
        reports.factoryObservation.begin(base+at,frame);
        feed.manualGearPoll(ms,base+at,value,0,Float.NaN);
        feed.updateDctPreview(ms,-1,ordinary);
    }
    static void qualify(long start) {
        for(int i=0;i<4;i++) {
            long t=start+i*240;
            power(t,(40+i)*65);
            speed(t,t,40+i);
            require((i==3?"2?":NONE).equals(feed.manualGear(ms)),"qualification pair "+i);
        }
        require(feed.manualReading(ms).estimated,"not an estimate");
    }
    static void setup(boolean known) {
        feed.setManualGearEnabled(false);
        android.os.Build.PRODUCT=known?"wp_daudioplus_cn7npe_us":"synthetic-unlisted";
        android.os.Build.VERSION.INCREMENTAL=known?"eng.vmadmin.20260507.105519":"synthetic-unlisted";
        begin(); base=ms; feed.setManualGearEnabled(true);
        if(known)feed.setManualFallbackEnabled(true);
        require(feed.manualFallbackEnabled()==known,"wrong opt-in");
        qualify(20);
    }
    static boolean test(boolean known,boolean conflict,String order)throws Exception {
        setup(known);
        boolean tie=order.startsWith("tie"), early=order.equals("early");
        int first=conflict?3600:2790;
        long second=tie?900:910;
        long measured=order.equals("tie150")?750:order.equals("tie151")?749:order.equals("future")?905:880;
        if(early)speed(measured,890,43);
        if(order.equals("ordered")) {
            power(900,first);
            require(feed.readings(ms).get(Metric.RPM)==first,"first RPM was not published");
            power(second,2795);
        } else {
            FutureTask<Void> earlier=new FutureTask<>(()->{power(900,first); return null;});
            synchronized(session()) {
                Thread t=new Thread(earlier);
                t.start(); awaitBlocked(t);
                require(ms==base+900,"missed first receipt");
                power(second,2795);
            }
            earlier.get(3,TimeUnit.SECONDS);
        }
        require(feed.readings(ms).get(Metric.RPM)==2795 && feed.lastValidAt(Metric.RPM)==base+second,"tach order");
        if(order.equals("reset")) {
            clock(915); feed.setManualGearEnabled(false); feed.setManualGearEnabled(true);
            if(known)feed.setManualFallbackEnabled(true);
        }
        // Both power callbacks have RETURNED before this poll, unlike the original lag test.
        if(!early && !order.equals("no-poll"))speed(measured,920,43);
        clock(920);
        FactoryNModeFeed.ManualReading reading=feed.manualReading(ms);
        require(feed.readings(ms).get(Metric.RPM)==2795 && feed.lastValidAt(Metric.RPM)==base+second,"poll rewound tach");
        String now=reading.label;
        boolean veto=conflict&&(order.equals("late")||order.equals("ordered")||order.equals("tie150")||early);
        boolean blank=veto||order.equals("tie151")||order.equals("reset");
        String want=blank?NONE:"2?";
        boolean ok=want.equals(now) && (blank||reading.estimated);
        String trace="";
        if(order.equals("reset")) {
            qualify(940);
            trace=" freshRun="+feed.manualGear(ms);
        } else {
            long expiry=early||order.equals("no-poll")?1240:Math.min(measured,second)+500;
            for(long t:new long[]{1239,1240,1249,1250,1379,1380,1404,1405}) {
                clock(t); String actual=feed.manualGear(ms);
                ok &= (t<expiry?want:NONE).equals(actual);
                trace+=" "+t+"="+actual;
            }
        }
        String key=(known?"fallback":"direct")+"-"+(conflict?"conflict":"compatible")+"-"+order;
        System.out.println((ok?"PASS ":"FAIL ")+key+" expected="+want+" 920="+now+trace+" reason="+reading.reason);
        return ok;
    }
    public static void main(String[] args)throws Exception {
        int passed=0,failed=0;
        try {
            for(boolean known:new boolean[]{false,true})for(boolean conflict:new boolean[]{false,true})
                for(String order:new String[]{"late","ordered","early","tie150","tie151","future","no-poll","reset"}) {
                    if(test(known,conflict,order))passed++;else failed++;
                }
        }finally{feed.setManualGearEnabled(false);feed.stop();android.os.Handler.drain();}
        System.out.println("RESULT passed="+passed+" failed="+failed);
        require(failed==0,"unexpected estimate or deadline");
    }
}
