// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
import java.util.Arrays;
import java.util.Locale;
import java.util.Map;

final class PerformanceTelemetry {
    static final String UNAVAILABLE = "\u2014";
    static final float BOOST_SCALE = 30;
    static final float RPM_SCALE = 8000;
    static final long ENGINE_SAMPLE_MAX_AGE_MS = 2500;
    static final int COLD_OIL_LIMIT_C = 60;
    private static final int MIN_OIL_C = -40;
    private static final float PARK_MAX_KMH = 0.5f;
    static final float KPA_PER_PSI = 6.894757f;
    private static final double NM_PER_LB_FT = 1.3558179483;
    private static final double HP_CONVERSION = 5252.113122;

    enum Unit {
        PSI("psi", 1, 0, 1), KPA("kPa", KPA_PER_PSI, 0, 0), BAR("bar", KPA_PER_PSI / 100.0, 0, 2),
        RPM("rpm", 1, 0, 0), RPS("rev/s", 1.0 / 60.0, 0, 1),
        KMH("km/h", 1, 0, 0), MPH("mph", 0.621371, 0, 0),
        CELSIUS("°C", 1, 0, 0), FAHRENHEIT("°F", 1.8, 32, 0),
        PERCENT("%", 1, 0, 0), FRACTION("0–1", 0.01, 0, 2),
        HP("hp", 1, 0, 0), KW("kW", 0.7457, 0, 0),
        LB_FT("lb-ft", 1, 0, 0), NM("N·m", NM_PER_LB_FT, 0, 0),
        RAW("raw", 1, 0, 1), DEGREES("°", 1, 0, 1), RADIANS("rad", Math.PI / 180, 0, 2),
        SELECTOR("", 1, 0, 0), G("g", 1, 0, 2), ACCELERATION_SI("m/s²", 9.80665, 0, 2);

        private static final String[] SELECTOR_LABELS = {"P", "R", "N", "D"};
        final String label;
        private final double multiplier;
        private final int offset;
        private final String format;

        Unit(String label, double multiplier, int offset, int decimals) {
            this.label = label;
            this.multiplier = multiplier;
            this.offset = offset;
            this.format = "%,." + decimals + "f";
        }

        String display(float value) {
            if (Float.isNaN(value) || Float.isInfinite(value)) return UNAVAILABLE;
            if (this == SELECTOR) {
                int code = (int) value;
                return value == code && code >= 0 && code < SELECTOR_LABELS.length
                        ? SELECTOR_LABELS[code] : UNAVAILABLE;
            }
            return String.format(Locale.CANADA, format, value * multiplier + offset);
        }

        String displayWithUnit(float value) {
            String number = display(value);
            return UNAVAILABLE.equals(number) || label.isEmpty() ? number : number + " " + label;
        }
    }

    enum Metric {
        SPEED("Speed", Unit.KMH, Unit.MPH),
        RPM("Engine speed", Unit.RPM, Unit.RPS),
        BOOST("Turbo boost", Unit.PSI, Unit.KPA, Unit.BAR),
        POWER("Power estimate", Unit.HP, Unit.KW),
        TORQUE("Torque estimate", Unit.LB_FT, Unit.NM),
        OIL_TEMP("Oil temperature", Unit.CELSIUS, Unit.FAHRENHEIT),
        COOLANT_TEMP("Coolant temperature", Unit.CELSIUS, Unit.FAHRENHEIT),
        BATTERY_CHARGE("12V charge", Unit.PERCENT, Unit.FRACTION),
        STEERING_ANGLE("Steering angle", Unit.DEGREES, Unit.RADIANS),
        PEDAL_INPUT("Accelerator input", Unit.RAW),
        BRAKE_INPUT("Brake input", Unit.RAW),
        GEAR_SELECTOR("Gear selector", Unit.SELECTOR),
        G_LONGITUDINAL("Longitudinal G", Unit.G, Unit.ACCELERATION_SI),
        G_LATERAL("Lateral G", Unit.G, Unit.ACCELERATION_SI);

        final String label;
        private final Unit[] units;

        Metric(String label, Unit... units) {
            this.label = label;
            this.units = units;
        }

        Unit defaultUnit() { return units[0]; }
        Unit[] units() { return units.clone(); }
        boolean numeric() { return this != GEAR_SELECTOR; }
    }

    enum FactoryChannel {
        PEDAL(Metric.PEDAL_INPUT, "getAccelPdlVal"),
        BRAKE(Metric.BRAKE_INPUT, "getCylPrsrVal"),
        STEERING(Metric.STEERING_ANGLE, "navi_getSasAngleVal"),
        BATTERY(Metric.BATTERY_CHARGE, "getBatSoc"),
        SELECTOR(Metric.GEAR_SELECTOR, "getGearPosition");

        final Metric metric;
        final String getter;

        FactoryChannel(Metric metric, String getter) {
            this.metric = metric;
            this.getter = getter;
        }

        float displayValue(float raw) {
            if (Float.isNaN(raw) || Float.isInfinite(raw)) return Float.NaN;
            switch (this) {
                case PEDAL: return raw >= 0 && raw <= 254 ? raw : Float.NaN;
                case BRAKE: return raw >= 0 ? raw : Float.NaN;
                // getBatSoc can return a default zero rather than a measured charge.
                case BATTERY: return raw > 0 && raw <= 100 ? raw : Float.NaN;
                case STEERING:
                    if (raw != (int) raw || raw < Short.MIN_VALUE || raw > 0xffff) return Float.NaN;
                    float degrees = (short) (int) raw / 10f;
                    return Math.abs(degrees) <= 1080 ? degrees : Float.NaN;
                case SELECTOR:
                    if (raw != (int) raw) return Float.NaN;
                    switch ((int) raw) {
                        case 1: case 2: case 3: return raw;
                        case 5: return 3;
                        case 6: return 2;
                        case 7: return 1;
                        default: return Float.NaN;
                    }
                default: return Float.NaN;
            }
        }
    }

    static final class Frame {
        private final float[] values = new float[Metric.values().length];

        private Frame() {
            Arrays.fill(values, Float.NaN);
        }

        float get(Metric metric) {
            return values[metric.ordinal()];
        }

        boolean hasColdOil() {
            float celsius = get(Metric.OIL_TEMP);
            return celsius >= MIN_OIL_C && celsius < COLD_OIL_LIMIT_C;
        }

        boolean hasReadings() {
            for (float value : values) {
                if (!Float.isNaN(value)) return true;
            }
            return false;
        }

        // Keep the original poll untouched for selector identity, Park and HSCAN evidence.
        Frame withCharge(float percent) {
            if (Float.compare(get(Metric.BATTERY_CHARGE), percent) == 0) return this;
            Frame copy = new Frame();
            System.arraycopy(values, 0, copy.values, 0, values.length);
            copy.set(Metric.BATTERY_CHARGE, percent);
            return copy;
        }

        // Display policy only. Unknown speed is not evidence of a stop or Park.
        boolean stoppedForGDisplay() { return get(Metric.SPEED) == 0f; }

        Frame withoutGForce() {
            if (Float.isNaN(get(Metric.G_LATERAL)) && Float.isNaN(get(Metric.G_LONGITUDINAL))) return this;
            Frame copy = new Frame();
            System.arraycopy(values, 0, copy.values, 0, values.length);
            copy.set(Metric.G_LATERAL, Float.NaN);
            copy.set(Metric.G_LONGITUDINAL, Float.NaN);
            return copy;
        }

        Frame withoutSpeed() {
            if (Float.isNaN(get(Metric.SPEED))) return this;
            Frame copy = new Frame();
            System.arraycopy(values, 0, copy.values, 0, values.length);
            copy.set(Metric.SPEED, Float.NaN);
            return copy;
        }

        Frame withReadingsFrom(Frame other) {
            if (other == UNAVAILABLE_FRAME) return this;
            if (this == UNAVAILABLE_FRAME) return other;
            Frame merged = new Frame();
            for (int i = 0; i < values.length; i++) {
                merged.values[i] = Float.isNaN(other.values[i]) ? values[i] : other.values[i];
            }
            return merged;
        }

        private void set(Metric metric, float value) {
            values[metric.ordinal()] = value;
        }

        static Frame fromValues(Metric[] metrics, float[] values) {
            Frame frame = new Frame();
            for (int i = 0; i < metrics.length; i++) {
                float value = values[i];
                if (!Float.isNaN(value) && !Float.isInfinite(value)) frame.set(metrics[i], value);
            }
            return frame;
        }
    }

    private static final Frame UNAVAILABLE_FRAME = new Frame();

    static Frame vehicleUnavailable() {
        return UNAVAILABLE_FRAME;
    }

    static float retainPeak(float previous, float sample) {
        if (Float.isNaN(sample)) return previous;
        return Float.isNaN(previous) ? sample : Math.max(previous, sample);
    }

    private static float horsepower(float torqueLbFt, float rpm) {
        return (float) (torqueLbFt * (double) rpm / HP_CONVERSION);
    }

    static boolean isSpeedSample(float kmh) {
        return kmh >= 0 && kmh <= 400;
    }

    static Frame factoryReadings(float kmh, Map<FactoryChannel, Float> raw) {
        return factoryReadings(kmh, raw, Float.NaN);
    }

    static Frame factoryReadings(float kmh, Map<FactoryChannel, Float> raw, float parkStatus) {
        Frame frame = new Frame();
        if (isSpeedSample(kmh)) frame.set(Metric.SPEED, kmh);
        for (Map.Entry<FactoryChannel, Float> reading : raw.entrySet()) {
            FactoryChannel channel = reading.getKey();
            frame.set(channel.metric, channel.displayValue(reading.getValue()));
        }
        if (parkStatus == 1) {
            // A raw selector zero can be a default. Only the separate Park signal can confirm P.
            // Contradiction or no trustworthy speed is not a position reading.
            frame.set(Metric.GEAR_SELECTOR, canConfirmPark(kmh, frame.get(Metric.GEAR_SELECTOR)) ? 0 : Float.NaN);
        }
        return frame;
    }

    static boolean canConfirmPark(float kmh, float decodedSelector) {
        return isSpeedSample(kmh) && kmh <= PARK_MAX_KMH && Float.isNaN(decodedSelector);
    }

    // N Mode's observed eight-byte power/torque/boost packet on the Veloster N JSN.
    // The Elantra reader accepts this form as a candidate for comparison with factory N Mode.
    // Caller has checked the eight-byte power callback layout.
    static int pressureCode(byte[] packet) { return ((packet[5] & 255) << 4) | ((packet[6] & 255) >>> 4); }

    static Frame nModePower(byte[] packet) {
        if (packet == null || packet.length != 8) return vehicleUnavailable();
        float rpm = (((packet[1] & 255) << 8) | (packet[2] & 255)) * 0.25f;
        if (rpm > 10000) return vehicleUnavailable();

        Frame frame = new Frame();
        frame.set(Metric.RPM, rpm);
        int pressureCode = pressureCode(packet);
        if (pressureCode != 0xfff) {
            int ambientCode = ((packet[4] & 255) >>> 2) & 31;
            double referencePressure = (458.98 + ambientCode * 10.731613) * 1.333;
            double gaugeKpa = (pressureCode * 1.322 - referencePressure) / 10;
            if (gaugeKpa <= 350) {
                frame.set(Metric.BOOST, rpm <= 300 || gaugeKpa < 5.5 ? 0 : (float) (gaugeKpa / KPA_PER_PSI));
            }
        }
        return frame;
    }

    static Frame nModeTemperatures(byte[] packet) {
        if (packet == null || packet.length < 2) return vehicleUnavailable();
        Frame frame = new Frame();
        int oil = packet[0] & 255;
        int coolant = packet[1] & 255;
        if (oil != 255) frame.set(Metric.OIL_TEMP, oil * 0.75f + MIN_OIL_C);
        if (coolant != 255) frame.set(Metric.COOLANT_TEMP, coolant * 0.75f - 48);
        return frame;
    }

    /** Engine output derived from the observed N Mode fields documented in docs/references.md. */
    static final class NModeOutput {
        private static final long REFERENCE_MAX_AGE_MS = 60000;
        private float rpm;
        private int correctedTorque;
        private int frictionTorque;
        private int referenceTorqueNm;
        private long powerExpiresAt;
        private long frictionExpiresAt;
        private long referenceReceivedNs = -1;
        private long referenceExpiresAt;
        private long outputExpiresAt;
        private Frame output = UNAVAILABLE_FRAME;
        private float peakPower = Float.NaN;
        private float peakTorque = Float.NaN;

        void acceptPower(byte[] packet, float engineSpeed, long now) {
            acceptPower(packet, engineSpeed, true, now * 1_000_000L, now);
        }

        static boolean referencePage(byte[] packet) {
            return packet != null && packet.length == 8 && (packet[4] & 3) == 3;
        }

        boolean acceptPower(byte[] packet, float engineSpeed, boolean newestPower, long receivedNs, long now) {
            long receivedAt = receivedNs / 1_000_000L;
            boolean valid = !Float.isNaN(engineSpeed);
            if (newestPower) {
                powerExpiresAt = valid ? receivedAt + ENGINE_SAMPLE_MAX_AGE_MS : receivedAt;
                if (valid) {
                    rpm = engineSpeed;
                    correctedTorque = packet[0] & 255;
                }
            }
            // Ordinary RPM pages do not renew or supersede the separately timestamped reference page.
            boolean newestReference = valid && referencePage(packet) && receivedNs > referenceReceivedNs;
            if (newestReference) {
                int referenceCode = ((packet[6] & 15) << 2) | ((packet[7] & 255) >>> 6);
                referenceTorqueNm = referenceCode * 10;
                referenceReceivedNs = receivedNs;
                referenceExpiresAt = receivedAt + REFERENCE_MAX_AGE_MS;
            }
            if (newestPower || newestReference) calculate(now);
            return newestPower || newestReference;
        }

        void acceptFriction(byte[] packet, long now) {
            if (packet == null || packet.length != 8) {
                frictionExpiresAt = now;
            } else {
                frictionTorque = packet[3] & 255;
                frictionExpiresAt = now + ENGINE_SAMPLE_MAX_AGE_MS;
            }
            calculate(now);
        }

        Frame readings(long now) {
            return now < outputExpiresAt ? output : UNAVAILABLE_FRAME;
        }

        long expiryDelayMs(long now) {
            return outputExpiresAt - now;
        }

        float peakPower() { return peakPower; }
        float peakTorque() { return peakTorque; }

        private void calculate(long now) {
            outputExpiresAt = Math.min(powerExpiresAt, Math.min(frictionExpiresAt, referenceExpiresAt));
            if (outputExpiresAt <= now || referenceTorqueNm == 0) {
                output = UNAVAILABLE_FRAME;
                outputExpiresAt = now;
                return;
            }
            // Both input codes are fractions of reference torque, each with a denominator of 256.
            float torqueNm = rpm <= 300 ? 0 : Math.max(0, correctedTorque - frictionTorque) * referenceTorqueNm / 256f;
            float torque = (float) (torqueNm / NM_PER_LB_FT);
            float power = horsepower(torque, rpm);
            Frame current = new Frame();
            current.set(Metric.TORQUE, torque);
            current.set(Metric.POWER, power);
            output = current;
            peakTorque = retainPeak(peakTorque, torque);
            peakPower = retainPeak(peakPower, power);
        }
    }


    private PerformanceTelemetry() {}
}
