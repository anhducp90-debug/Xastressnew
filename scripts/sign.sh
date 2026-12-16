#!/usr/bin/env bash
# Sign SmartCleaner.exe with Authenticode (SHA-256) + RFC 3161 timestamp, using osslsigncode (Linux/macOS).
#   SIGN_PFX=/path/cert.pfx SIGN_PFX_PASSWORD=... scripts/sign.sh dist/SmartCleaner.exe
# The certificate can be self-signed (testing) or a real OV/EV certificate from a CA (no SmartScreen warning).
set -euo pipefail
EXE="${1:-dist/SmartCleaner.exe}"
: "${SIGN_PFX:?Set SIGN_PFX to the .pfx path}"
: "${SIGN_PFX_PASSWORD:?Set SIGN_PFX_PASSWORD}"
TSA_URLS=("http://timestamp.digicert.com" "http://timestamp.sectigo.com" "http://timestamp.globalsign.com/tsa/r6advanced1")

PASSFILE="$(mktemp)"; trap 'rm -f "$PASSFILE" "$EXE.signed"' EXIT
printf '%s' "$SIGN_PFX_PASSWORD" > "$PASSFILE"

for tsa in "${TSA_URLS[@]}" ""; do
  args=(sign -pkcs12 "$SIGN_PFX" -readpass "$PASSFILE" -h sha256
        -n "SmartCleaner" -i "https://github.com/anhducp90-debug/Xastressnew"
        -in "$EXE" -out "$EXE.signed")
  [ -n "$tsa" ] && args+=(-ts "$tsa")
  if osslsigncode "${args[@]}" >/dev/null 2>&1; then
    mv -f "$EXE.signed" "$EXE"
    if [ -n "$tsa" ]; then echo "Signed $EXE (timestamp: $tsa)"; else echo "Signed $EXE WITHOUT timestamp (signature becomes invalid when the certificate expires)"; fi
    exit 0
  fi
  echo "Signing with timestamp server '${tsa:-none}' failed, trying the next one..." >&2
done
echo "Signing failed" >&2
exit 1
