@echo off
setlocal
title SCS - Nacos standalone (JDK8)
set "JAVA_HOME=C:////Program Files\Java\jdk1.8.0.181\jdk1.8.0_181"
set "NACOS_HOME=%~dp0..\..\tools\nacos"
cd /d "%NACOS_HOME%"

if not exist "%JAVA_HOME%\bin\java.exe" (
  echo [ERROR] JDK8 not found at %JAVA_HOME%
  pause
  exit /b 1
)

echo ==========================================
echo  Nacos 2.2.3 standalone
echo  Console: http://127.0.0.1:8848/nacos
echo  Keep this window OPEN while developing.
echo  Ctrl+C or close window to stop Nacos.
echo ==========================================
echo.

"%JAVA_HOME%\bin\java.exe" -Xms512m -Xmx512m -Xmn256m -Dnacos.standalone=true -Dloader.path="%NACOS_HOME%\plugins,%NACOS_HOME%\plugins\health,%NACOS_HOME%\plugins\cmdb,%NACOS_HOME%\plugins\selector" -Dnacos.home="%NACOS_HOME%" -jar "%NACOS_HOME%\target\nacos-server.jar" --server.port=8848 "--spring.config.additional-location=file:%NACOS_HOME%/conf/" "--logging.config=%NACOS_HOME%/conf/nacos-logback.xml" nacos.nacos

echo.
echo Nacos exited.
pause
