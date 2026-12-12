#!/usr/bin/env bash
set -euo pipefail
APP_ROOT="$(cd "$(dirname "$0")" && pwd)"
GO_BINARY="${GO_BINARY:-go}"
mkdir -p "$APP_ROOT/app/src/main/jniLibs/arm64-v8a"
cd "$APP_ROOT/core-source"
if ! patch -R -p1 --dry-run --force < "$APP_ROOT/system-dns.patch" >/dev/null; then
    patch --forward --batch -p1 < "$APP_ROOT/system-dns.patch"
fi
CGO_ENABLED=0 GOOS=android GOARCH=arm64 "$GO_BINARY" build -buildvcs=false -trimpath -tags with_gvisor,with_quic,with_utls,with_grpc,with_certificates -ldflags '-s -w -buildid= -X github.com/sagernet/sing-box/constant.Version=1.12.12-colpak2' -o "$APP_ROOT/app/src/main/jniLibs/arm64-v8a/libsingbox.so" ./cmd/sing-box
