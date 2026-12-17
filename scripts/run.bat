@echo off
setlocal enabledelayedexpansion
chcp 65001 >nul

pushd "%~dp0.."

if not exist "build\java-source-finder.jar" (
    call "%~dp0build.bat"
    if errorlevel 1 (
        popd
        exit /b %ERRORLEVEL%
    )
)

set "JAVA_CMD=java"
if defined JAVA_HOME (
    if exist "%JAVA_HOME%\bin\java.exe" set "JAVA_CMD=%JAVA_HOME%\bin\java.exe"
)

"%JAVA_CMD%" -Dfile.encoding=UTF-8 -jar build\java-source-finder.jar
set "RC=%ERRORLEVEL%"

popd
exit /b %RC%
