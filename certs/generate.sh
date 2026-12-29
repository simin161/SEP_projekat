#!/usr/bin/env bash
set -euo pipefail
export MSYS_NO_PATHCONV=1

SERVICES=(parking-service psp-core card-qr-plugin paypal-plugin crypto-plugin bank-service nginx)
CA_DAYS=365
SERVICE_DAYS=90

if [[ -z "${SSL_KEY_STORE_PASSWORD:-}" ]]; then
  echo "Set SSL_KEY_STORE_PASSWORD first." >&2
  exit 1
fi

for ip in "$@"; do
  if [[ ! "$ip" =~ ^[0-9]{1,3}(\.[0-9]{1,3}){3}$ ]]; then
    echo "Not an IPv4 address: $ip" >&2
    exit 1
  fi
done

cd "$(dirname "$0")"
umask 077
mkdir -p out
cd out

printf '[req]\ndistinguished_name=dn\nprompt=no\n[dn]\nCN=unused\n' > openssl.cnf
trap 'rm -f openssl.cnf' EXIT

if [[ -f ca.key && -f ca.crt ]]; then
  echo "Keeping the existing CA."
else
  openssl req -x509 -config openssl.cnf -newkey ec -pkeyopt ec_paramgen_curve:P-256 -noenc \
    -keyout ca.key -out ca.crt -days "$CA_DAYS" -subj "/O=SEP team/CN=SEP Root CA" \
    -addext "basicConstraints=critical,CA:TRUE,pathlen:0" \
    -addext "keyUsage=critical,keyCertSign,cRLSign" 2>/dev/null
  echo "Created a new CA."
fi

for name in "${SERVICES[@]}"; do
  san="DNS:$name,DNS:localhost,IP:127.0.0.1"
  for ip in "$@"; do
    san+=",IP:$ip"
  done

  openssl req -x509 -config openssl.cnf -newkey ec -pkeyopt ec_paramgen_curve:P-256 -noenc \
    -CA ca.crt -CAkey ca.key \
    -keyout "$name.key" -out "$name.crt" -days "$SERVICE_DAYS" -subj "/O=SEP team/CN=$name" \
    -addext "basicConstraints=critical,CA:FALSE" \
    -addext "keyUsage=critical,digitalSignature" \
    -addext "extendedKeyUsage=serverAuth,clientAuth" \
    -addext "subjectAltName=$san" 2>/dev/null

  openssl pkcs12 -export -name "$name" -in "$name.crt" -inkey "$name.key" -certfile ca.crt \
    -out "$name.p12" -passout env:SSL_KEY_STORE_PASSWORD
  openssl verify -CAfile ca.crt "$name.crt"
done

{
  echo "name;valid_until;serial;sha256_fingerprint;names_and_addresses"
  for name in ca "${SERVICES[@]}"; do
    until="$(openssl x509 -in "$name.crt" -noout -enddate | cut -d= -f2)"
    serial="$(openssl x509 -in "$name.crt" -noout -serial | cut -d= -f2)"
    fingerprint="$(openssl x509 -in "$name.crt" -outform DER | openssl dgst -sha256 -r | cut -d' ' -f1)"
    names="$(openssl x509 -in "$name.crt" -noout -ext subjectAltName 2>/dev/null | tail -n +2 | tr -d ' \r')"
    echo "$name;$until;$serial;$fingerprint;$names"
  done
} > inventory.csv

echo "Done. Certificates are in $(pwd), the list is in inventory.csv."
