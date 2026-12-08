#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$SCRIPT_DIR"

JAR_PATH="target/stt-app-1.0.0.jar"

if [[ ! -f "$JAR_PATH" ]]; then
  echo "Sestavuji JAR pomocí Mavenu..." >&2
  mvn -q package -DskipTests
fi

if [[ -x ".venv/bin/python" ]]; then
  export STT_PYTHON="${STT_PYTHON:-$SCRIPT_DIR/.venv/bin/python}"
fi

exec java -jar "$JAR_PATH" "$@"
