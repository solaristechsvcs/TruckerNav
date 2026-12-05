package io.solaris.truckernav;

/** Local, route-only projection. An ambiguous or unmatched fix never produces a turn. */
final class RouteProgress {
    private final NavigationRoute route;
    private double progress;
    private long lastMatch = -1;
    private int nextTurn;
    private int missed;

    RouteProgress(NavigationRoute route) {
        this.route = route;
        while (nextTurn < route.turns.size() && "depart".equals(route.turns.get(nextTurn).kind)) nextTurn++;
    }

    Update fix(NavigationRoute.Point point, double accuracy, double heading, double speed, long now) {
        if (!(accuracy > 0 && accuracy <= 25)) return new Update("Waiting for a more accurate GPS fix.");
        if (lastMatch >= 0 && now - lastMatch > 12000) {
            return new Update("GPS was interrupted. Stop safely and preview a new route.", true);
        }
        double lower = lastMatch < 0 ? 0 : Math.max(0, progress - 22);
        double upper = lastMatch < 0 ? 85
                : progress + Math.min(190, 25 + Math.max(11, speed + 8) * Math.max(1, (now - lastMatch) / 1000.0));
        double maxError = Math.max(16, Math.min(33, accuracy * 1.5));
        Match best = match(point, heading, lower, upper, maxError, null);
        if (best == null || match(point, heading, lower, upper, Math.min(maxError, best.error + 6), best) != null) {
            if (lastMatch < 0) return new Update("To begin, be near the route start with a clear GPS signal.");
            if (++missed >= 3) return new Update("Off route or position uncertain. Stop safely and preview a new route.", true);
            return new Update("Guidance paused: checking your position on the route.");
        }
        lastMatch = now;
        missed = 0;
        progress = Math.max(progress, best.distance);
        while (nextTurn < route.turns.size()) {
            NavigationRoute.Turn t = route.turns.get(nextTurn);
            double remaining = route.at(t.index) - progress;
            if (remaining < -7 && nextTurn + 1 < route.turns.size()) {
                nextTurn++;
                continue;
            }
            boolean arrived = nextTurn == route.turns.size() - 1 && "arrive".equals(t.kind)
                    && route.length() - progress <= 17
                    && NavigationRoute.meters(point, route.points.get(route.points.size() - 1)) <= 23;
            return new Update(t, nextTurn, Math.max(0, remaining), arrived);
        }
        return new Update("No further guidance is available.", true);
    }

    private Match match(NavigationRoute.Point fix, double heading, double lower, double upper,
                        double maxError, Match other) {
        int first = 0, last = route.points.size() - 1;
        while (first < last) {
            int mid = (first + last + 1) / 2;
            if (route.at(mid) < lower) first = mid;
            else last = mid - 1;
        }
        Match best = null;
        double xScale = NavigationRoute.lngScale(fix.lat);
        for (int i = first; i + 1 < route.points.size() && route.at(i) <= upper; i++) {
            if (route.at(i + 1) < lower) continue;
            NavigationRoute.Point a = route.points.get(i), b = route.points.get(i + 1);
            double ax = (a.lng - fix.lng) * xScale, ay = (a.lat - fix.lat) * NavigationRoute.METERS_PER_LAT_DEGREE;
            double dx = (b.lng - a.lng) * xScale, dy = (b.lat - a.lat) * NavigationRoute.METERS_PER_LAT_DEGREE;
            double square = dx * dx + dy * dy;
            if (square < 0.01) continue;
            double direction = Math.toDegrees(Math.atan2(dx, dy));
            double angle = Double.isNaN(heading) ? 0 : Math.abs((heading - direction + 540) % 360 - 180);
            if (angle > 80) continue;
            double t = Math.max(0, Math.min(1, -(ax * dx + ay * dy) / square));
            double distance = route.at(i) + t * (route.at(i + 1) - route.at(i));
            if (distance < lower || distance > upper || (other != null && Math.abs(distance - other.distance) < 45)) {
                continue;
            }
            double error = Math.hypot(ax + t * dx, ay + t * dy);
            if (error <= maxError && (best == null || error < best.error)) best = new Match(distance, error);
        }
        return best;
    }

    private static final class Match {
        final double distance, error;
        Match(double distance, double error) { this.distance = distance; this.error = error; }
    }

    static final class Update {
        final String status;
        final NavigationRoute.Turn turn;
        final int turnId;
        final double meters;
        final boolean arrived, stop;

        Update(String status) { this(status, false); }

        Update(String status, boolean stop) {
            this.status = status; this.stop = stop;
            turn = null; meters = 0; turnId = -1; arrived = false;
        }

        Update(NavigationRoute.Turn turn, int id, double meters, boolean arrived) {
            this.turn = turn; this.turnId = id; this.meters = meters; this.arrived = arrived;
            status = null; stop = false;
        }
    }
}
