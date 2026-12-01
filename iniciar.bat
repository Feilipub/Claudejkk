@echo off
REM Reinos da Live - inicia o servidor no Windows (clique duas vezes)
cd /d "%~dp0"
where node >nul 2>nul || (echo Instale o Node.js 20+ em https://nodejs.org && pause && exit /b 1)
if not exist node_modules (echo Instalando dependencias... && call npm install)
if not exist .env copy .env.example .env >nul
start "" http://localhost:3000/admin.html
node src/server/index.js
pause
