#!/bin/sh
# Builds CodeLab if needed and opens the demo class (sample data, no real email).
set -eu
cd "$(dirname "$0")"
for candidate in "${JAVA_HOME:-}" /opt/homebrew/opt/openjdk@17 /opt/homebrew/opt/openjdk /usr/local/opt/openjdk@17; do
    if [ -n "$candidate" ] && [ -x "$candidate/bin/java" ]; then JDK="$candidate/bin/"; break; fi
done
JDK="${JDK:-}"
if [ ! -f dist/codelab.jar ] || [ -n "$(find src -newer dist/codelab.jar -name '*.java' | head -1)" ]; then
    ./build.sh
fi
exec "${JDK}java" -jar dist/codelab.jar demo
