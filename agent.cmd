@echo off
rem Project control script (Windows). POSIX equivalent: ./agent.sh
setlocal
set ROOT=%~dp0
if "%1"=="" goto help
if "%1"=="doctor" goto doctor
if "%1"=="sync" goto sync
if "%1"=="test" goto test
if "%1"=="dev" goto dev
goto help

:doctor
gentle-ai doctor || exit /b 1
call "%ROOT%gradlew.bat" -p "%ROOT%." --version || exit /b 1
node --version || exit /b 1
exit /b 0

:sync
engram sync || exit /b 1
exit /b 0

:test
call "%ROOT%gradlew.bat" -p "%ROOT%." :shared:jvmTest :androidApp:testDebugUnitTest --console=plain || exit /b 1
pushd "%ROOT%edge" && call npm test || (popd & exit /b 1)
popd
exit /b 0

:dev
pushd "%ROOT%edge" && call npx wrangler dev --env-file "%ROOT%.env"
popd
exit /b 0

:help
echo Usage: agent.cmd ^<doctor^|sync^|test^|dev^>
echo   doctor  Check gentle-ai, Gradle and Node toolchains
echo   sync    Sync Engram memory into .engram/
echo   test    Run shared, Android unit and edge test suites
echo   dev     Start the edge gateway locally (reads keys from .env)
exit /b 1
