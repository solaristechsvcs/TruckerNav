# TruckerNav

Android 8.0+ route preview for Pennsylvania box trucks. Save the loaded height,
actual loaded weight, gross vehicle weight rating (GVWR), and bumper-to-bumper
length of one truck on the device. Use the manufacturer’s GVWR, not the payload
capacity. The app rejects a loaded weight greater than the GVWR.
Profiles accept heights up to 16 ft and overall lengths up to 26 ft. The app
blocks normal route previews above 13 ft 6 in pending a permit-routing workflow.

To preview a route, enter both full Pennsylvania street addresses and a HERE
API key with Geocoding and Search and Routing v8 access. The app sends the
addresses and relevant truck dimensions to HERE over HTTPS. The trip’s actual
weight is sent as `vehicle[currentWeight]` and the GVWR as `vehicle[grossWeight]`.
It uses the key for
the current screen session only. Standard routing requests use truck mode and
block returned critical notices and vehicle restriction violations.
Route previews request HERE's polyline because it is required for directions.
HTTP errors identify the failed lookup or routing step without showing the API
key, addresses, or raw provider response. For HTTP 400, share the error and HERE
reference if one appears rather than replacing your key.

This build provides a directions list. It does not independently verify
clearance coverage or sharp curves, enforce the state line between endpoints,
or offer live GPS guidance, voice, automatic rerouting, or permit routes.
Follow posted restrictions and use approved permit routes where applicable.

## Build the debug APK

Use a JDK, Android SDK Platform 35, Android SDK Build Tools 35.0.0, and the
`zip` command. Export `ANDROID_HOME` to your SDK location and run
`bash build.sh`. The script generates and verifies
`out/TruckerNav-debug.apk`. Keep `out/debug.keystore` private and reuse it
when building updates for installs signed with that key.

## Run offline regression tests

Run `bash test.sh` with a JDK. It checks the HERE preview parameters,
profile limits, and HTTP diagnostics without a HERE key.
