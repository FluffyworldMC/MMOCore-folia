@echo off
setlocal EnableExtensions
pushd "%~dp0" || exit /b 1

call mvn clean install
if errorlevel 1 goto build_failed

set "source_file="
for %%J in ("target\MMOCore-*.jar") do (
    if exist "%%~fJ" (
        if defined source_file goto bad_artifact
        set "source_file=%%~fJ"
    )
)
if not defined source_file goto bad_artifact

rem Confirm this is the shaded server JAR with both the API and Bukkit modules.
jar tf "%source_file%" | findstr /x /c:"net/Indyuce/mmocore/skill/cast/PlayerKey.class" >nul
if errorlevel 1 goto bad_artifact
jar tf "%source_file%" | findstr /x /c:"net/Indyuce/mmocore/listener/event/PlayerPressKeyListener.class" >nul
if errorlevel 1 goto bad_artifact

:copy_loop
if "%~1"=="" goto done
if not exist "%~1\plugins\" goto copy_failed
echo Copying "%source_file%" to "%~1\plugins"
copy /y "%source_file%" "%~1\plugins\" >nul
if errorlevel 1 goto copy_failed
shift
goto copy_loop

:build_failed
echo MMOCore build failed. No JAR was copied.
goto failed

:bad_artifact
echo Expected one complete shaded MMOCore JAR in target. No JAR was copied.
goto failed

:copy_failed
echo Could not copy the MMOCore JAR to "%~1\plugins".
goto failed

:done
popd
exit /b 0

:failed
popd
exit /b 1

