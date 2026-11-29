@echo off
cd /d "%~dp0"
if not exist .venv\Scripts\python.exe (echo Run INSTALL.bat first.& pause & exit /b 1)
if not exist server\config.json (echo Create server\config.json first.& pause & exit /b 1)
start "COLLECTION API" cmd /k "cd /d ""%~dp0server"" && ""..\.venv\Scripts\python.exe"" -m uvicorn main:app --host 127.0.0.1 --port 8000"
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0start-tunnel.ps1"
