@echo off
:: Reads keys\dev-public.pem and writes JWT_PUBLIC_KEY into .env (single-line format)
:: Run this after generate-keys.bat

setlocal enabledelayedexpansion

set KEYS_DIR=%~dp0..\keys
set ENV_FILE=%~dp0..\.env
set PEM_FILE=%KEYS_DIR%\dev-public.pem

if not exist "%PEM_FILE%" (
    echo ERROR: %PEM_FILE% not found.
    echo        Run scripts\generate-keys.bat first.
    exit /b 1
)

if not exist "%ENV_FILE%" (
    if exist "%~dp0..\.env.example" (
        copy "%~dp0..\.env.example" "%ENV_FILE%" >nul
        echo Created .env from .env.example
    ) else (
        type nul > "%ENV_FILE%"
    )
)

:: Read PEM and collapse to single line with literal \n separators
set PEM_SINGLE=
for /f "usebackq delims=" %%L in ("%PEM_FILE%") do (
    if "!PEM_SINGLE!"=="" (
        set PEM_SINGLE=%%L
    ) else (
        set PEM_SINGLE=!PEM_SINGLE!\n%%L
    )
)

:: Remove existing JWT_PUBLIC_KEY line and append the new one
set TEMP_ENV=%ENV_FILE%.tmp
if exist "%TEMP_ENV%" del "%TEMP_ENV%"

for /f "usebackq delims=" %%L in ("%ENV_FILE%") do (
    set LINE=%%L
    if "!LINE:~0,15!" neq "JWT_PUBLIC_KEY=" (
        echo !LINE!>> "%TEMP_ENV%"
    )
)
echo JWT_PUBLIC_KEY=!PEM_SINGLE!>> "%TEMP_ENV%"

move /y "%TEMP_ENV%" "%ENV_FILE%" >nul

echo JWT_PUBLIC_KEY written to .env
echo.
echo You can now run: docker compose up -d

endlocal
