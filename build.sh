#!/bin/sh
# Builds dist/codelab.jar. Needs a JDK 17 or newer.
set -eu
cd "$(dirname "$0")"

for candidate in "${JAVA_HOME:-}" /opt/homebrew/opt/openjdk@17 /opt/homebrew/opt/openjdk /usr/local/opt/openjdk@17; do
    if [ -n "$candidate" ] && [ -x "$candidate/bin/javac" ]; then JDK="$candidate/bin/"; break; fi
done
JDK="${JDK:-}"

rm -rf build dist
mkdir -p build/classes dist/lib
cp lib/*.jar dist/lib/
CP="lib/flatlaf-3.5.4.jar:lib/rsyntaxtextarea-3.5.4.jar"

find src -name '*.java' > build/sources.txt
sed 's/.*/"&"/' build/sources.txt > build/sources.quoted
"${JDK}javac" --release 17 -encoding UTF-8 -Xlint:all,-serial,-options -cp "$CP" -d build/classes @build/sources.quoted

printf 'Main-Class: codelab.Main\nClass-Path: lib/flatlaf-3.5.4.jar lib/rsyntaxtextarea-3.5.4.jar\n' > build/manifest.txt
"${JDK}jar" --create --file dist/codelab.jar --manifest build/manifest.txt -C build/classes .
echo "Built dist/codelab.jar"
