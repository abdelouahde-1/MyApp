#!/bin/sh
cd "$(dirname "$0")"
command -v node >/dev/null 2>&1 || { echo "Please install Node.js 18 or newer (https://nodejs.org)."; exit 1; }
exec node server.js "$@"
