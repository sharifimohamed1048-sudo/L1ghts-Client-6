#!/bin/sh
# Fuehrt die Kern-Selbsttests ohne Gradle/Minecraft aus. Benoetigt ein JDK (javac) und Internet fuer die sqlite-jdbc-JAR.
set -e
cd "$(dirname "$0")/.."
mkdir -p build/selftest/lib build/selftest/main build/selftest/test
JAR=build/selftest/lib/sqlite-jdbc.jar
[ -f "$JAR" ] || curl -fL -o "$JAR" https://github.com/xerial/sqlite-jdbc/releases/download/3.47.1.0/sqlite-jdbc-3.47.1.0.jar
javac -d build/selftest/main -cp "$JAR" $(find src/main/java -name '*.java')
javac -d build/selftest/test -cp "build/selftest/main:$JAR" src/test/java/com/l1ghts/client/SelfTest.java
java -cp "build/selftest/test:build/selftest/main:src/main/resources:$JAR" com.l1ghts.client.SelfTest
