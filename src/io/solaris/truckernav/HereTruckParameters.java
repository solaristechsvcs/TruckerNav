package io.solaris.truckernav;

import java.util.LinkedHashMap;
import java.util.Map;

final class HereTruckParameters {
    private static final double KG_PER_POUND = 0.45359237;
    private static final double CM_PER_INCH = 2.54;

    private HereTruckParameters() {}

    static Map<String, String> forPreview(TruckProfile truck) {
        Map<String, String> parameters = new LinkedHashMap<>();
        // HERE requires the route polyline when actions are requested.
        parameters.put("return", "summary,polyline,actions,instructions");
        parameters.put("spans", "countryCode,stateCode");
        parameters.put("units", "imperial");
        parameters.put("alternatives", "2");
        parameters.put("vehicle[height]", roundUp(truck.heightInches * CM_PER_INCH));
        parameters.put("vehicle[length]", roundUp(truck.lengthInches * CM_PER_INCH));
        parameters.put("vehicle[currentWeight]", roundUp(truck.loadedPounds * KG_PER_POUND));
        parameters.put("vehicle[grossWeight]", roundUp(truck.ratedPounds * KG_PER_POUND));
        return parameters;
    }

    private static String roundUp(double value) {
        return Long.toString((long) Math.ceil(value));
    }
}
