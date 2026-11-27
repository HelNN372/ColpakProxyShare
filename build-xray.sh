#!/usr/bin/env bash
set -euo pipefail
APP_ROOT="$(cd "$(dirname "$0")" && pwd)"
GO_BINARY="${GO_BINARY:-go}"
mkdir -p "$APP_ROOT/app/src/main/jniLibs/arm64-v8a"
cd "$APP_ROOT/xray-source"
CGO_ENABLED=0 GOOS=android GOARCH=arm64 "$GO_BINARY" build -buildvcs=false -trimpath -ldflags '-s -w -buildid= -checklinkname=0' -o "$APP_ROOT/app/src/main/jniLibs/arm64-v8a/libxray.so" ./main
