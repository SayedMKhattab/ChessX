#!/usr/bin/env bash
set -euo pipefail

APP_HOME="$(cd "$(dirname "$0")" && pwd)"
WRAPPER_JAR="$APP_HOME/gradle/wrapper/gradle-wrapper.jar"

if [ -f "$WRAPPER_JAR" ]; then
    exec java -Xmx2048m -jar "$WRAPPER_JAR" "$@"
elif command -v gradle >/dev/null 2>&1; then
    exec gradle --no-daemon "$@"
else
    echo "ERROR: Neither gradle/wrapper/gradle-wrapper.jar nor system 'gradle' was found."
    echo "Open the project in Android Studio (which initializes Gradle 8.7 automatically) or install Gradle 8.7."
    exit 1
fi
