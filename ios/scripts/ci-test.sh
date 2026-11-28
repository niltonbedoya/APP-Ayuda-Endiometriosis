#!/usr/bin/env bash
# Generates the Xcode project and runs unit tests on the first available iPhone simulator.
set -euo pipefail
cd "$(dirname "$0")/.."
xcodegen generate
# Resolve SPM packages (SQLCipher.swift, ADR-0007) up front so a resolution failure is reported on its own.
xcodebuild -resolvePackageDependencies -project AyudaEndo.xcodeproj -scheme AyudaEndo
DEVICE_ID=$(xcrun simctl list devices available --json \
  | python3 -c 'import json,sys; d=json.load(sys.stdin)["devices"]; print(next(x["udid"] for r,v in sorted(d.items(), reverse=True) if "iOS" in r for x in v if x["name"].startswith("iPhone")))')
echo "Using simulator $DEVICE_ID"
# A hung test fails on its own after its allowance (rounded up to a minute) instead of stalling the job.
xcodebuild test \
  -project AyudaEndo.xcodeproj \
  -scheme AyudaEndo \
  -destination "id=$DEVICE_ID" \
  -resultBundlePath build/TestResults.xcresult \
  -test-timeouts-enabled YES \
  -default-test-execution-time-allowance 60 \
  -maximum-test-execution-time-allowance 120 \
  | xcbeautify --renderer github-actions
