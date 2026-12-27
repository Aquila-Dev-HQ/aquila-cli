@echo off
rem Starts the aquila command-line tool: runs aquila-cli.jar, which lies beside this script.
setlocal

rem JAVA_HOME first, as the Maven Wrapper does, so the tool and a site's build use the same Java.
if not defined JAVA_HOME goto path
set "JAVA_EXE=%JAVA_HOME%\bin\java.exe"
if exist "%JAVA_EXE%" goto run
echo aquila: JAVA_HOME is "%JAVA_HOME%", but there is no Java there. Set it to a JDK 25 or newer, or unset it. 1>&2
exit /b 2

:path
set "JAVA_EXE=java"
where java >nul 2>&1
if not errorlevel 1 goto run
echo aquila: Java was not found. Install a JDK 25 or newer, or set JAVA_HOME to one. 1>&2
exit /b 2

:run
"%JAVA_EXE%" -jar "%~dp0aquila-cli.jar" %*
exit /b %errorlevel%
