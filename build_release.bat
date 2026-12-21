@echo off
setlocal
echo [1/3] Installing Python dependencies...
pip install -r requirements.txt

echo.
echo [2/3] Building standalone Just Drop it.exe...
cargo build --locked --release --manifest-path engine/Cargo.toml || exit /b 1
pyinstaller --clean --noconfirm --onefile --windowed --add-binary "engine\target\release\justdrop.dll;." --icon=icon.ico --add-data "icon.ico;." --add-data "desktop_assets;desktop_assets" --collect-all customtkinter --hidden-import PIL._tkinter_finder --hidden-import PIL.ImageTk --name "Just Drop it" PC_Drop.pyw
if errorlevel 1 (
    echo PyInstaller build failed.
    pause
    exit /b 1
)

echo.
echo [3/3] Compiling Windows Installer with Inno Setup...
set "ISCC="
if exist "%ProgramFiles(x86)%\Inno Setup 6\ISCC.exe" set "ISCC=%ProgramFiles(x86)%\Inno Setup 6\ISCC.exe"
if exist "%ProgramFiles%\Inno Setup 6\ISCC.exe" set "ISCC=%ProgramFiles%\Inno Setup 6\ISCC.exe"
if exist "%LOCALAPPDATA%\Programs\Inno Setup 6\ISCC.exe" set "ISCC=%LOCALAPPDATA%\Programs\Inno Setup 6\ISCC.exe"

if "%ISCC%"=="" (
    echo Inno Setup 6 not found. Install via: winget install -e --id JRSoftware.InnoSetup
    echo Portable EXE ready at: dist\Just Drop it.exe
    pause
    exit /b 0
)

rem Build on the Windows temp volume so the resource editor can embed the icon.
set "SETUP_TEMP=%TEMP%\PCDropSetup-%RANDOM%-%RANDOM%"
mkdir "%SETUP_TEMP%" || exit /b 1
"%ISCC%" "/O%SETUP_TEMP%" installer.iss
if errorlevel 1 (
    echo Inno Setup compilation failed.
    pause
    exit /b 1
)
if not exist "Output" mkdir "Output"
move /Y "%SETUP_TEMP%\Just_Drop_it_Setup.exe" "Output\Just_Drop_it_Setup.exe" >nul || exit /b 1
rmdir "%SETUP_TEMP%"

echo.
echo Build complete!
echo Portable EXE:   dist\Just Drop it.exe
echo Windows Setup:  Output\Just_Drop_it_Setup.exe
pause
