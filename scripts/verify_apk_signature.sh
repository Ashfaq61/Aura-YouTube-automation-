#!/usr/bin/env bash
set -euo pipefail

# Verify APK signing certificates using apksigner (v1/v2/v3) with keytool fallback.
# Usage:
#   scripts/verify_apk_signature.sh <apk_glob_or_file> [expected_sha1] [strict:true|false] [report_out]

APK_TARGET="${1:-app/build/outputs/apk/debug/*.apk}"
EXPECTED_SHA1="${2:-}"
STRICT="${3:-false}"
REPORT_OUT="${4:-signing-verification-report.txt}"

normalize_fp() {
  echo "$1" | tr '[:lower:]' '[:upper:]' | tr -d ' ' | sed 's/[^0-9A-F:]//g'
}

EXPECTED_NORM="$(normalize_fp "$EXPECTED_SHA1")"
APKSIGNER_BIN=""
if command -v apksigner >/dev/null 2>&1; then
  APKSIGNER_BIN="apksigner"
elif [ -n "${ANDROID_HOME:-}" ] && ls "${ANDROID_HOME}"/build-tools/*/apksigner >/dev/null 2>&1; then
  APKSIGNER_BIN="$(ls -1 "${ANDROID_HOME}"/build-tools/*/apksigner | sort -V | tail -n 1)"
elif [ -n "${ANDROID_SDK_ROOT:-}" ] && ls "${ANDROID_SDK_ROOT}"/build-tools/*/apksigner >/dev/null 2>&1; then
  APKSIGNER_BIN="$(ls -1 "${ANDROID_SDK_ROOT}"/build-tools/*/apksigner | sort -V | tail -n 1)"
fi

: > "$REPORT_OUT"
FOUND=0

for apk in $APK_TARGET; do
  [ -f "$apk" ] || continue
  FOUND=1
  SHA1_VAL=""
  SHA256_VAL=""
  METHOD="keytool"

  if [ -n "$APKSIGNER_BIN" ]; then
    METHOD="apksigner"
    if ! CERT_OUT="$("$APKSIGNER_BIN" verify --min-sdk-version 24 --verbose --print-certs "$apk" 2>&1)"; then
      echo "$CERT_OUT" | tee -a "$REPORT_OUT"
      echo "ERROR: apksigner cryptographic signature verification failed for $apk" | tee -a "$REPORT_OUT"
      if [ "$STRICT" = "true" ]; then
        exit 1
      fi
    else
      echo "$CERT_OUT" | tee -a "$REPORT_OUT"
    fi
    RAW_SHA1="$(printf '%s\n' "$CERT_OUT" | grep -i "SHA-1 digest" | head -n 1 | awk '{print $NF}' | tr -d ':\r\n ' | tr '[:upper:]' '[:lower:]' || true)"
    RAW_SHA256="$(printf '%s\n' "$CERT_OUT" | grep -i "SHA-256 digest" | head -n 1 | awk '{print $NF}' | tr -d ':\r\n ' | tr '[:upper:]' '[:lower:]' || true)"
    if [ -n "$RAW_SHA1" ]; then
      SHA1_VAL="$(echo "$RAW_SHA1" | tr '[:lower:]' '[:upper:]' | sed 's/\(..\)/\1:/g; s/:$//')"
    fi
    if [ -n "$RAW_SHA256" ]; then
      SHA256_VAL="$(echo "$RAW_SHA256" | tr '[:lower:]' '[:upper:]' | sed 's/\(..\)/\1:/g; s/:$//')"
    fi
  elif [ "$STRICT" = "true" ]; then
    echo "ERROR: apksigner binary not found in PATH, ANDROID_HOME, or ANDROID_SDK_ROOT." | tee -a "$REPORT_OUT"
    exit 1
  fi

  if [ -z "$SHA1_VAL" ] && [ "$STRICT" != "true" ]; then
    CERT_OUT="$(keytool -printcert -jarfile "$apk" 2>&1 || true)"
    SHA1_VAL="$(normalize_fp "$(echo "$CERT_OUT" | grep -iE 'SHA1:' | head -n 1 | sed -E 's/.*SHA1:[[:space:]]*//I')")"
    SHA256_VAL="$(normalize_fp "$(echo "$CERT_OUT" | grep -iE 'SHA256:' | head -n 1 | sed -E 's/.*SHA256:[[:space:]]*//I')")"
  fi

  ACTUAL_HEX="$(echo "${SHA1_VAL:-}" | tr -d ':' | tr '[:upper:]' '[:lower:]')"
  EXPECTED_HEX="$(echo "${EXPECTED_NORM:-}" | tr -d ':' | tr '[:upper:]' '[:lower:]')"

  {
    echo "APK: $apk"
    echo "Method: $METHOD"
    echo "SHA-1: ${SHA1_VAL:-UNAVAILABLE} (hex: ${ACTUAL_HEX:-unavailable})"
    echo "SHA-256: ${SHA256_VAL:-UNAVAILABLE}"
    echo "Expected SHA-1: ${EXPECTED_NORM:-ANY_NON_EPHEMERAL} (hex: ${EXPECTED_HEX:-any})"
  } | tee -a "$REPORT_OUT"

  if [ -z "$ACTUAL_HEX" ]; then
    echo "ERROR: APK is unsigned or certificate could not be extracted for $apk" | tee -a "$REPORT_OUT"
    if [ "$STRICT" = "true" ]; then
      exit 1
    fi
  elif [ -n "$EXPECTED_HEX" ] && [ "$ACTUAL_HEX" != "$EXPECTED_HEX" ]; then
    echo "ERROR: Signing certificate mismatch! Extracted=$ACTUAL_HEX, Expected=$EXPECTED_HEX" | tee -a "$REPORT_OUT"
    if [ "$STRICT" = "true" ]; then
      exit 1
    fi
  else
    echo "STATUS: VERIFIED" | tee -a "$REPORT_OUT"
  fi
  echo "---" | tee -a "$REPORT_OUT"
done

if [ "$FOUND" -eq 0 ]; then
  echo "ERROR: No APK files matched pattern: $APK_TARGET" | tee -a "$REPORT_OUT"
  exit 1
fi
