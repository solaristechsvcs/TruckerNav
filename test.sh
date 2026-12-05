#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
classes="$(mktemp -d)"
trap 'rm -rf "$classes"' EXIT
javac --release 8 -d "$classes" \
    src/io/solaris/truckernav/{TruckProfile,HereTruckParameters,HereHttpStatus,NavigationRoute,FlexiblePolyline,RouteProgress,StartFix,MapViewport,HereMapRequest}.java tests/{TruckProfileTest,NavigationTest}.java
java -cp "$classes" io.solaris.truckernav.TruckProfileTest
java -cp "$classes" io.solaris.truckernav.NavigationTest
if [[ -n "${JSON_JAR:-}" ]]; then
    javac --release 8 -classpath "$classes:$JSON_JAR" -d "$classes" \
        src/io/solaris/truckernav/HereRouteResponse.java tests/HereRouteResponseTest.java
    java -cp "$classes:$JSON_JAR" io.solaris.truckernav.HereRouteResponseTest
fi
