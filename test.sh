#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
classes="$(mktemp -d)"
trap 'rm -rf "$classes"' EXIT
javac --release 8 -d "$classes" \
    src/io/solaris/truckernav/{TruckProfile,HereTruckParameters,HereHttpStatus}.java tests/TruckProfileTest.java
java -cp "$classes" io.solaris.truckernav.TruckProfileTest
