@echo off
cd /d "%~dp0"
echo Installing frontend packages if needed...
call npm install --prefix frontend
if errorlevel 1 goto npmerror
echo Starting Crownline website...
call npm --prefix frontend run dev
goto end
:npmerror
echo.
echo npm install failed. Check Node.js/npm installation and internet connection.
:end
pause
