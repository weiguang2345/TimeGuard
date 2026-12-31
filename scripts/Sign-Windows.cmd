@echo off
powershell.exe -NoProfile -ExecutionPolicy RemoteSigned -File "%~dp0sign-windows.ps1"
if errorlevel 1 echo Signing or verification failed.
pause
