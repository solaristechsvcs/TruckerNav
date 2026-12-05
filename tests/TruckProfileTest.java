package io.solaris.truckernav;

import java.util.Map;

public final class TruckProfileTest {
    public static void main(String[] args) {
        TruckProfile truck = new TruckProfile(12, 0, 26, 0, 16_000, 26_000);
        Map<String, String> request = HereTruckParameters.forProfile(truck);
        check("7258".equals(request.get("vehicle[currentWeight]")), "actual weight in kg");
        check("11794".equals(request.get("vehicle[grossWeight]")), "rated weight in kg");
        check("366".equals(request.get("vehicle[height]")), "height in cm");
        check("793".equals(request.get("vehicle[length]")), "length in cm");

        TruckProfile lighter = new TruckProfile(12, 0, 26, 0, 12_000, 26_000);
        Map<String, String> lighterRequest = HereTruckParameters.forProfile(lighter);
        check("5444".equals(lighterRequest.get("vehicle[currentWeight]")), "changing the loaded weight changes currentWeight");
        check(request.get("vehicle[grossWeight]").equals(lighterRequest.get("vehicle[grossWeight]")),
                "changing the load leaves GVWR unchanged");

        check(!new TruckProfile(13, 6, 26, 0, 26_000, 26_000).requiresHeightPermit(), "13 ft 6 in allowed");
        check(new TruckProfile(13, 7, 26, 0, 16_000, 26_000).requiresHeightPermit(), "13 ft 7 in blocked");
        check(new TruckProfile(16, 0, 26, 0, 16_000, 26_000).requiresHeightPermit(), "16 ft profile needs permit");
        rejects(() -> new TruckProfile(16, 1, 26, 0, 16_000, 26_000));
        rejects(() -> new TruckProfile(12, 0, 26, 1, 16_000, 26_000));
        rejects(() -> new TruckProfile(12, 0, 26, 0, 0, 26_000));
        rejects(() -> new TruckProfile(12, 0, 26, 0, 16_000, 0));
        rejects(() -> new TruckProfile(12, 0, 26, 0, 26_001, 26_000));
        System.out.println("Passed: truck weights, HERE parameter mapping, and profile boundaries.");
    }

    private static void rejects(Runnable test) {
        try {
            test.run();
        } catch (IllegalArgumentException expected) {
            return;
        }
        throw new AssertionError("Expected invalid profile to be rejected");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
