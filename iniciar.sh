#!/usr/bin/env bash
# Reinos da Live - inicia o servidor (macOS/Linux)
cd "$(dirname "$0")"
command -v node >/dev/null || { echo "Instale o Node.js 20+ em https://nodejs.org"; exit 1; }
[ -d node_modules ] || npm install
[ -f .env ] || cp .env.example .env
echo "Painel: http://localhost:${PORT:-3000}/admin.html"
exec node src/server/index.js "$@"
