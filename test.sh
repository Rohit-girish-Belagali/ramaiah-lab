#!/bin/sh
# Compiles and runs the end-to-end tests. Optional argument: mac | docker
set -eu
cd "$(dirname "$0")"
for candidate in "${JAVA_HOME:-}" /opt/homebrew/opt/openjdk@17 /opt/homebrew/opt/openjdk /usr/local/opt/openjdk@17; do
    if [ -n "$candidate" ] && [ -x "$candidate/bin/javac" ]; then JDK="$candidate/bin/"; break; fi
done
JDK="${JDK:-}"
rm -rf build/test && mkdir -p build/test
find src/codelab/common src/codelab/judge src/codelab/analysis src/codelab/server src/codelab/mail test -name '*.java' ! -name Snapshots.java > build/test-sources.txt
find src/codelab/client -maxdepth 1 -name '*.java' >> build/test-sources.txt
sed 's/.*/"&"/' build/test-sources.txt > build/test-sources.quoted
"${JDK}javac" --release 17 -encoding UTF-8 -d build/test @build/test-sources.quoted
exec "${JDK}java" -cp build/test codelab.Tests "$@"
