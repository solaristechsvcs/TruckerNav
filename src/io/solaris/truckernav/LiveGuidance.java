package io.solaris.truckernav;

import android.content.Context;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.media.AudioAttributes;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.speech.tts.TextToSpeech;
import android.speech.tts.Voice;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.TimeUnit;

final class LiveGuidance implements LocationListener {
    interface Display {
        void show(String instruction);
        void routePosition(double meters, int nextPoint);
        void ended(String message);
    }

    private final LocationManager locations;
    private final Context context;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final RouteProgress progress;
    private final Display display;
    private TextToSpeech voice;
    private boolean speechReady, closed;
    private long lastFresh;
    private int spokenTurn = -1, spokenStage;
    private boolean receivedFix;
    private boolean replay;
    private long replayStarted;
    private long lastProcessedFix = Long.MIN_VALUE;
    private static final double REPLAY_METERS_PER_SECOND = 24;
    private final Runnable playback = new Runnable() {
        @Override public void run() {
            if (closed) return;
            double meters = (SystemClock.elapsedRealtime() - replayStarted) / 1000.0 * REPLAY_METERS_PER_SECOND;
            render(progress.replayAt(meters), REPLAY_METERS_PER_SECOND);
            if (!closed) main.postDelayed(this, 250);
        }
    };
    private final Runnable watchdog = new Runnable() {
        @Override public void run() {
            if (closed) return;
            long idle = SystemClock.elapsedRealtime() - lastFresh;
            if (idle > (receivedFix ? 12000 : 45000)) {
                finish("No usable GPS signal. Stop safely before trying again.");
                return;
            }
            if (receivedFix && idle > 5000) {
                quiet();
                display.routePosition(Double.NaN, -1);
                display.show("Guidance paused: waiting for GPS.");
            }
            main.postDelayed(this, 1000);
        }
    };

    LiveGuidance(Context context, NavigationRoute route, StartFix start, Display display) {
        this.context = context;
        this.locations = (LocationManager) context.getSystemService(Context.LOCATION_SERVICE);
        this.progress = new RouteProgress(route, start);
        this.display = display;
    }

    void start() {
        boolean available = false;
        if (Build.VERSION.SDK_INT >= 31) available = listen(LocationManager.FUSED_PROVIDER);
        available |= listen(LocationManager.GPS_PROVIDER);
        if (!available) available = listen(LocationManager.NETWORK_PROVIDER);
        if (!available) {
            finish("GPS is unavailable. Turn on Location and check Precise location permission.");
            return;
        }
        display.show("Waiting for precise GPS…");
        lastFresh = SystemClock.elapsedRealtime();
        main.postDelayed(watchdog, 1000);
        startSpeech();
    }

    void startReplay() {
        replay = true;
        display.show("Preparing simulated guidance…");
        startSpeech();
        replayStarted = SystemClock.elapsedRealtime() + 2500;
        main.postDelayed(playback, 2500);
    }

    private boolean listen(String provider) {
        if (locations == null) return false;
        try {
            if (!locations.isProviderEnabled(provider)) return false;
            locations.requestLocationUpdates(provider, 1000L, 0f, this, Looper.getMainLooper());
            return true;
        } catch (SecurityException | IllegalArgumentException error) {
            return false;
        }
    }

    private void startSpeech() {
        voice = new TextToSpeech(context.getApplicationContext(), state -> main.post(() -> {
            if (closed || state != TextToSpeech.SUCCESS || voice == null) return;
            Set<Voice> voices = voice.getVoices();
            if (voices == null) return;
            Voice fallback = null;
            for (Voice candidate : voices) {
                if (candidate.isNetworkConnectionRequired() || !"en".equals(candidate.getLocale().getLanguage())
                        || (candidate.getFeatures() != null
                                && candidate.getFeatures().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED))) {
                    continue;
                }
                if (fallback == null || "US".equals(candidate.getLocale().getCountry())) fallback = candidate;
            }
            if (fallback == null) return;
            voice.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
            speechReady = voice.setVoice(fallback) == TextToSpeech.SUCCESS;
        }));
    }

    @Override public void onLocationChanged(Location location) {
        if (closed || replay) return;
        long now = SystemClock.elapsedRealtime();
        long fixTime = TimeUnit.NANOSECONDS.toMillis(location.getElapsedRealtimeNanos());
        long age = now - fixTime;
        if (age > 4500 || age < -500 || !location.hasAccuracy() || location.getAccuracy() > 25
                || location.getAccuracy() <= 0) {
            if (receivedFix && now - lastFresh < 3000) return; // Don't let a weaker provider erase a good fix.
            quiet();
            display.routePosition(Double.NaN, -1);
            display.show("Guidance paused: waiting for a fresh, accurate GPS fix.");
            return;
        }
        if (receivedFix && fixTime - lastProcessedFix < 650) return;
        lastProcessedFix = fixTime;
        receivedFix = true;
        lastFresh = now;
        double speed = location.hasSpeed() ? location.getSpeed() : 0;
        double heading = speed >= 2.5 && location.hasBearing()
                && (!location.hasBearingAccuracy() || location.getBearingAccuracyDegrees() <= 40)
                ? location.getBearing() : Double.NaN;
        render(progress.fix(new NavigationRoute.Point(location.getLatitude(),
                location.getLongitude()), location.getAccuracy(), heading, speed, now), speed);
    }

    private void render(RouteProgress.Update update, double speed) {
        if (update.stop) {
            finish(update.status);
        } else if (update.status != null) {
            quiet();
            display.routePosition(Double.NaN, -1);
            display.show(update.status);
        } else if (update.arrived) {
            finish(replay ? "Route replay complete." : "Arrived near the destination. The GPS test has ended.");
        } else {
            display.routePosition(update.routeMeters, update.turn.index);
            String distance = distanceLabel(update.meters);
            display.show("Next: " + distance + "\n\n" + update.turn.instruction
                    + (speechReady ? "" : "\n\nVoice needs an installed offline English Android voice."));
            announce(update, speed, distance);
        }
    }

    private void announce(RouteProgress.Update update, double speed, String distance) {
        if (!speechReady || "arrive".equals(update.turn.kind) || speed < 1.5 || update.meters <= 0) return;
        if (spokenTurn != update.turnId) {
            spokenTurn = update.turnId;
            spokenStage = 0;
        }
        double early = Math.max(110, Math.min(450, speed * 13));
        double late = Math.max(28, Math.min(140, speed * 4));
        int stage = update.meters <= late ? 2 : update.meters <= early ? 1 : 0;
        if (stage > spokenStage) {
            spokenStage = stage;
            String words = (replay ? "Replay. " : "") + (update.meters >= 16 ? "In " + distance + ", " : "") + update.turn.instruction;
            voice.speak(words, TextToSpeech.QUEUE_FLUSH, null, "turn-" + spokenTurn + "-" + stage);
        }
    }

    private static String distanceLabel(double meters) {
        double feet = meters * 3.280839895;
        if (feet >= 1000) return String.format(Locale.US, "%.1f miles", feet / 5280);
        if (feet < 25) return "nearby";
        return Math.round(feet / 25) * 25 + " feet";
    }

    private void quiet() { if (voice != null) voice.stop(); }

    private void finish(String message) {
        stop();
        display.ended(message);
    }

    void stop() {
        if (closed) return;
        closed = true;
        main.removeCallbacksAndMessages(null);
        if (!replay && locations != null) locations.removeUpdates(this);
        if (voice != null) {
            quiet();
            voice.shutdown();
        }
    }

    @Override public void onProviderDisabled(String provider) {
        if (!closed && Build.VERSION.SDK_INT >= 28 && locations != null && !locations.isLocationEnabled()) {
            finish("GPS is off. Stop safely and turn location on before trying again.");
        }
    }
    @Override public void onProviderEnabled(String provider) {}
    @Override public void onStatusChanged(String provider, int status, Bundle extras) {}
}
