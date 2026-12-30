#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")"
mkdir -p build/tests
java -m jdk.compiler/com.sun.tools.javac.Main -encoding UTF-8 -d build/tests app/src/main/java/app/timeguard/android/{Policy,WindowRule,Usage}.java tests/PolicyTests.java
java -cp build/tests app.timeguard.android.PolicyTests
