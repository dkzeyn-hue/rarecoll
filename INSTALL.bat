@echo off
cd /d "%~dp0"
py -3 -m venv .venv
if errorlevel 1 (echo Install Python 3.11+ 64-bit and enable PATH.& pause & exit /b 1)
.venv\Scripts\python.exe -m pip install --upgrade pip
.venv\Scripts\python.exe -m pip install -r server\requirements.txt
if not exist server\config.json copy server\config.example.json server\config.json
echo Installation complete. Edit server\config.json and set a unique Admin Key.
pause
