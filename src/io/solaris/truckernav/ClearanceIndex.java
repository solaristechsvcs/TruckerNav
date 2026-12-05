package io.solaris.truckernav;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The OSM extract is independent of provider route data and never leaves the device. */
final class ClearanceIndex {
    private static final double CELLS_PER_DEGREE = 100;
    private static final double MAX_MATCH_METERS = 14;
    private static final int CLEARANCE_BUFFER_INCHES = 2;
    private final Map<Long, List<Road>> grid = new HashMap<>();
    final String date;

    private ClearanceIndex(String date) { this.date = date; }

    static ClearanceIndex read(Reader data) throws IOException {
        BufferedReader input = new BufferedReader(data);
        String header = input.readLine();
        String[] metadata = header == null ? new String[0] : header.split("\t");
        if (metadata.length < 2 || !"# pa-height-v1".equals(metadata[0])
                || !metadata[1].matches("\\d{4}-\\d{2}-\\d{2}")) {
            throw new IOException("The bundled clearance file is missing or invalid.");
        }
        ClearanceIndex index = new ClearanceIndex(metadata[1]);
        int records = 0;
        String line;
        try {
            while ((line = input.readLine()) != null) {
                String[] parts = line.split("\t", 4);
                if (parts.length != 4 || line.length() > 100_000 || !parts[0].matches("[nw][0-9]+")
                        || ++records > 20_000) throw new IllegalArgumentException("Invalid record");
                int inches = Integer.parseInt(parts[1]);
                if (inches < 36 || inches > 192) throw new IllegalArgumentException("Invalid clearance");
                Hazard hazard = new Hazard(parts[0], parts[2], inches);
                NavigationRoute.Point last = null;
                for (String pair : parts[3].split(";")) {
                    String[] xy = pair.split(",");
                    if (xy.length != 2) throw new IllegalArgumentException("Invalid coordinate");
                    NavigationRoute.Point p = new NavigationRoute.Point(Double.parseDouble(xy[0]), Double.parseDouble(xy[1]));
                    if (p.lat < 39.5 || p.lat > 42.6 || p.lng < -81 || p.lng > -74.3) {
                        throw new IllegalArgumentException("Coordinate outside PA extract area");
                    }
                    if (last != null && NavigationRoute.meters(last, p) >= 0.25) index.add(new Road(hazard, last, p));
                    last = p;
                }
            }
            if (index.grid.isEmpty()) throw new IllegalArgumentException("Empty clearance file");
        } catch (IllegalArgumentException error) {
            throw new IOException("The bundled clearance file is invalid. Route preview was stopped.");
        }
        return index;
    }

    private void add(Road road) {
        int x0 = cell(Math.min(road.a.lng, road.b.lng) - 0.00022);
        int x1 = cell(Math.max(road.a.lng, road.b.lng) + 0.00022);
        int y0 = cell(Math.min(road.a.lat, road.b.lat) - 0.00018);
        int y1 = cell(Math.max(road.a.lat, road.b.lat) + 0.00018);
        if ((x1 - x0 + 1L) * (y1 - y0 + 1L) > 2500) throw new IllegalArgumentException("Oversized road segment");
        for (int y = y0; y <= y1; y++) for (int x = x0; x <= x1; x++) {
            grid.computeIfAbsent(key(x, y), unused -> new ArrayList<>()).add(road);
        }
    }

    List<Conflict> conflicts(NavigationRoute route, int truckHeight) {
        Map<String, Conflict> found = new LinkedHashMap<>();
        for (int i = 1; i < route.points.size(); i++) {
            NavigationRoute.Point a = route.points.get(i - 1), b = route.points.get(i);
            double length = route.at(i) - route.at(i - 1);
            if (length < 0.25) continue;
            int count = Math.max(1, (int) Math.ceil(length / 8));
            for (int j = 0; j <= count; j++) {
                double t = (double) j / count;
                NavigationRoute.Point sample = new NavigationRoute.Point(a.lat + t * (b.lat - a.lat),
                        a.lng + t * (b.lng - a.lng));
                List<Road> candidates = grid.get(key(cell(sample.lng), cell(sample.lat)));
                if (candidates == null) continue;
                for (Road road : candidates) {
                    if (road.hazard.inches <= truckHeight + CLEARANCE_BUFFER_INCHES
                            && !found.containsKey(road.hazard.id) && road.matches(sample, a, b)) {
                        found.put(road.hazard.id, new Conflict(road.hazard, sample));
                    }
                }
            }
        }
        return new ArrayList<>(found.values());
    }

    private static int cell(double d) { return (int) Math.floor(d * CELLS_PER_DEGREE); }
    private static long key(int x, int y) { return ((long) x << 32) ^ (y & 0xffffffffL); }

    private static final class Road {
        final Hazard hazard;
        final NavigationRoute.Point a, b;
        Road(Hazard h, NavigationRoute.Point a, NavigationRoute.Point b) {
            this.hazard = h; this.a = a; this.b = b;
        }

        boolean matches(NavigationRoute.Point p, NavigationRoute.Point start, NavigationRoute.Point end) {
            double yScale = NavigationRoute.METERS_PER_LAT_DEGREE;
            double xScale = NavigationRoute.lngScale(p.lat);
            double x = (b.lng - a.lng) * xScale, y = (b.lat - a.lat) * yScale;
            double rx = (end.lng - start.lng) * xScale, ry = (end.lat - start.lat) * yScale;
            double square = x * x + y * y;
            double denominator = Math.sqrt(square * (rx * rx + ry * ry));
            if (denominator == 0 || Math.abs(x * rx + y * ry) < denominator * 0.81915) return false;
            double px = (p.lng - a.lng) * xScale, py = (p.lat - a.lat) * yScale;
            double t = Math.max(0, Math.min(1, (px * x + py * y) / square));
            return Math.hypot(px - t * x, py - t * y) <= MAX_MATCH_METERS;
        }
    }

    static final class Hazard {
        final String id, label;
        final int inches;
        Hazard(String id, String label, int inches) { this.id = id; this.label = label; this.inches = inches; }
        String display() { return label + " (" + inches / 12 + " ft " + inches % 12 + " in mapped)"; }
    }

    static final class Conflict {
        final Hazard hazard;
        final NavigationRoute.Point location;
        Conflict(Hazard hazard, NavigationRoute.Point location) { this.hazard = hazard; this.location = location; }
    }
}
