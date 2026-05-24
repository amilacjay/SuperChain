@echo off
:: Generates RSA 2048-bit key pair for JWT RS256 signing (development use only)
:: Usage: scripts\generate-keys.bat
:: Requires: openssl on PATH (included with Git for Windows)

setlocal

set KEYS_DIR=%~dp0..\keys

if not exist "%KEYS_DIR%" mkdir "%KEYS_DIR%"

where openssl >nul 2>&1
if errorlevel 1 (
    echo ERROR: openssl not found on PATH.
    echo        Install Git for Windows ^(includes openssl^) or add OpenSSL to PATH.
    exit /b 1
)

echo Generating RSA 2048-bit private key...
openssl genrsa -out "%KEYS_DIR%\dev-private.pem" 2048
if errorlevel 1 (
    echo ERROR: Failed to generate private key.
    exit /b 1
)

echo Extracting public key...
openssl rsa -in "%KEYS_DIR%\dev-private.pem" -pubout -out "%KEYS_DIR%\dev-public.pem"
if errorlevel 1 (
    echo ERROR: Failed to extract public key.
    exit /b 1
)

echo.
echo Keys generated:
echo   Private key: %KEYS_DIR%\dev-private.pem
echo   Public key:  %KEYS_DIR%\dev-public.pem
echo.
echo To set JWT_PUBLIC_KEY in your .env file, run:
echo   scripts\set-jwt-env.bat
echo.
echo IMPORTANT: keys\ directory is in .gitignore -- do NOT commit private keys!

endlocal
