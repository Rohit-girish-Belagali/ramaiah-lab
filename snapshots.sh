#!/bin/sh
# Developer tool: ./snapshots.sh OUTPUT_FOLDER   (run ./build.sh first)
set -eu
cd "$(dirname "$0")"
for candidate in "${JAVA_HOME:-}" /opt/homebrew/opt/openjdk@17 /opt/homebrew/opt/openjdk /usr/local/opt/openjdk@17; do
    if [ -n "$candidate" ] && [ -x "$candidate/bin/javac" ]; then JDK="$candidate/bin/"; break; fi
done
JDK="${JDK:-}"
CP="dist/codelab.jar:lib/flatlaf-3.5.4.jar:lib/rsyntaxtextarea-3.5.4.jar"
rm -rf build/shots && mkdir -p build/shots
"${JDK}javac" --release 17 -encoding UTF-8 -cp "$CP" -d build/shots test/codelab/client/ui/Snapshots.java
exec "${JDK}java" -cp "build/shots:$CP" codelab.client.ui.Snapshots "$1"
