@echo off
setlocal
cd /d "%~dp0"
title COLLECTION - One Click Startup

echo ==============================================
echo          COLLECTION ONE-CLICK START
 echo ==============================================

if not exist "server\main.py" (
  echo [ERROR] server\main.py not found.
  echo Put this BAT file in the COLLECTION_Project main folder.
  pause
  exit /b 1
)
if not exist "server\config.json" (
  echo [ERROR] server\config.json not found.
  echo Restore the config file from your project backup.
  pause
  exit /b 1
)

if not exist ".venv\Scripts\python.exe" (
  echo [SETUP] Creating Python environment...
  where py >nul 2>nul
  if errorlevel 1 (
    echo [ERROR] Python Launcher is missing. Install Python 3.11+ 64-bit first.
    pause
    exit /b 1
  )
  py -3 -m venv .venv
  if errorlevel 1 goto :setupfail
)

"%~dp0.venv\Scripts\python.exe" -c "import fastapi, uvicorn, multipart" >nul 2>nul
if errorlevel 1 (
  echo [SETUP] Installing server packages (first run only)...
  "%~dp0.venv\Scripts\python.exe" -m pip install -r "%~dp0server\requirements.txt"
  if errorlevel 1 goto :setupfail
)

if not exist "cloudflared.exe" (
  echo [ERROR] cloudflared.exe not found in this folder.
  echo Restore cloudflared.exe or download Cloudflare Tunnel.
  pause
  exit /b 1
)

powershell -NoProfile -Command "try { Invoke-RestMethod -Uri 'http://127.0.0.1:8000/health' -TimeoutSec 2 ^| Out-Null; exit 0 } catch { exit 1 }" >nul 2>nul
if not errorlevel 1 (
  echo [INFO] COLLECTION API is already running on port 8000.
) else (
  echo [START] Starting COLLECTION API...
  start "COLLECTION API" cmd /k "cd /d ""%~dp0server"" ^&^& ""%~dp0.venv\Scripts\python.exe"" -m uvicorn main:app --host 127.0.0.1 --port 8000"
)

echo [WAIT] Waiting for API to become ready...
powershell -NoProfile -ExecutionPolicy Bypass -Command "$ok=$false; for($i=0;$i -lt 30;$i++){ try { Invoke-RestMethod -Uri 'http://127.0.0.1:8000/health' -TimeoutSec 2 ^| Out-Null; $ok=$true; break } catch { Start-Sleep -Seconds 1 } }; if(-not $ok){ exit 1 }" >nul 2>nul
if errorlevel 1 (
  echo [ERROR] API did not start. Check the COLLECTION API window.
  pause
  exit /b 1
)

echo [START] Starting Cloudflare Tunnel...
start "COLLECTION PUBLIC LINK" cmd /k "cd /d ""%~dp0"" ^&^& ""%~dp0cloudflared.exe"" tunnel --url http://127.0.0.1:8000"

echo.
echo [DONE] COLLECTION API and Cloudflare Tunnel have been started.
echo Keep both opened windows running. Copy the trycloudflare.com URL
 echo from the COLLECTION PUBLIC LINK window and use it in your app.
echo Closing this launcher will NOT stop the two service windows.
echo.
pause
exit /b 0

:setupfail
echo [ERROR] Python setup failed. Check your internet connection and Python installation.
pause
exit /b 1
