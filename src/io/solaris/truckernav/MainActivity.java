package io.solaris.truckernav;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.pm.PackageManager;
import android.view.View;
import android.view.WindowManager;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.InputType;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends Activity {
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final ExecutorService mapWorker = Executors.newSingleThreadExecutor();
    private LinearLayout content;
    private TextView result, routeOverview, routeDetails, truckSummary;
    private Button truckToggle, keyToggle, detailsToggle;
    private LinearLayout truckFields, keyFields;
    private static final int ACCENT = 0xff88e3ce;
    private static final int MUTED = 0xffb6c9d2;
    private SharedPreferences preferences;
    private EditText heightFeet;
    private EditText heightInches;
    private EditText lengthFeet;
    private EditText lengthInches;
    private EditText loadedWeight;
    private EditText ratedWeight;
    private LinearLayout setupPanel, guidancePanel;
    private ScrollView scroll;
    private Button startGuidance, startReplay, endGuidance;
    private TextView liveResult, guidanceTitle, guidanceNotice;
    private StartFix plannedGpsStart;
    private NavigationRoute plannedRoute;
    private LiveGuidance guidance;
    private boolean guidanceReplay;
    private int inputRevision;
    private static final int GPS_PERMISSION = 17;
    private static final int GPS_START_PERMISSION = 18;
    private StartLocationRequest startLocationRequest;
    private StartFix gpsStart;
    private Button useLocation, useAddress;
    private EditText origin;
    private LinearLayout stopList;
    private final List<EditText> stopFields = new ArrayList<>();
    private TextView locationStatus;
    private LinearLayout previewMapPanel;
    private RouteMapView previewMap, liveMap;
    private Button previewStreet, liveStreet, cameraMode;
    private String plannedMapKey;
    private boolean streetMapsEnabled;
    private ClearanceIndex clearance;

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        preferences = getSharedPreferences("truck", MODE_PRIVATE);
        scroll = new ScrollView(this);
        scroll.setBackgroundColor(Color.rgb(16, 23, 30));
        scroll.setOnApplyWindowInsetsListener((view, insets) -> {
            int top;
            int bottom;
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars()
                        | WindowInsets.Type.displayCutout());
                int keyboard = insets.getInsets(WindowInsets.Type.ime()).bottom;
                view.setPadding(bars.left, bars.top, bars.right, Math.max(bars.bottom, keyboard));
            } else {
                top = insets.getSystemWindowInsetTop();
                bottom = insets.getSystemWindowInsetBottom();
                view.setPadding(0, top, 0, bottom);
            }
            return insets;
        });
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(14), dp(16), dp(24));
        content.setFocusableInTouchMode(true);
        setupPanel = content;
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.addView(setupPanel);
        scroll.addView(root);
        setContentView(scroll);

        text("TruckerNav", 34, true);
        text("Pennsylvania box truck navigation", 15, false).setTextColor(MUTED);

        LinearLayout tripCard = card(setupPanel);
        content = tripCard;
        text("Plan a trip", 23, true);
        origin = field("Starting address", InputType.TYPE_CLASS_TEXT, null);
        origin.setHint("Street, city, PA ZIP");
        useLocation = secondary("Use my location");
        useAddress = secondary("Enter a starting address");
        useAddress.setVisibility(View.GONE);
        locationStatus = text("GPS starts are sent to HERE when you preview.", 13, false);
        locationStatus.setTextColor(MUTED);
        locationStatus.setAccessibilityLiveRegion(TextView.ACCESSIBILITY_LIVE_REGION_POLITE);
        useLocation.setOnClickListener(view -> requestStartLocation());
        useAddress.setOnClickListener(view -> resetGpsStart());
        stopList = column(tripCard);
        content = tripCard;
        secondary("Add optional stop").setOnClickListener(view -> addStop("", true));
        ArrayList<String> savedStops = state == null ? null : state.getStringArrayList("stops");
        if (savedStops != null) {
            for (String address : savedStops) addStop(address, false);
        }
        EditText destination = field("Final destination", InputType.TYPE_CLASS_TEXT, null);
        destination.setHint("Street, city, PA ZIP");

        LinearLayout truckCard = card(setupPanel);
        content = truckCard;
        text("Truck profile", 20, true);
        truckSummary = text("", 14, false);
        truckSummary.setTextColor(MUTED);
        truckToggle = secondary("Edit truck profile");
        truckFields = column(truckCard);
        content = truckFields;
        text("Loaded height", 15, true);
        EditText[] height = dimension("Loaded height", "height");
        heightFeet = height[0];
        heightInches = height[1];
        text("Bumper-to-bumper length (up to 85 ft)", 15, true);
        EditText[] length = dimension("Overall length", "length");
        lengthFeet = length[0];
        lengthInches = length[1];
        content = truckFields;
        loadedWeight = field("Actual loaded weight (lb)", InputType.TYPE_CLASS_NUMBER, "weight");
        ratedWeight = field("Manufacturer’s GVWR (lb)", InputType.TYPE_CLASS_NUMBER, "ratedWeight");
        text("Find the GVWR on the driver-door label.", 13, false).setTextColor(MUTED);
        Button save = button("Save truck profile");
        truckToggle.setOnClickListener(view -> showTruckFields(truckFields.getVisibility() != View.VISIBLE));
        refreshTruckSummary();
        showTruckFields(!preferences.contains("ratedWeight"));

        LinearLayout connectionCard = card(setupPanel);
        content = connectionCard;
        keyToggle = secondary("Add HERE API key");
        keyFields = column(connectionCard);
        content = keyFields;
        EditText key = field("HERE API key",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD, null);
        key.setSaveEnabled(false);
        text("Used for routing and optional street maps. Enter it once each session.", 13, false)
                .setTextColor(MUTED);
        keyFields.setVisibility(View.GONE);
        keyToggle.setOnClickListener(view -> showKeyFields(key, keyFields.getVisibility() != View.VISIBLE));
        content = setupPanel;
        Button plan = button("Preview truck route");
        result = text("", 16, false);
        result.setAccessibilityLiveRegion(TextView.ACCESSIBILITY_LIVE_REGION_POLITE);
        result.setVisibility(View.GONE);
        previewMapPanel = card(setupPanel);
        previewMapPanel.setVisibility(View.GONE);
        content = previewMapPanel;
        text("Route preview", 23, true);
        routeOverview = text("", 16, false);
        TextView previewMapStatus = new TextView(this);
        previewMap = addMap(previewMapStatus, 245);
        previewStreet = secondary("Load HERE street map");
        previewStreet.setOnClickListener(view -> toggleStreetMap());
        mapNotices();
        startGuidance = button("Start GPS test");
        startReplay = secondary("Replay route while parked");
        showGuidanceChoices(false);
        startReplay.setOnClickListener(view -> startGuidanceScreen(true));
        detailsToggle = secondary("Show turn list");
        routeDetails = text("", 16, false);
        routeDetails.setVisibility(View.GONE);
        detailsToggle.setOnClickListener(view -> {
            boolean open = routeDetails.getVisibility() != View.VISIBLE;
            routeDetails.setVisibility(open ? View.VISIBLE : View.GONE);
            detailsToggle.setText(open ? "Hide turn list" : "Show turn list");
        });

        guidancePanel = new LinearLayout(this);
        guidancePanel.setOrientation(LinearLayout.VERTICAL);
        guidancePanel.setPadding(dp(16), dp(14), dp(16), dp(24));
        guidancePanel.setVisibility(View.GONE);
        root.addView(guidancePanel);
        content = guidancePanel;
        guidanceTitle = text("", 27, true);
        guidanceNotice = text("", 15, false);
        liveResult = text("", 28, true);
        liveResult.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        TextView liveMapStatus = new TextView(this);
        liveMap = addMap(liveMapStatus, 290);
        cameraMode = secondary("Show full route");
        cameraMode.setOnClickListener(view -> {
            liveMap.setFollow(!liveMap.follows());
            cameraMode.setText(liveMap.follows() ? "Show full route" : "Follow route");
        });
        liveStreet = secondary("Load HERE street map");
        liveStreet.setOnClickListener(view -> toggleStreetMap());
        endGuidance = button("End test");
        endGuidance.setOnClickListener(view -> stopGuidance("Test ended."));
        content = setupPanel;

        for (EditText field : new EditText[]{heightFeet, heightInches, lengthFeet, lengthInches,
                loadedWeight, ratedWeight, origin, destination, key}) {
            field.addTextChangedListener(new android.text.TextWatcher() {
                @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) {}
                @Override public void onTextChanged(CharSequence text, int start, int before, int count) {
                    tripChanged();
                    if (field != origin && field != destination && field != key) refreshTruckSummary();
                    if (field == key) updateKeyLabel(key);
                }
                @Override public void afterTextChanged(android.text.Editable text) {}
            });
        }
        startGuidance.setOnClickListener(view -> {
            if (plannedRoute == null || !plannedRoute.canGuide()) return;
            new AlertDialog.Builder(this).setTitle("Start experimental GPS test?")
                    .setMessage("Test as a passenger on a known route. The app keeps your live GPS fixes on this phone, "
                            + "gives no background guidance, and stops rather than rerouting if you leave the route. "
                            + "Never use this test as your only navigation aid.")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Start test", (dialog, which) -> requestGuidance()).show();
        });

        save.setOnClickListener(view -> {
            try {
                TruckProfile truck = profile();
                preferences.edit().putInt("heightFeet", truck.heightInches / 12)
                        .putInt("heightInches", truck.heightInches % 12)
                        .putInt("lengthFeet", truck.lengthInches / 12)
                        .putInt("lengthInches", truck.lengthInches % 12)
                        .putInt("weight", truck.loadedPounds)
                        .putInt("ratedWeight", truck.ratedPounds).apply();
                refreshTruckSummary();
                showTruckFields(false);
                hideKeyboard();
                String message = truck.requiresHeightPermit()
                        ? "Profile saved. A permit route is required above 13 ft 6 in."
                        : "Truck profile saved.";
                android.widget.Toast.makeText(this, message, android.widget.Toast.LENGTH_LONG).show();
            } catch (IllegalArgumentException error) {
                android.widget.Toast.makeText(this, error.getMessage(), android.widget.Toast.LENGTH_LONG).show();
            }
        });
        plan.setOnClickListener(view -> {
            plannedRoute = null;
            clearPreviewMap();
            showGuidanceChoices(false);
            try {
                if (startLocationRequest != null) {
                    throw new IllegalArgumentException("Wait for the phone to find your starting location.");
                }
                StartFix selectedStart = gpsStart;
                if (selectedStart != null && !selectedStart.usableForPreview(SystemClock.elapsedRealtime())) {
                    throw new IllegalArgumentException("GPS start is stale. Tap Refresh my location before previewing.");
                }
                TruckProfile truck;
                try {
                    truck = profile();
                } catch (IllegalArgumentException error) {
                    showTruckFields(true);
                    throw error;
                }
                if (truck.requiresHeightPermit()) {
                    throw new IllegalArgumentException("Above 13 ft 6 in. Use your approved permit route.");
                }
                String start = value(origin);
                String end = value(destination);
                String credential = value(key);
                if (selectedStart == null && start.isEmpty()) {
                    origin.requestFocus();
                    throw new IllegalArgumentException("Choose a GPS start or enter a starting address.");
                }
                if (end.isEmpty()) {
                    destination.requestFocus();
                    throw new IllegalArgumentException("Enter a Pennsylvania destination address.");
                }
                if (credential.isEmpty()) {
                    showKeyFields(key, true);
                    throw new IllegalArgumentException("Enter your HERE API key to preview the route.");
                }
                List<String> stops = new ArrayList<>();
                for (int i = 0; i < stopFields.size(); i++) {
                    EditText field = stopFields.get(i);
                    String address = value(field);
                    if (address.isEmpty()) {
                        field.requestFocus();
                        throw new IllegalArgumentException("Enter an address for stop " + (i + 1)
                                + " or remove it.");
                    }
                    stops.add(address);
                }
                showTruckFields(false);
                showKeyFields(key, false);
                hideKeyboard();
                final int requestRevision = inputRevision;
                plan.setEnabled(false);
                plan.setText("Checking route…");
                showStatus("Checking truck restrictions and comparing route bends…");
                worker.execute(() -> {
                    String message;
                    NavigationRoute route = null;
                    try {
                        if (clearance == null) {
                            try (InputStreamReader data = new InputStreamReader(
                                    getAssets().open("pa-height.tsv"), StandardCharsets.UTF_8)) {
                                clearance = ClearanceIndex.read(data);
                            } catch (IOException error) {
                                throw new IOException("The bundled clearance file could not be loaded. Preview stopped.");
                            }
                        }
                        route = HereRouting.preview(start, selectedStart, stops, end, truck, credential, clearance);
                        message = route.preview + (route.pennsylvania && !route.canGuide()
                                ? "\n\nGPS test unavailable for these directions." : "");
                    } catch (IOException error) {
                        message = error.getClass() == IOException.class
                                ? error.getMessage() : "Could not reach the routing service. Check your connection.";
                    } catch (Exception error) {
                        message = "The routing service returned an unreadable response.";
                    }
                    String preview = message;
                    NavigationRoute completedRoute = route;
                    runOnUiThread(() -> {
                        if (!isDestroyed()) {
                            plan.setEnabled(true);
                            plan.setText("Preview truck route");
                            boolean current = requestRevision == inputRevision;
                            plannedRoute = current ? completedRoute : null;
                            plannedGpsStart = plannedRoute == null ? null : selectedStart;
                            if (plannedRoute != null) {
                                plannedMapKey = credential;
                                previewMapPanel.setVisibility(View.VISIBLE);
                                previewMap.setRoute(plannedRoute, false);
                                updateStreetButtons();
                            }
                            showGuidanceChoices(plannedRoute != null && plannedRoute.canGuide());
                            if (plannedRoute != null) {
                                showRouteDetails(preview);
                                showStatus("");
                            } else {
                                showStatus(current ? preview : "Trip details changed. Preview the route again.");
                            }
                            View completed = plannedRoute == null ? result : previewMapPanel;
                            completed.post(() -> completed.requestRectangleOnScreen(new android.graphics.Rect(0, 0, 1, dp(48))));
                        }
                    });
                });
            } catch (IllegalArgumentException error) {
                showStatus(error.getMessage());
            }
        });
    }

    private void addStop(String address, boolean focus) {
        LinearLayout previous = content;
        LinearLayout row = column(stopList);
        content = row;
        EditText field = field("Stop " + (stopFields.size() + 1), InputType.TYPE_CLASS_TEXT, null);
        field.setSaveEnabled(false);
        field.setHint("Street, city, PA ZIP");
        field.setText(address);
        stopFields.add(field);
        Button remove = secondary("Remove stop");
        remove.setOnClickListener(view -> {
            stopFields.remove(field);
            stopList.removeView(row);
            numberStops();
            tripChanged();
        });
        field.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence text, int start, int before, int count) {
                tripChanged();
            }
            @Override public void afterTextChanged(android.text.Editable text) {}
        });
        content = previous;
        numberStops();
        if (focus) {
            tripChanged();
            field.requestFocus();
        }
    }

    private void numberStops() {
        for (int i = 0; i < stopFields.size(); i++) {
            LinearLayout row = (LinearLayout) stopList.getChildAt(i);
            ((TextView) row.getChildAt(0)).setText("Stop " + (i + 1));
            ((Button) row.getChildAt(2)).setContentDescription("Remove stop " + (i + 1));
        }
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        ArrayList<String> stops = new ArrayList<>();
        for (EditText field : stopFields) stops.add(value(field));
        state.putStringArrayList("stops", stops);
    }

    private void tripChanged() {
        inputRevision++;
        if (plannedRoute != null) {
            plannedRoute = null;
            clearPreviewMap();
            showGuidanceChoices(false);
            showStatus("Trip details changed. Preview the route again.");
        }
    }

    private void requestStartLocation() {
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            findStartLocation();
        } else {
            requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION}, GPS_START_PERMISSION);
        }
    }

    private void findStartLocation() {
        resetGpsStart();
        useLocation.setEnabled(false);
        locationStatus.setText("Getting your current location…");
        startLocationRequest = new StartLocationRequest(this, (fix, message) -> {
            startLocationRequest = null;
            useLocation.setEnabled(true);
            if (fix == null) {
                locationStatus.setText(message);
                return;
            }
            gpsStart = fix;
            origin.setEnabled(false);
            useLocation.setText("Refresh my location");
            useAddress.setVisibility(View.VISIBLE);
            locationStatus.setText("GPS start ready (accuracy about "
                    + Math.round(fix.accuracy * 3.28084) + " ft). Tap Preview truck route to send it to HERE.");
            tripChanged();
        });
        startLocationRequest.start();
    }

    private void resetGpsStart() {
        if (startLocationRequest != null) startLocationRequest.cancel();
        startLocationRequest = null;
        gpsStart = null;
        origin.setEnabled(true);
        useLocation.setEnabled(true);
        useLocation.setText("Use my location");
        useAddress.setVisibility(View.GONE);
        locationStatus.setText("If selected, your GPS start is sent to HERE when you preview the route.");
        tripChanged();
    }

    private void requestGuidance() {
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            startGps();
        } else {
            requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION}, GPS_PERMISSION);
        }
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode == GPS_START_PERMISSION) {
            if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                findStartLocation();
            } else {
                locationStatus.setText("Use Precise location while testing, or enter a start address.");
            }
            return;
        }
        if (requestCode != GPS_PERMISSION) return;
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            startGps();
        } else {
            showStatus("The GPS test needs precise location while the app is open.");
        }
    }

    private RouteMapView addMap(TextView status, int heightDp) {
        RouteMapView map = new RouteMapView(this, mapWorker, status::setText);
        content.addView(map, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(heightDp)));
        status.setTextSize(12);
        status.setTextColor(Color.rgb(192, 211, 221));
        status.setPadding(0, dp(6), 0, dp(3));
        content.addView(status);
        return map;
    }

    private void mapNotices() {
        TextView notice = text("HERE map data notices", 12, false);
        android.text.SpannableString linked = new android.text.SpannableString(notice.getText());
        linked.setSpan(new android.text.style.URLSpan(
                "https://legal.here.com/en-gb/terms/general-content-supplier-terms-and-notices"),
                0, linked.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        notice.setText(linked);
        notice.setMovementMethod(android.text.method.LinkMovementMethod.getInstance());
    }

    private void toggleStreetMap() {
        if (plannedRoute == null || plannedMapKey == null) return;
        if (streetMapsEnabled) {
            applyStreetMap(false);
        } else {
            new AlertDialog.Builder(this).setTitle("Load HERE street map?")
                    .setMessage("Street maps use your HERE key and its map quota. Follow view requests map images "
                            + "around sections of the planned route. Your live GPS readings stay on the phone.")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Load map", (dialog, which) -> applyStreetMap(true)).show();
        }
    }

    private void applyStreetMap(boolean enabled) {
        if (plannedRoute == null) return;
        streetMapsEnabled = enabled;
        updateStreetButtons();
        RouteMapView current = guidance == null ? previewMap : liveMap;
        current.setStreetKey(enabled ? plannedMapKey : null);
    }

    private void updateStreetButtons() {
        String label = streetMapsEnabled ? "Hide HERE street map" : "Load HERE street map";
        previewStreet.setText(label);
        liveStreet.setText(label);
    }

    private void clearPreviewMap() {
        previewMapPanel.setVisibility(View.GONE);
        previewMap.setRoute(null, false);
        plannedMapKey = null;
        streetMapsEnabled = false;
    }

    private void showGuidanceChoices(boolean visible) {
        int visibility = visible ? View.VISIBLE : View.GONE;
        startGuidance.setVisibility(visibility);
        startReplay.setVisibility(visibility);
    }

    private void startGps() {
        startGuidanceScreen(false);
    }

    private void startGuidanceScreen(boolean replay) {
        if (guidance != null || plannedRoute == null || !plannedRoute.canGuide()) return;
        hideKeyboard();
        guidanceReplay = replay;
        setupPanel.setVisibility(View.GONE);
        liveResult.setText("");
        guidanceTitle.setText(replay ? "TruckerNav · Route replay" : "TruckerNav · GPS test");
        guidanceNotice.setText(replay ? "Simulation only. Keep parked. Directions are not based on your location."
                : "Test as a passenger on a known route. Follow posted signs. Keep this screen open; no automatic rerouting.");
        endGuidance.setText(replay ? "End replay" : "End GPS test");
        guidancePanel.setVisibility(View.VISIBLE);
        liveMap.setRoute(plannedRoute, true);
        cameraMode.setText("Show full route");
        updateStreetButtons();
        if (streetMapsEnabled && plannedMapKey != null) liveMap.setStreetKey(plannedMapKey);
        scroll.post(() -> scroll.scrollTo(0, 0));
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        StartFix start = !replay && plannedGpsStart != null
                && plannedGpsStart.usableForPreview(SystemClock.elapsedRealtime()) ? plannedGpsStart : null;
        guidance = new LiveGuidance(this, plannedRoute, start, new LiveGuidance.Display() {
            @Override public void show(String instruction) {
                if (!instruction.contentEquals(liveResult.getText())) liveResult.setText(instruction);
            }
            @Override public void routePosition(double meters, int nextPoint) { liveMap.position(meters, nextPoint); }
            @Override public void ended(String message) { stopGuidance(message); }
        });
        if (replay) guidance.startReplay();
        else guidance.start();
    }

    private void stopGuidance(String message) {
        if (guidance != null) guidance.stop();
        guidance = null;
        liveMap.setRoute(null, false);
        if (!guidanceReplay) {
            plannedRoute = null;
            plannedGpsStart = null;
            clearPreviewMap();
        } else if (streetMapsEnabled && plannedMapKey != null) {
            previewMap.setStreetKey(plannedMapKey);
        } else {
            previewMap.setStreetKey(null);
        }
        guidanceReplay = false;
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        guidancePanel.setVisibility(View.GONE);
        setupPanel.setVisibility(View.VISIBLE);
        showGuidanceChoices(plannedRoute != null && plannedRoute.canGuide());
        showStatus(message);
        result.post(() -> result.requestRectangleOnScreen(new android.graphics.Rect(0, 0, 1, dp(44))));
    }

    @Override protected void onPause() {
        if (startLocationRequest != null) resetGpsStart();
        if (guidance != null) stopGuidance("Test ended when the app left the foreground. Preview again to restart.");
        super.onPause();
    }

    private TruckProfile profile() {
        try {
            return new TruckProfile(Integer.parseInt(value(heightFeet)), optionalInches(heightInches),
                    Integer.parseInt(value(lengthFeet)), optionalInches(lengthInches),
                    Integer.parseInt(value(loadedWeight)), Integer.parseInt(value(ratedWeight)));
        } catch (NumberFormatException error) {
            throw new IllegalArgumentException("Enter whole numbers for height, overall length, actual loaded weight, and GVWR.");
        }
    }

    private static int optionalInches(EditText field) {
        String text = value(field);
        return text.isEmpty() ? 0 : Integer.parseInt(text);
    }

    private static String value(EditText field) {
        return field.getText().toString().trim();
    }

    private void showStatus(String message) {
        result.setText(message);
        result.setVisibility(message.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private void showRouteDetails(String preview) {
        int start = preview.indexOf("\n• ");
        int end = start < 0 ? -1 : preview.indexOf("\n\n", start);
        String notices = start < 0 ? preview : preview.substring(0, start).trim();
        if (end >= 0) notices += preview.substring(end);
        routeOverview.setText(notices);
        routeDetails.setText(start < 0 ? "" : preview.substring(start, end < 0 ? preview.length() : end).trim());
        routeDetails.setVisibility(View.GONE);
        detailsToggle.setVisibility(start < 0 ? View.GONE : View.VISIBLE);
        detailsToggle.setText("Show turn list");
    }

    private void showTruckFields(boolean open) {
        truckFields.setVisibility(open ? View.VISIBLE : View.GONE);
        truckToggle.setText(open ? "Hide truck profile" : "Edit truck profile");
    }

    private void refreshTruckSummary() {
        try {
            TruckProfile truck = profile();
            truckSummary.setText(String.format(java.util.Locale.US,
                    "%d ft %d in high · %d ft %d in long\n%,d lb loaded · %,d lb GVWR%s",
                    truck.heightInches / 12, truck.heightInches % 12, truck.lengthInches / 12,
                    truck.lengthInches % 12, truck.loadedPounds, truck.ratedPounds,
                    truck.requiresHeightPermit() ? "\nPermit route required" : ""));
        } catch (IllegalArgumentException error) {
            truckSummary.setText("Enter height, overall length, loaded weight, and GVWR.");
        }
    }

    private void showKeyFields(EditText key, boolean open) {
        keyFields.setVisibility(open ? View.VISIBLE : View.GONE);
        updateKeyLabel(key);
        if (open) key.requestFocus();
    }

    private void updateKeyLabel(EditText key) {
        keyToggle.setText(keyFields.getVisibility() == View.VISIBLE ? "Hide HERE settings"
                : value(key).isEmpty() ? "Add HERE API key" : "Edit HERE API key");
    }

    private void hideKeyboard() {
        ((android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE))
                .hideSoftInputFromWindow(scroll.getWindowToken(), 0);
    }

    private LinearLayout column(LinearLayout parent) {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        parent.addView(panel);
        return panel;
    }

    private LinearLayout card(LinearLayout parent) {
        LinearLayout panel = column(parent);
        LinearLayout.LayoutParams layout = new LinearLayout.LayoutParams(-1, -2);
        layout.topMargin = dp(12);
        panel.setLayoutParams(layout);
        panel.setPadding(dp(14), dp(5), dp(14), dp(12));
        android.graphics.drawable.GradientDrawable background = new android.graphics.drawable.GradientDrawable();
        background.setColor(0xff1c2a34);
        background.setCornerRadius(dp(16));
        panel.setBackground(background);
        return panel;
    }

    private EditText[] dimension(String label, String key) {
        LinearLayout group = new LinearLayout(this);
        content.addView(group);
        LinearLayout feet = column(group);
        LinearLayout inches = column(group);
        LinearLayout.LayoutParams feetWidth = new LinearLayout.LayoutParams(0, -2, 1);
        feetWidth.rightMargin = dp(9);
        feet.setLayoutParams(feetWidth);
        inches.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
        content = feet;
        EditText ft = field("Feet", InputType.TYPE_CLASS_NUMBER, key + "Feet");
        ft.setContentDescription(label + " in feet");
        content = inches;
        EditText in = field("Inches", InputType.TYPE_CLASS_NUMBER, key + "Inches");
        in.setContentDescription(label + " in inches");
        content = truckFields;
        return new EditText[]{ft, in};
    }

    private Button secondary(String label) {
        Button button = button(label);
        button.setTextColor(0xffe9f0f4);
        button.setBackgroundTintList(ColorStateList.valueOf(0xff324653));
        return button;
    }

    private TextView text(String value, int size, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextColor(Color.rgb(233, 240, 244));
        view.setTextSize(size);
        view.setPadding(0, dp(10), 0, dp(4));
        if (bold) {
            view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        }
        content.addView(view);
        return view;
    }

    private EditText field(String label, int type, String savedKey) {
        TextView caption = text(label, 14, false);
        EditText field = new EditText(this);
        field.setId(android.view.View.generateViewId());
        caption.setLabelFor(field.getId());
        field.setSingleLine(true);
        field.setInputType(type);
        field.setTextColor(Color.WHITE);
        field.setBackgroundTintList(ColorStateList.valueOf(Color.rgb(113, 154, 165)));
        if (savedKey != null && preferences.contains(savedKey)) {
            field.setText(String.valueOf(preferences.getInt(savedKey, 0)));
        }
        content.addView(field);
        return field;
    }

    private Button button(String label) {
        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        button.setMinHeight(dp(52));
        button.setTextColor(Color.rgb(12, 27, 31));
        button.setBackgroundTintList(ColorStateList.valueOf(ACCENT));
        content.addView(button);
        return button;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onDestroy() {
        previewMap.setRoute(null, false);
        liveMap.setRoute(null, false);
        mapWorker.shutdownNow();
        worker.shutdownNow();
        super.onDestroy();
    }
}
