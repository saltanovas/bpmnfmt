@echo off
rem Runs bpmnfmt with the java found in JAVA_HOME, or on the PATH. Needs Java 17 or newer.
setlocal
if defined JAVA_HOME (
  set "JAVA_EXE=%JAVA_HOME%\bin\java.exe"
) else (
  set "JAVA_EXE=java"
)
"%JAVA_EXE%" -cp "%~dp0..\lib\*" io.github.saltanovas.bpmnfmt.cli.Main %*
exit /b %ERRORLEVEL%
