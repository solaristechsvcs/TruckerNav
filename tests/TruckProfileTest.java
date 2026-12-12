package io.solaris.truckernav;

import java.util.Map;

public final class TruckProfileTest {
    public static void main(String[] args) {
        TruckProfile truck = new TruckProfile(12, 0, 26, 0, 16_000, 26_000);
        Map<String, String> request = HereTruckParameters.forPreview(truck);
        check("summary,polyline,actions,instructions".equals(request.get("return")),
                "HERE action instructions must request route geometry");
        check("7258".equals(request.get("vehicle[currentWeight]")), "actual weight in kg");
        check("11794".equals(request.get("vehicle[grossWeight]")), "rated weight in kg");
        check("countryCode,stateCode".equals(request.get("spans")), "route requests border spans");
        check("2".equals(request.get("alternatives")), "HERE truck route alternatives requested");
        check("366".equals(request.get("vehicle[height]")), "height in cm");
        check("793".equals(request.get("vehicle[length]")), "length in cm");

        TruckProfile lighter = new TruckProfile(12, 0, 26, 0, 12_000, 26_000);
        Map<String, String> lighterRequest = HereTruckParameters.forPreview(lighter);
        check("5444".equals(lighterRequest.get("vehicle[currentWeight]")), "changing the loaded weight changes currentWeight");
        check(request.get("vehicle[grossWeight]").equals(lighterRequest.get("vehicle[grossWeight]")),
                "changing the load leaves GVWR unchanged");

        check(!new TruckProfile(13, 6, 26, 0, 26_000, 26_000).requiresHeightPermit(), "13 ft 6 in allowed");
        check(new TruckProfile(13, 7, 26, 0, 16_000, 26_000).requiresHeightPermit(), "13 ft 7 in blocked");
        check(new TruckProfile(16, 0, 26, 0, 16_000, 26_000).requiresHeightPermit(), "16 ft profile needs permit");
        rejects(() -> new TruckProfile(16, 1, 26, 0, 16_000, 26_000));
        TruckProfile longTruck = new TruckProfile(12, 0, 85, 0, 16_000, 26_000);
        check(longTruck.lengthInches == 1020, "85 ft allowed");
        rejects(() -> new TruckProfile(12, 0, 85, 1, 16_000, 26_000));
        rejects(() -> new TruckProfile(12, 0, 26, 0, 0, 26_000));
        rejects(() -> new TruckProfile(12, 0, 26, 0, 16_000, 0));
        rejects(() -> new TruckProfile(12, 0, 26, 0, 26_001, 26_000));
        String id = "bf58bdea-ae23-49f5-8323-ad3a05fafb33";
        String badRequest = HereHttpStatus.message("Truck route calculation", 400, id);
        check(badRequest.contains("Truck route calculation") && badRequest.contains("HTTP 400")
                && badRequest.contains(id) && !badRequest.contains("API key"),
                "malformed request identifies the stage and does not blame the key");
        check(HereHttpStatus.message("Start address lookup", 401, null).contains("API key"), "401 is access");
        check(HereHttpStatus.message("Destination address lookup", 403, null).contains("API key"), "403 is access");
        check(HereHttpStatus.message("Truck route calculation", 429, null).contains("rate limit"), "429 is rate limit");
        check(!HereHttpStatus.message("Truck route calculation", 400, "https://example.test/?apiKey=secret")
                .contains("secret"), "only a validated reference may appear in the error");
        System.out.println("Passed: HERE preview request, truck profile boundaries, and HTTP diagnostics.");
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
