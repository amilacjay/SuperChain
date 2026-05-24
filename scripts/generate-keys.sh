#!/usr/bin/env bash
# Generates RSA 2048-bit key pair for JWT RS256 signing (development use only)
# Usage: bash scripts/generate-keys.sh

set -euo pipefail

KEYS_DIR="$(dirname "$0")/../keys"
mkdir -p "$KEYS_DIR"

echo "Generating RSA 2048-bit private key..."
openssl genrsa -out "$KEYS_DIR/dev-private.pem" 2048

echo "Extracting public key..."
openssl rsa -in "$KEYS_DIR/dev-private.pem" -pubout -out "$KEYS_DIR/dev-public.pem"

echo ""
echo "Keys generated:"
echo "  Private key: $KEYS_DIR/dev-private.pem"
echo "  Public key:  $KEYS_DIR/dev-public.pem"
echo ""
echo "To set JWT_PUBLIC_KEY env var (single-line format):"
echo "  export JWT_PUBLIC_KEY=\$(awk 'NF {sub(/\\r/, \"\"); printf \"%s\\\\n\", \$0}' $KEYS_DIR/dev-public.pem)"
echo ""
echo "IMPORTANT: keys/ directory is in .gitignore — do NOT commit private keys!"
