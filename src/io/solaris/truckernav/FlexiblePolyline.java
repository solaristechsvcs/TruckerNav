package io.solaris.truckernav;

import java.util.ArrayList;
import java.util.List;

/** HERE Flexible Polyline v1: coordinates are zig-zag encoded deltas. */
final class FlexiblePolyline {
    private static final String ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_";
    private final String input;
    private int index;

    private FlexiblePolyline(String input) { this.input = input; }

    static List<NavigationRoute.Point> decode(String value) {
        FlexiblePolyline stream = new FlexiblePolyline(value);
        if (stream.read() != 1) throw new IllegalArgumentException("Unsupported route geometry version.");
        long header = stream.read();
        if ((header >>> 11) != 0) throw new IllegalArgumentException("Invalid route geometry header.");
        double scale = Math.pow(10, header & 15);
        boolean threeDimensional = ((header >> 4) & 7) != 0;
        List<NavigationRoute.Point> points = new ArrayList<>();
        long lat = 0, lng = 0;
        while (stream.index < value.length()) {
            if (points.size() >= 150000) throw new IllegalArgumentException("Route geometry is too large.");
            lat = Math.addExact(lat, signed(stream.read()));
            lng = Math.addExact(lng, signed(stream.read()));
            if (threeDimensional) stream.read();
            points.add(new NavigationRoute.Point(lat / scale, lng / scale));
        }
        return points;
    }

    private long read() {
        long result = 0;
        for (int shift = 0; shift <= 55 && index < input.length(); shift += 5) {
            int c = ALPHABET.indexOf(input.charAt(index++));
            if (c < 0) break;
            result |= (long) (c & 31) << shift;
            if ((c & 32) == 0) return result;
        }
        throw new IllegalArgumentException("Truncated or invalid route geometry.");
    }

    private static long signed(long value) { return (value >>> 1) ^ -(value & 1); }
}
