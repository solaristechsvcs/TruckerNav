# TruckerNav

Android 8.0+ route previews and an experimental foreground GPS test for
Pennsylvania box trucks. Save loaded height, actual loaded weight, gross
vehicle weight rating (GVWR), and bumper-to-bumper length on the device.
Profiles accept heights up to 16 ft and overall lengths up to 85 ft. Standard
routing is blocked above 13 ft 6 in pending a permit-routing workflow.
Enter the manufacturer's GVWR, not payload capacity. The app rejects an
actual loaded weight greater than the GVWR.

## Try live guidance as a passenger

1. While parked at the beginning of a short route you know, enter your
   Pennsylvania destination in **Plan a trip**. Open **Edit truck profile**
   to enter and save the measured truck details, then tap **Add HERE API key**
   and enter a key with Geocoding and Search and Routing v8 enabled.
2. Tap **Use my location**, grant **Precise** location while using the app,
   and wait for **GPS start ready**. Alternatively, enter a start address.
   For a multi-stop trip, tap **Add optional stop** for each intermediate
   Pennsylvania address. Stops are visited in the order shown, followed
   by the final destination. A trip can have zero intermediate stops.
   Tap **Preview truck route** to see distance, estimated time, route checks,
   and the map. Tap **Show turn list** for all directions or **Start GPS test**
   for live guidance. The live screen
   distinguishes unavailable GPS from a parking-area start or a GPS position
   that doesn't match the mapped road. GPS start confirmed means the phone
   is still near the chosen start; live turns wait for a road match. The test button is shown only for a route
   HERE marks as fully in Pennsylvania and with usable geometry and directions.
3. Keep the app in the foreground. The next maneuver and its distance update
   from Android GPS. If an offline English Android text-to-speech voice is
   installed, it announces approaching turns. If the app loses confidence in
   the position, it withholds turns; it ends on a sustained deviation, signal
   loss, arrival, or when it leaves the foreground. Tap **End GPS test** to
   stop at any time. After a deviation, stop safely before previewing again.

This is an experimental map, text, and voice test, not a production navigation system. It uses
route-only GPS projection, which can confuse parallel roads and intersections.
Do not use it as your only navigation aid. Follow posted signs and permit
conditions. There is no automatic rerouting, background guidance, guaranteed clearance coverage, surveyed curve analysis, or permit routing.

### Replay while parked
After previewing an eligible route, tap **Replay route while parked**. The
app runs the visual countdown and available offline voice using simulated
progress along the HERE route. It neither starts GPS nor makes a new HERE
request. The simulation is clearly labeled and is not a navigation mode.

## Route map

The route preview draws a blue line, with green for the start and red for
the destination. For a live test or replay, the blue dot is progress along
the planned route and the amber dot marks the next maneuver. Live guidance
hides the marker when it cannot match the position. Toggle **Show full
route** / **Follow route** to switch between the trip overview and a close
view of the current part of the route.

The route sketch requires no additional API call. **Load HERE street map**
adds street names and roads via the HERE Map Image API, if enabled for your
key. This is optional and may use your map quota. Follow mode requests map
images in chunks along the planned route, not with raw GPS fixes. Failed
map images do not stop the route line or guidance. If the map fails, share
the status and map request ID shown by the app, not your API key. See [HERE map data
notices](https://legal.here.com/en-gb/terms/general-content-supplier-terms-and-notices).

## Clearance and bend checks

- HERE still calculates truck routes with loaded height, weight, GVWR, and
  length. The app requests up to two alternatives. It discards HERE-reported
  truck restriction violations and requires Pennsylvania state coverage.
- A local height file checks for OSM road geometry near and aligned with the
  HERE route. A matched maximum height at or below the truck's height plus
  two inches is blocked. A parallel road or grade-separated road can still
  be misidentified, and untagged hazards won't be found. The threshold is an
  app planning rule, not an official clearance standard.
- If all candidates hit a clearance in the file, the app requests one
  detour around small areas near the matches and rechecks every returned
  candidate. When none passes, the app doesn't offer guidance.
- Geometry-only bend scoring prefers alternatives with fewer sharp bends
  or turns within a bounded travel-time increase (30%, or three minutes
  for short trips). Where there are pronounced bends it can try one set
  of avoid areas. Those requests can cause a detour or return no route.
  Geometry cannot establish turn radius, lane width, grade, or maneuverability;
  the route can still contain sharp curves.
- For a real trip, check [511PA's low-bridge layer](https://511pa.com/map/page/vehiclerestriction)
  and applicable local sources, and follow posted signs. 511PA's public map is
  a separate reference, not the source of the bundled data.

### Refresh the clearance file

The data file `assets/pa-height.tsv` is a separate ODbL OpenStreetMap extract
dated 2026-12-04; see `assets/PA-CLEARANCE-NOTICE.txt`. It has not been merged
with HERE's database. To regenerate it, download the Pennsylvania PBF from
[Geofabrik](https://download.geofabrik.de/north-america/us/pennsylvania.html),
install Python `osmium`, and run:

```sh
python3 tools/build_pa_clearances.py pennsylvania-latest.osm.pbf assets/pa-height.tsv --date YYYY-MM-DD
bash test.sh
```

Use the PBF's actual replication date and update the asset notice. The
extract uses parseable unconditional `maxheight` and `maxheight:physical`
values on eligible roads and their tagged nodes. Direction-specific,
conditional, missing, and ambiguous measurements are not newly inferred.
The APK uses its bundled snapshot, not a live OSM connection.

## Data and routing

The app sends the entered addresses or explicitly selected GPS start, plus
truck dimensions and weights, to HERE over HTTPS when you preview. If using
GPS, HERE reverse geocoding checks the state but the coordinate, not the
returned address, is used as the route origin. Start locations are not saved
and expire 90 seconds after capture. During guidance, subsequent GPS fixes are
matched locally and are not uploaded.
The API key is used only for the current screen session. The actual loaded
weight is sent as `vehicle[currentWeight]` and GVWR as `vehicle[grossWeight]`.
Route requests use truck mode, ask for directions, geometry, and state spans,
and reject provider restriction violations. HTTP errors identify the affected
step without showing the key, addresses, or full provider response.

## Build the debug APK

Use a JDK, Android SDK Platform 35, Android SDK Build Tools 35.0.0, and the
`zip` command. Export `ANDROID_HOME` to your SDK location and run
`bash build.sh`. The script generates and verifies
`out/TruckerNav-debug.apk`. Keep `out/debug.keystore` private and reuse it
when building updates for installs signed with that key.

## Tests

Run `bash test.sh` with a JDK. Tests cover HERE request settings, profile
boundaries, HTTP diagnostics, polyline decoding, and synthetic GPS replay.
Set `JSON_JAR` to a JVM copy of org.json to also run the HERE response
parser fixtures. Neither suite needs an API key. They do not replace testing
with a phone, a live route, and a known posted restriction.
