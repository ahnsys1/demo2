#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$SCRIPT_DIR"

JAR_PATH="target/stt-whisper-jni-1.0.0.jar"

if [[ ! -f "$JAR_PATH" ]]; then
  echo "Sestavuji JAR pomocí Mavenu..." >&2
  mvn -q package -DskipTests
fi

JAVA_OPTS=()
if java --enable-native-access=ALL-UNNAMED -version >/dev/null 2>&1; then
  JAVA_OPTS+=(--enable-native-access=ALL-UNNAMED)
fi

exec java "${JAVA_OPTS[@]}" -jar "$JAR_PATH" "$@"
