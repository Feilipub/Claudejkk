#!/usr/bin/env bash
# Inicia o Reinos da Live dentro de um GitHub Codespace e publica o link.
set -u
cd "$(dirname "$0")/.."
[ -f .env ] || cp .env.example .env
# senha do painel (gerada uma vez)
if ! grep -q '^ADMIN_TOKEN=.\+' .env; then
  TOKEN=$(node -e "console.log(require('crypto').randomBytes(6).toString('hex'))")
  sed -i "s/^ADMIN_TOKEN=.*/ADMIN_TOKEN=$TOKEN/" .env
fi
TOKEN=$(grep '^ADMIN_TOKEN=' .env | cut -d= -f2)
PORT=$(grep '^PORT=' .env | cut -d= -f2); PORT=${PORT:-3000}

# servidor em segundo plano (reinicia se já estiver rodando)
pkill -f "node src/server/index.js" 2>/dev/null
nohup node src/server/index.js > server.log 2>&1 &
sleep 2

if [ -n "${CODESPACE_NAME:-}" ]; then
  gh codespace ports visibility "$PORT:public" -c "$CODESPACE_NAME" >/dev/null 2>&1 \
    || echo "⚠️  Torne a porta $PORT pública: aba PORTS → botão direito → Port Visibility → Public"
  BASE="https://${CODESPACE_NAME}-${PORT}.${GITHUB_CODESPACES_PORT_FORWARDING_DOMAIN:-app.github.dev}"
else
  BASE="http://localhost:$PORT"
fi

cat > LINKS.md <<MD
# ⚔️ Reinos da Live está rodando!

## 1. Painel de controle (abra e conecte no seu @)
$BASE/admin.html?token=$TOKEN

## 2. Link para colar no TikTok LIVE Studio (Adicionar fonte → Link, 1080×1920)
$BASE/

## 3. Comece a live e clique em **Conectar** no painel

> Mantenha esta aba do Codespace aberta durante a live.
> Log do servidor: \`server.log\`
MD
echo
echo "================ REINOS DA LIVE ================"
echo " Painel:  $BASE/admin.html?token=$TOKEN"
echo " Overlay: $BASE/"
echo "================================================"
