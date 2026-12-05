@echo off
setlocal enabledelayedexpansion

set "DEST=%USERPROFILE%\Downloads"
if not exist "%DEST%" mkdir "%DEST%"

for %%D in (
    "c:\Mods developer\pigomc-main\pigomc-main\neoforge-1.21.1"
    "c:\Mods developer\aliendimensions-template-1.21.1"
    "c:\Mods developer\Requiem 1.21.1"
    "c:\Mods developer\bodycam"
) do (
    echo.
    echo === Building %%~D ===
    pushd "%%~D" || exit /b 1
    if exist "build\libs\*.jar" del /Q "build\libs\*.jar"
    call gradlew.bat build
    if errorlevel 1 (
        echo Build failed in %%~D
        popd
        exit /b 1
    )
    for %%J in ("build\libs\*.jar") do (
        set "NAME=%%~nJ"
        if "!NAME:-sources=!"=="!NAME!" if "!NAME:-javadoc=!"=="!NAME!" if "!NAME:-dev=!"=="!NAME!" (
            echo Copying %%~nxJ to "%DEST%"
            copy /Y "%%J" "%DEST%\" >nul
        )
    )
    popd
)

echo.
echo All 4 mod jars built and copied to "%DEST%".
