@echo off
cd /d "%~dp0"
if not exist ".env" (
    copy /Y ".env.example" ".env" >nul
    if errorlevel 1 exit /b 1
    echo Se creo .env con la configuracion de ejemplo.
)
docker compose up -d --build
exit /b %errorlevel%
