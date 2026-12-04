#!/usr/bin/env bash
# 生成开发用 JWT RSA 密钥（PKCS#8 私钥 + 公钥）。已存在则跳过。kid = bankace-dev-1
set -euo pipefail
DIR="$(cd "$(dirname "$0")" && pwd)/dev"
mkdir -p "$DIR"
if [[ -f "$DIR/jwt-private.pem" && -f "$DIR/jwt-public.pem" ]]; then
  echo "密钥已存在：$DIR"; exit 0
fi
openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out "$DIR/jwt-private.pem"
openssl pkey -in "$DIR/jwt-private.pem" -pubout -out "$DIR/jwt-public.pem"
chmod 600 "$DIR/jwt-private.pem"
echo "已生成：$DIR (kid=bankace-dev-1)"
