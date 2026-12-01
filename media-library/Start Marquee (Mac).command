#!/bin/sh
cd "$(dirname "$0")"
if ! command -v node >/dev/null 2>&1; then
  echo "Node.js is not installed. Download it from https://nodejs.org (the LTS version), then open this file again."
  open https://nodejs.org
  exit 1
fi
echo "Starting Marquee... keep this window open while you use it."
exec node server.js
