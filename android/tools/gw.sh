#!/usr/bin/env bash
# Una sola build Gradle alla volta, anche con più agenti o terminali aperti.
cd "$(dirname "$0")/.." || exit 1
lock=.gradle-agent-lock
until mkdir "$lock" 2>/dev/null; do sleep 3; done
trap 'rmdir "$lock"' EXIT
./gradlew --console=plain "$@"
