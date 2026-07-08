#!/usr/bin/env bash
# Generates the RSA keypair used to sign (user-service) and verify (all services) JWTs.
set -e
mkdir -p "$(dirname "$0")/infra/keys"
cd "$(dirname "$0")/infra/keys"
openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out private.pem
openssl pkey -in private.pem -pubout -out public.pem
echo "Keys written to infra/keys/ (private.pem is gitignored - never commit it)"
