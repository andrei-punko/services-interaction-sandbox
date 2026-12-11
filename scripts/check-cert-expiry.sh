#!/usr/bin/env bash
#
# Fails when one of the generated certificates expires within THRESHOLD_DAYS days.
# Run in CI after scripts/generate-certs.sh so an expiring sandbox PKI cannot
# silently break mTLS between facade-service and articles-service.
#
# Requires: openssl (available on GitHub runners and in Git Bash).
#
set -euo pipefail

REPO_ROOT=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)
OUT_DIR="${OUT_DIR:-$REPO_ROOT/_cert/generated}"
THRESHOLD_DAYS="${THRESHOLD_DAYS:-30}"

if ! command -v openssl >/dev/null 2>&1; then
  echo "openssl not found: install it or check the certificates manually with keytool" >&2
  exit 1
fi

status=0
for name in ca articles-service facade-service; do
  certificate="$OUT_DIR/$name.crt"
  if [ ! -f "$certificate" ]; then
    echo "Missing $certificate: run scripts/generate-certs.sh first" >&2
    exit 1
  fi

  expires=$(openssl x509 -enddate -noout -in "$certificate" | cut -d= -f2)
  if openssl x509 -checkend $((THRESHOLD_DAYS * 86400)) -noout -in "$certificate" >/dev/null 2>&1; then
    echo "OK   $name is valid for more than $THRESHOLD_DAYS days (expires: $expires)"
  else
    echo "FAIL $name expires within $THRESHOLD_DAYS days (expires: $expires)" >&2
    status=1
  fi
done

exit $status
