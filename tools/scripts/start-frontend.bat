@echo off
setlocal
title SCS - Frontend dev server (port 3000)
cd /d "%~dp0..\..\frontend"

if not exist "node_modules" (
  echo [ERROR] node_modules not found.
  echo Please run:  cd frontend  ^&^&  npm install
  pause
  exit /b 1
)

echo ==========================================
echo  Smart Customer Service - FRONTEND
echo.
echo   Open in browser:  http://localhost:3000
echo.
echo  Keep this window OPEN while using it.
echo  Press Ctrl+C or close window to stop.
echo ==========================================
echo.

call npm run dev
echo.
echo Frontend stopped.
pause
