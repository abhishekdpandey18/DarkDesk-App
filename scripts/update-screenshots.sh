#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT_DIR"

export ANDROID_HOME="${ANDROID_HOME:-/home/dark/Android/Sdk}"
export DARKDESK_CAPTURE_SCREENSHOTS=true

./gradlew :app:testDebugUnitTest --tests com.example.ScreenshotGeneratorTest --quiet
ls -lh docs/screenshots/*.png
