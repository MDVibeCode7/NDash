// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;

import one.ndash.PerformanceTelemetry.Frame;
import one.ndash.PerformanceTelemetry.Metric;
import static one.ndash.PerformanceTelemetry.Metric.*;

public final class ObdModeTest {
    static void require(boolean condition, String why) { if (!condition) throw new AssertionError(why); }
    public static void main(String[] args) {
        Frame factory = Frame.fromValues(new Metric[]{SPEED, POWER, OIL_TEMP, GEAR_SELECTOR},new float[]{0,250,51,3});
        Frame missing = PerformanceTelemetry.vehicleUnavailable();
        ObdGauges obd = new ObdGauges(87,3123,80,95,170,100,30,40);
        require(ObdMode.FACTORY.select(factory,obd) == factory,"no adapter merge in default mode");
        require(ObdMode.ASSIST.select(factory, ObdGauges.EMPTY) == factory,"no adapter");
        Frame both = ObdMode.ASSIST.select(factory,obd);
        require(both.get(SPEED)==0 && both.get(POWER)==250 && both.get(RPM)==3123
                && both.get(GEAR_SELECTOR)==3 && both.get(OIL_TEMP)==51 && both.get(COOLANT_TEMP)==95,"factory zero wins");
        Frame alone = ObdMode.ONLY.select(factory,obd);
        require(alone.get(SPEED)==87 && Float.isNaN(alone.get(POWER)) && Float.isNaN(alone.get(GEAR_SELECTOR))
                && Float.isNaN(alone.get(PEDAL_INPUT)) && Float.isNaN(alone.get(BATTERY_CHARGE)),"no substitution");
        require(Math.abs(alone.get(BOOST)-10.15264f)<0.001,"both pressures in kPa to gauge psi");
        require(Float.isNaN(new ObdGauges(0,0,0,0,120,Float.NaN,0,0).frame.get(BOOST)),"no assumed atmosphere");
        require(!ObdMode.ONLY.select(factory,ObdGauges.EMPTY).hasReadings(),"disconnect");
        require(Float.isNaN(factory.get(RPM)),"native frame immutable");
        TemperatureSamples temps = TemperatureSamples.EMPTY.accept(factory,10);
        TemperatureSamples mixed = ObdMode.ASSIST.temperatures(temps,obd,100);
        require(mixed.oil.display(100)==51 && mixed.coolant.display(100)==95
                && mixed.coolant.seenAt==40,"actual observation time");
        temps = temps.accept(missing,50);
        require(ObdMode.ASSIST.temperatures(temps,obd,100).oil.display(100)==80,"fresh beats held");
        require(ObdMode.ASSIST.temperatures(temps,ObdGauges.EMPTY,100).oil.state(100)==SignalHealth.State.HELD,"held factory remains marked");
        require(Float.isNaN(ObdMode.ONLY.temperatures(temps,ObdGauges.EMPTY,100).oil.display(100)),"no last factory");
        System.out.println("PASS OBD mode priority, pressure, identity, independent temperatures and loss");
    }
}
