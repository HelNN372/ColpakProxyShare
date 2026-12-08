#!/usr/bin/env bash
# Run once on your own trusted computer, with GitHub CLI and JDK installed.
set -euo pipefail
umask 077
repo=HelNN372/ColpakProxyShare
backup="${HOME}/.colpak-signing"
gh auth status
mkdir -p "$backup"
if [[ ! -f "$backup/colpak.p12" && ! -f "$backup/password" ]]; then
    openssl rand -hex 32 > "$backup/password"
    export COLPAK_KEYSTORE_PASSWORD="$(cat "$backup/password")"
    keytool -genkeypair -storetype PKCS12 -keystore "$backup/colpak.p12" -alias colpak -keyalg RSA -keysize 3072 -validity 10000 -dname 'CN=Colpak VPN' -storepass:env COLPAK_KEYSTORE_PASSWORD -keypass:env COLPAK_KEYSTORE_PASSWORD
fi
[[ -s "$backup/colpak.p12" && -s "$backup/password" ]] || { echo "Incomplete key backup; stop and restore it."; exit 1; }
export COLPAK_KEYSTORE_PASSWORD="$(cat "$backup/password")"
keytool -list -keystore "$backup/colpak.p12" -alias colpak -storepass:env COLPAK_KEYSTORE_PASSWORD >/dev/null
existing="$(gh secret list --repo "$repo" --json name --jq '.[].name')"
if grep -Eq '^COLPAK_KEYSTORE_(B64|PASSWORD)$' <<< "$existing"; then
    echo "A signing secret already exists. Refusing to overwrite it automatically."
    exit 1
fi
base64 -w0 "$backup/colpak.p12" | gh secret set COLPAK_KEYSTORE_B64 --repo "$repo"
gh secret set COLPAK_KEYSTORE_PASSWORD --repo "$repo" < "$backup/password"
unset COLPAK_KEYSTORE_PASSWORD
echo "Signing secrets configured. Preserve the private backup at $backup."
