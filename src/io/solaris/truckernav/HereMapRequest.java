package io.solaris.truckernav;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.util.UUID;

final class HereMapRequest {
    private HereMapRequest() {}

    static String url(MapViewport bounds, int width, int height, String key) throws UnsupportedEncodingException {
        if (width < 64 || width > 2048 || height < 64 || height > 2048) {
            throw new IllegalArgumentException("Invalid HERE map image dimensions.");
        }
        // HERE Map Image v3 includes copyright by default and permits only false
        // if the parameter is supplied. Don't send any copyright override.
        return "https://image.maps.hereapi.com/mia/v3/base/mc/" + bounds.bbox()
                + "/" + width + "x" + height + "/png?apiKey=" + URLEncoder.encode(key, "UTF-8");
    }

    static String error(int http, UUID reference) {
        String description;
        if (http == 400) {
            description = "HERE rejected the street map request";
        } else if (http == 401 || http == 403) {
            description = "HERE denied street map access. Check Map Image API access for this key";
        } else if (http == 429) {
            description = "HERE street map quota or rate limit reached";
        } else {
            description = "HERE street map unavailable";
        }
        return description + " (HTTP " + http + "). Map request: " + reference + ".";
    }
}
