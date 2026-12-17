@echo off
setlocal enabledelayedexpansion
chcp 65001 >nul

pushd "%~dp0.."

set "JAVAC_CMD=javac"
set "JAR_CMD=jar"
if defined JAVA_HOME (
    if exist "%JAVA_HOME%\bin\javac.exe" set "JAVAC_CMD=%JAVA_HOME%\bin\javac.exe"
    if exist "%JAVA_HOME%\bin\jar.exe" set "JAR_CMD=%JAVA_HOME%\bin\jar.exe"
)

if not exist "build\classes" mkdir "build\classes"

set "SRC_LIST=build\sources.list"
if exist "%SRC_LIST%" del /q "%SRC_LIST%"
for /r "src\main\java" %%F in (*.java) do (
    set "P=%%~fF"
    set "P=!P:\=/!"
    echo "!P!">> "%SRC_LIST%"
)

"%JAVAC_CMD%" --release 17 -encoding UTF-8 -Xlint:all -Werror -d build\classes "@%SRC_LIST%"
set "RC=%ERRORLEVEL%"
if exist "%SRC_LIST%" del /q "%SRC_LIST%"
if not "%RC%"=="0" (
    echo [ERROR] 컴파일 실패 (JDK 17 이상 필요) >&2
    popd
    exit /b %RC%
)

"%JAR_CMD%" --create --file build\java-source-finder.jar --main-class finder.Main -C build\classes .
set "RC=%ERRORLEVEL%"
if not "%RC%"=="0" (
    echo [ERROR] JAR 패키징 실패 >&2
    popd
    exit /b %RC%
)

echo Build succeeded -^> build\java-source-finder.jar >&2
popd
exit /b 0
