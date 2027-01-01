// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;

import android.content.Context;
import android.graphics.Canvas;
import java.util.Locale;
import one.ndash.DashboardLayout.Focus;
import one.ndash.PerformanceTelemetry.Frame;
import one.ndash.PerformanceTelemetry.Metric;
import one.ndash.PerformanceTelemetry.Unit;

/** A single coordinate system from the bezel to the last tick. The panel still owns
 * the real native hit targets. Neither the artwork nor the gallery polls the vehicle. */
abstract class StudioScene extends StudioInk {
    private static final String NA = PerformanceTelemetry.UNAVAILABLE;
    final String[] rpmScale = new String[9], boostScale = new String[4];
    final Cell[] aux;
    private final Cell engine = new Cell(), road = new Cell(), turbo = new Cell(), wheel = new Cell();
    private Unit xUnit, yUnit;
    private GForceSignal.Dot point;
    private float lastX = Float.POSITIVE_INFINITY, lastY = Float.POSITIVE_INFINITY;
    private float highBoost = Float.POSITIVE_INFINITY, highRpm = Float.POSITIVE_INFINITY;
    private String window;
    PerformanceHistory history;
    long now;
    boolean perSecond, mph, forceVisible, boostVisible;
    float rawRpm = Float.NaN, rawSpeed = Float.NaN, rawBoost = Float.NaN, rawSteer = Float.NaN;
    String rpm = NA, speed = NA, boost = NA, steer = NA;
    String rpmUnit, speedUnit, boostUnit, steerUnit, lonUnit, latUnit;
    String lon = NA, lat = NA, lonWithUnit = NA, latWithUnit = NA;
    String peakBoost = NA, peakRpm = NA, gear = NA, kind = "Selector", kindCaps = "SELECTOR";
    String boostPeakLabel = "Peak   —", boostPeakCaps = "PEAK  —", rpmPeakCaps = "PEAK  —";
    String boostLabel, steerLabel;

    static StudioScene create(Context context, DashStyle style, DashboardUnits units,
                              DashboardLayout home, PerformanceHistory history) {
        boolean track = home == null;
        StudioScene scene;
        switch (style.instruments) {
            case APEX: case SPLIT: case NIGHTSHIFT: scene = new StudioTouring(context,style,track); break;
            case TWIN: case GLOW: case VECTOR: scene = new StudioSpeed(context,style,track); break;
            case PAPER: case PULSE: case FLIGHT: scene = new StudioData(context,style,track); break;
            default: throw new IllegalArgumentException(style.instruments.name());
        }
        scene.configure(units, home, history);
        return scene;
    }

    StudioScene(Context context, DashStyle style, boolean track) {
        super(context, style, track);
        aux = new Cell[track ? 4 : DashboardLayout.SLOTS];
        for (int i=0; i<aux.length; i++) aux[i] = new Cell();
    }

    static final class Cell {
        private Unit format;
        private String label;
        private float previous = Float.POSITIVE_INFINITY;
        private boolean last;
        int icon;
        boolean empty = true;
        String title = "", caps = "", value = NA, unit = "";

        void bind(Metric metric, Unit u, boolean peak) {
            empty = false;
            format = u;
            unit = u.label;
            icon = StudioIcons.index(metric,peak);
            switch (metric) {
                case RPM: label = peak ? "Peak RPM" : "Engine"; break;
                case SPEED: label = peak ? "Peak speed" : "Speed"; break;
                case OIL_TEMP: label = "Engine oil"; break;
                case COOLANT_TEMP: label = "Coolant"; break;
                case STEERING_ANGLE: label = "Steering"; break;
                case PEDAL_INPUT: label = "Accelerator"; break;
                case BRAKE_INPUT: label = "Brake"; break;
                case POWER: label = "Power est."; break;
                case TORQUE: label = "Torque est."; break;
                case BATTERY_CHARGE: label = "12V charge est."; break;
                case G_LONGITUDINAL: label = "Long. G"; break;
                case G_LATERAL: label = "Lateral G"; break;
                default: label = "Turbo boost";
            }
            update(Float.NaN,false);
        }

        void update(float raw, boolean held) {
            if (Float.compare(previous,raw)==0 && last==held) return;
            if (title.isEmpty() || last != held) {
                title = held ? label + " · LAST" : label;
                caps = title.toUpperCase(Locale.US);
            }
            last = held;
            previous = raw;
            value = format.display(raw).replace('-', '−');
        }
    }

    private void configure(DashboardUnits units, DashboardLayout home, PerformanceHistory samples) {
        history = samples;
        window = samples == null ? "HISTORY" : "HISTORY   /   " + samples.windowMs/1000 + " s";
        forceVisible = track || home.focus(false) == Focus.FORCE;
        boostVisible = track || home.focus(true) == Focus.BOOST;
        engine.bind(Metric.RPM, units.get(Metric.RPM),false);
        road.bind(Metric.SPEED, units.get(Metric.SPEED),false);
        turbo.bind(Metric.BOOST, units.get(Metric.BOOST),false);
        wheel.bind(Metric.STEERING_ANGLE, units.get(Metric.STEERING_ANGLE),false);
        perSecond = engine.format == Unit.RPS;
        mph = road.format == Unit.MPH;
        rpmUnit = perSecond ? engine.unit : "RPM";
        speedUnit = road.unit;
        boostUnit = turbo.unit;
        if (track && look == InstrumentStyle.SPLIT) aux[2].bind(Metric.BOOST, turbo.format, false);
        steerUnit = wheel.unit;
        boostLabel = "BOOST   " + boostUnit;
        steerLabel = "STEER   —";
        xUnit = units.get(Metric.G_LATERAL); yUnit = units.get(Metric.G_LONGITUDINAL);
        latUnit = xUnit.label; lonUnit = yUnit.label;
        for (int i=0; i<rpmScale.length; ++i)
            rpmScale[i] = perSecond ? engine.format.display(i*1000) : Integer.toString(i);
        for (int i=0; i<boostScale.length; ++i)
            boostScale[i] = turbo.format == Unit.PSI ? Integer.toString(i*10) : turbo.format.display(i*10);
    }

    void selector(String value, String caption, boolean previewOnly) {
        dimSelector = previewOnly; // Confirmation can change without changing either string.
        if (gear.equals(value) && kind.equals(caption)) return;
        gear = value;
        kind = caption;
        kindCaps = caption.toUpperCase(Locale.US);
    }

    void update(Frame frame, Timeline.Peaks peaks) {
        rawRpm = frame.get(Metric.RPM); rawSpeed = frame.get(Metric.SPEED);
        rawBoost = frame.get(Metric.BOOST); rawSteer = frame.get(Metric.STEERING_ANGLE);
        engine.update(rawRpm,false); road.update(rawSpeed,false); turbo.update(rawBoost,false);
        wheel.update(rawSteer,false);
        rpm = engine.value; speed = road.value; boost = turbo.value;
        if (!steer.equals(wheel.value)) {
            steer = wheel.value;
            steerLabel = "STEER   " + steer + (NA.equals(steer) ? "" : steerUnit);
        }
        float x = frame.get(Metric.G_LATERAL), y = frame.get(Metric.G_LONGITUDINAL);
        if (Float.compare(lastX,x)!=0 || Float.compare(lastY,y)!=0) {
            lastX=x; lastY=y; point = GForceSignal.project(x,y);
            latWithUnit = GForceCard.signed(xUnit,x); lonWithUnit = GForceCard.signed(yUnit,y);
            lat = number(latWithUnit); lon = number(lonWithUnit);
        }
        float b = peaks.high(Metric.BOOST), r = peaks.high(Metric.RPM);
        if (Float.compare(b,highBoost)!=0) {
            highBoost = b;
            peakBoost = turbo.format.display(b);
            String units = NA.equals(peakBoost) ? "" : " " + boostUnit;
            boostPeakLabel = "Peak   " + peakBoost + units;
            boostPeakCaps = "PEAK  " + peakBoost + units;
        }
        if (Float.compare(r,highRpm)!=0) {
            highRpm = r;
            peakRpm = engine.format.display(r);
            rpmPeakCaps = "PEAK  " + peakRpm + (perSecond ? " rev/s" : "");
        }
        if (track && look == InstrumentStyle.SPLIT) aux[2].update(rawBoost, false);
    }

    private static String number(String withUnit) {
        int space = withUnit.indexOf(' ');
        return space == -1 ? withUnit : withUnit.substring(0,space);
    }

    void draw(Canvas canvas, int width, int height) {
        if (width <= 0 || height <= 0) return;
        c = canvas;
        int save = c.save();
        try {
            c.scale(width/1920f,height/720f);
            material();
            switch (look) {
                case SPLIT:
                    text(COND,960,57,perSecond ? "rev/s" : "RPM   ×   1000",33,0xbfc6c9,MID,3,350);
                    for (int i=0; i<3; ++i) {
                        float x=1568+i*17;
                        quad(x,60,x+13,28,x+23,28,x+10,60,i==0 ? 0x6c8127 : i==1 ? 0x96b431 : 0xd2ff35);
                    }
                    break;
                case VECTOR:
                    for (int i=0; i<14; ++i) {
                        float x=803+i*22;
                        int rgb = rawRpm >= (i+1)*8000f/14 ? ((i+1)*8000f/14 >= redline ? 0xff2244 : 0xff5e3b) : 0x3b3031;
                        quad(x,52,x+13,23,x+28,23,x+15,52,rgb);
                    }
                    break;
                case PULSE:
                    text(MONO,959,55,window,26,0x4eead0,MID,1.5f,428);
                    break;
                default: break;
            }
            paint();
            if (look == InstrumentStyle.NIGHTSHIFT && signature)
                for (int y=0; y<720; y+=4) box(0,y,1920,1,0x16000000);
        } finally {
            c.restoreToCount(save);
            c = null;
        }
    }

    abstract void paint();

    void plot(float x,float y,float radius,int accent,int grid,int marker,boolean retro) {
        ring(x,y,radius,grid,2.5f); ring(x,y,radius*.667f,grid,1.4f); ring(x,y,radius*.333f,grid,1.4f);
        for (float pos=-radius; pos<radius; pos+=11) {
            float end = Math.min(pos+5,radius);
            line(x+pos,y,x+end,y,grid,2); line(x,y+pos,x,y+end,grid,2);
        }
        for (int i=0; i<32; i++) {
            boolean major = i%4==0;
            tick(x,y,i*11.25f,radius-(major?11:5),radius+1,major?accent:grid,major?3:1.5f);
        }
        line(x-7,y,x+7,y,accent,2); line(x,y-7,x,y+7,accent,2);
        if (point != null) {
            float dx=x+point.x*radius, dy=y+point.y*radius;
            line(x,y,dx,dy,marker,3);
            dot(dx,dy,22,0x24000000 | (marker & 0xffffff));
            if (retro) box(dx-9,dy-9,18,18,marker);
            else { dot(dx,dy,11,marker); ring(dx,dy,11,0x091524,3); }
        }
    }
}
