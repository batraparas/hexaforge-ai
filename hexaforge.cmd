@echo off
setlocal
set "JAR=%~dp0hexaforge-cli\target\hexaforge-cli-0.1.0-SNAPSHOT.jar"
if not exist "%JAR%" (
  echo HexaForge CLI JAR not found. Building it first...
  call "%~dp0mvnw.cmd" -q package -pl hexaforge-cli -am -DskipTests
  if errorlevel 1 exit /b %errorlevel%
)
java -jar "%JAR%" %*
