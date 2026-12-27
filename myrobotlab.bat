@ECHO ON

rem TODO move vars to top
rem TODO have --id as an optional var

set APPDIR=%CD%
echo APPDIR=%APPDIR%

set CLASSPATH="%CLASSPATH%;%APPDIR%\target\classes\*;%APPDIR%\libraries\jar\*;%APPDIR%\myrobotlab.jar"

echo CLASSPATH=%CLASSPATH%

rem TODO - option to package jdk for now use bin in path
set JAVA=java

rem ---------------------------------------------------------------------------
rem Java version check.
rem
rem OpenCV 4.13 (JavaCV 1.5.13) is built with Visual Studio 2022 and needs a
rem Visual C++ 2022 runtime. Every Windows JDK ships its own msvcp140.dll /
rem vcruntime140.dll in its bin folder and that copy always wins, so the JDK
rem build decides whether OpenCV loads. Builds with an older runtime fail with
rem   UnsatisfiedLinkError: jniopencv_core.dll: Can't find dependent libraries
rem
rem Supported: Java 17.0.20+, Java 21.0.12+, Java 25 or newer.
rem Rejected:  anything below 17, 17.0.19 and older, 21.0.11 and older, and the
rem            end-of-life feature releases 18, 19, 20, 22, 23, 24 (no vendor
rem            will ever ship them with a newer runtime).
rem ---------------------------------------------------------------------------
"%JAVA%" -version >nul 2>&1
if errorlevel 1 (
    echo Java was not found. MyRobotLab requires Java 17.0.20+, 21.0.12+ or 25+.
    pause
    exit /b 1
)
set JAVA_VERSION=
for /f "tokens=3" %%g in ('"%JAVA%" -version 2^>^&1') do (
    set JAVA_VERSION=%%g
    goto :java_version_parsed
)
:java_version_parsed
set JAVA_VERSION=%JAVA_VERSION:"=%
set JAVA_MAJOR=
set JAVA_MINOR=
set JAVA_UPDATE=
for /f "tokens=1,2,3 delims=.-_+" %%a in ("%JAVA_VERSION%") do (
    set JAVA_MAJOR=%%a
    set JAVA_MINOR=%%b
    set JAVA_UPDATE=%%c
)
if "%JAVA_MAJOR%"=="1" set JAVA_MAJOR=%JAVA_MINOR%
if "%JAVA_UPDATE%"=="" set JAVA_UPDATE=0
set JAVA_BAD=0
set JAVA_BAD_REASON=
if %JAVA_MAJOR% LSS 17 (
    set JAVA_BAD=1
    set JAVA_BAD_REASON=Java %JAVA_MAJOR% is older than Java 17.
)
if %JAVA_MAJOR% EQU 17 if %JAVA_UPDATE% LSS 20 (
    set JAVA_BAD=1
    set JAVA_BAD_REASON=Java 17 builds before 17.0.20 ship a Visual C++ runtime that is too old for OpenCV.
)
if %JAVA_MAJOR% EQU 21 if %JAVA_UPDATE% LSS 12 (
    set JAVA_BAD=1
    set JAVA_BAD_REASON=Java 21 builds before 21.0.12 ship a Visual C++ runtime that is too old for OpenCV.
)
if %JAVA_MAJOR% GEQ 18 if %JAVA_MAJOR% LEQ 20 (
    set JAVA_BAD=1
    set JAVA_BAD_REASON=Java %JAVA_MAJOR% is end-of-life and was built with a Visual C++ runtime that is too old for OpenCV.
)
if %JAVA_MAJOR% GEQ 22 if %JAVA_MAJOR% LEQ 24 (
    set JAVA_BAD=1
    set JAVA_BAD_REASON=Java %JAVA_MAJOR% is end-of-life and may have been built with a Visual C++ runtime that is too old for OpenCV.
)
if %JAVA_BAD% EQU 1 (
    echo Your Java version ^(%JAVA_VERSION%^) is not supported.
    echo %JAVA_BAD_REASON%
    echo Starting OpenCV with it fails with: UnsatisfiedLinkError: jniopencv_core.dll: Can't find dependent libraries.
    echo MyRobotLab requires Java 17.0.20+, Java 21.0.12+ or Java 25 or newer. Install one of those and run MyRobotLab with it.
    pause
    exit /b 1
)

rem Direct check of the runtime the JDK actually bundles. This catches vendor
rem builds whose version number passed above but still carry an old
rem msvcp140.dll. OpenCV 4.13 loads with 14.40 or newer. Skipped when the DLL
rem or PowerShell cannot be found.
set JAVA_EXE=%JAVA%
if not exist "%JAVA_EXE%" for %%i in (java.exe) do set JAVA_EXE=%%~$PATH:i
if exist "%JAVA_EXE%" (
    for %%d in ("%JAVA_EXE%") do set JAVA_BIN=%%~dpd
)
set MSVCP_VERSION=
set MSVCP_MAJOR=0
set MSVCP_MINOR=0
if not "%JAVA_BIN%"=="" if exist "%JAVA_BIN%msvcp140.dll" (
    for /f "usebackq delims=" %%v in (`powershell -NoProfile -Command "(Get-Item '%JAVA_BIN%msvcp140.dll').VersionInfo.FileVersion" 2^>nul`) do set MSVCP_VERSION=%%v
)
if not "%MSVCP_VERSION%"=="" (
    for /f "tokens=1,2 delims=. " %%a in ("%MSVCP_VERSION%") do (
        set MSVCP_MAJOR=%%a
        set MSVCP_MINOR=%%b
    )
)
if not "%MSVCP_VERSION%"=="" if %MSVCP_MAJOR% EQU 14 if %MSVCP_MINOR% LSS 40 (
    echo Your Java ^(%JAVA_VERSION%^) bundles Visual C++ runtime %MSVCP_VERSION% in %JAVA_BIN%.
    echo OpenCV 4.13 needs Visual C++ runtime 14.40 or newer, and the copy in the Java bin folder always takes priority.
    echo Starting OpenCV would fail with: UnsatisfiedLinkError: jniopencv_core.dll: Can't find dependent libraries.
    echo Install a current Java 17, 21 or 25 build from your vendor and run MyRobotLab with it.
    pause
    exit /b 1
)
if not "%MSVCP_VERSION%"=="" (
    echo found java %JAVA_VERSION% with Visual C++ runtime %MSVCP_VERSION%
) else (
    echo found java %JAVA_VERSION%
)

rem Processing/Arduino handle this in an array - no need for now
set JAVA_OPTIONS=-Djava.library.path=libraries/native -Djna.library.path=libraries/native -Dfile.encoding=UTF-8

IF NOT "%*"=="" (
    echo "USER SUPPLIED ARGS"
    "%JAVA%" %JAVA_OPTIONS% -cp %CLASSPATH% org.myrobotlab.service.Runtime %*
) ELSE (

    IF EXIST "libraries/repo.json" (
        echo "libraries/repo.json exists."
    ) ELSE (
        echo "libraries/repo.json does not exist."
        "%JAVA%" %JAVA_OPTIONS% -cp %CLASSPATH% org.myrobotlab.service.Runtime --install
    )

    "%JAVA%" %JAVA_OPTIONS% -cp %CLASSPATH% org.myrobotlab.service.Runtime --log-level info -s log Log security Security webgui WebGui intro Intro python Python

)