@echo off
setlocal enabledelayedexpansion
chcp 65001 >nul

pushd "%~dp0.."

call "%~dp0build.bat"
if errorlevel 1 (
    popd
    exit /b %ERRORLEVEL%
)

set "JAVA_CMD=java"
set "JAVAC_CMD=javac"
if defined JAVA_HOME (
    if exist "%JAVA_HOME%\bin\java.exe" set "JAVA_CMD=%JAVA_HOME%\bin\java.exe"
    if exist "%JAVA_HOME%\bin\javac.exe" set "JAVAC_CMD=%JAVA_HOME%\bin\javac.exe"
)

if not exist "build\test-classes" mkdir "build\test-classes"

set "TEST_LIST=build\test-sources.list"
if exist "%TEST_LIST%" del /q "%TEST_LIST%"
for /r "src\test\java" %%F in (*.java) do (
    set "P=%%~fF"
    set "P=!P:\=/!"
    echo "!P!">> "%TEST_LIST%"
)

"%JAVAC_CMD%" --release 17 -encoding UTF-8 -Xlint:all -Werror -cp build\classes -d build\test-classes "@%TEST_LIST%"
set "RC=%ERRORLEVEL%"
if exist "%TEST_LIST%" del /q "%TEST_LIST%"
if not "%RC%"=="0" (
    echo [ERROR] 테스트 컴파일 실패 >&2
    popd
    exit /b %RC%
)

"%JAVA_CMD%" -Dfile.encoding=UTF-8 -ea -cp "build\classes;build\test-classes" finder.MainTest
set "RC=%ERRORLEVEL%"

popd
exit /b %RC%
