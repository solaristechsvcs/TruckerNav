package io.solaris.truckernav;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

final class NavigationRoute {
    static final double METERS_PER_LAT_DEGREE = 111195.0;
    final String preview;
    final List<Point> points;
    final List<Turn> turns;
    final boolean pennsylvania;
    final long seconds;
    private final double[] distance;

    NavigationRoute(String preview, List<Point> points, List<Turn> turns, boolean pennsylvania) {
        this(preview, points, turns, pennsylvania, 0);
    }

    NavigationRoute(String preview, List<Point> points, List<Turn> turns, boolean pennsylvania, long seconds) {
        if (points.size() < 2) throw new IllegalArgumentException("Route geometry is missing.");
        this.preview = preview;
        this.points = Collections.unmodifiableList(new ArrayList<>(points));
        this.turns = Collections.unmodifiableList(new ArrayList<>(turns));
        this.pennsylvania = pennsylvania;
        this.seconds = seconds;
        distance = new double[points.size()];
        for (int i = 1; i < points.size(); i++) {
            distance[i] = distance[i - 1] + meters(points.get(i - 1), points.get(i));
        }
        int previous = -1;
        for (Turn turn : turns) {
            if (turn.index < previous || turn.index < 0 || turn.index >= points.size()) {
                throw new IllegalArgumentException("Route has an invalid turn position.");
            }
            previous = turn.index;
        }
    }

    double at(int i) { return distance[i]; }
    double length() { return distance[distance.length - 1]; }

    Point pointAt(double meters) {
        if (meters <= 0) return points.get(0);
        if (meters >= length()) return points.get(points.size() - 1);
        int lo = 1, hi = points.size() - 1;
        while (lo < hi) {
            int mid = (lo + hi) / 2;
            if (at(mid) < meters) lo = mid + 1;
            else hi = mid;
        }
        Point a = points.get(lo - 1), b = points.get(lo);
        double t = (meters - at(lo - 1)) / (at(lo) - at(lo - 1));
        return new Point(a.lat + (b.lat - a.lat) * t, a.lng + (b.lng - a.lng) * t);
    }

    boolean canGuide() {
        return pennsylvania && !turns.isEmpty() && length() >= 25
                && "arrive".equals(turns.get(turns.size() - 1).kind)
                && length() - at(turns.get(turns.size() - 1).index) < 12;
    }

    static double meters(Point a, Point b) {
        return Math.hypot((b.lat - a.lat) * METERS_PER_LAT_DEGREE,
                (b.lng - a.lng) * lngScale((a.lat + b.lat) / 2));
    }

    static double lngScale(double latitude) {
        return METERS_PER_LAT_DEGREE * Math.cos(Math.toRadians(latitude));
    }

    static final class Point {
        final double lat;
        final double lng;
        Point(double lat, double lng) {
            if (!Double.isFinite(lat) || !Double.isFinite(lng) || Math.abs(lat) > 90 || Math.abs(lng) > 180) {
                throw new IllegalArgumentException("Invalid route coordinate.");
            }
            this.lat = lat;
            this.lng = lng;
        }
    }

    static final class Turn {
        final int index;
        final String kind;
        final String instruction;
        Turn(int index, String kind, String instruction) {
            this.index = index;
            this.kind = kind;
            this.instruction = instruction;
        }
    }
}
