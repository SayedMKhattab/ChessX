@rem ChessX Gradle startup script for Windows
@if "%DEBUG%"=="" @echo off
set DIRNAME=%~dp0
if "%DIRNAME%"=="" set DIRNAME=.
set WRAPPER_JAR=%DIRNAME%gradle\wrapper\gradle-wrapper.jar

if exist "%WRAPPER_JAR%" (
  java -Xmx2048m -jar "%WRAPPER_JAR%" %*
) else (
  where gradle >nul 2>nul
  if %ERRORLEVEL% equ 0 (
    gradle --no-daemon %*
  ) else (
    echo ERROR: Neither gradle\wrapper\gradle-wrapper.jar nor system gradle was found.
    exit /b 1
  )
)
