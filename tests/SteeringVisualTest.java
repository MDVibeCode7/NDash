package one.ndash;

import static one.ndash.SteeringVisual.laneX;
import static one.ndash.SteeringVisual.tipOffset;

/** Geometry checks for the schematic, independent of text units or an Android clock. */
public final class SteeringVisualTest {
    public static void main(String[] args) {
        unavailableIsNotCentered();
        calibratedSignsMirrorTheSameRoad();
        roadStaysInItsFieldAndStartsAtTheCar();
        System.out.println("PASS: SteeringVisualTest");
    }

    private static void unavailableIsNotCentered() {
        require(Float.isNaN(tipOffset(Float.NaN, 1)), "missing or expired angle has no directional overlay");
        require(Float.isNaN(tipOffset(Float.POSITIVE_INFINITY, -1)), "nonfinite angle has no directional overlay");
        require(Float.isNaN(tipOffset(0, 0)), "unset direction suppresses even a valid zero");
        require(Float.isNaN(tipOffset(90, 0)), "unset direction cannot animate from a valid number");
        require(Float.isNaN(tipOffset(90, 2)), "invalid local direction fails closed");
        near(0, tipOffset(0, 1), "a genuine zero is centered with either convention");
        near(0, tipOffset(0, -1), "reversing the convention does not offset zero");
    }

    private static void calibratedSignsMirrorTheSameRoad() {
        float previous = 0;
        for (float degrees : new float[]{.1f, 10, 30, 90, 180, 720, 1080}) {
            float right = tipOffset(degrees, 1);
            require(right > previous, "positive-right direction grows monotonically: " + degrees);
            near(-right, tipOffset(degrees, -1), "local setting reverses a positive angle");
            near(-right, tipOffset(-degrees, 1), "negative angle bends the other way");
            near(right, tipOffset(-degrees, -1), "negative angle can also point right");
            previous = right;
        }
    }

    private static void roadStaysInItsFieldAndStartsAtTheCar() {
        for (float sample : new float[]{-1080, -90, 0, 90, 1080, Float.MAX_VALUE}) {
            float bend = tipOffset(sample, 1);
            near(0, laneX(bend, 0, 0), "near centerline starts at the car");
            near(bend, laneX(bend, 1, 0), "far centerline reaches its bounded deflection");
            for (int i = 0; i <= 16; i++) {
                float progress = i / 16f;
                float left = laneX(bend, progress, -1), right = laneX(bend, progress, 1);
                float center = laneX(bend, progress, 0);
                require(-1 < left && left < center && center < right && right < 1,
                        "the lane stays open and inside the drawing field");
                near(-left, laneX(-bend, progress, 1), "edges mirror with the direction");
            }
            require(laneX(bend, 1, 1) - laneX(bend, 1, -1) < laneX(bend, 0, 1) - laneX(bend, 0, -1),
                    "the far road is narrower than the near road");
        }
    }


    private static void near(float expected, float actual, String message) {
        require(Math.abs(expected - actual) <= .00001f, message + ": expected " + expected + ", got " + actual);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
