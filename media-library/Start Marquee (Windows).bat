@echo off
cd /d "%~dp0"
where node >nul 2>nul
if errorlevel 1 (
  echo Node.js is not installed. Download it from https://nodejs.org ^(the LTS version^), install it, then run this file again.
  start https://nodejs.org
  pause
  exit /b 1
)
title Marquee
echo Starting Marquee... keep this window open while you use it. Close it to stop Marquee.
node server.js
pause
