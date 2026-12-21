@echo off
setlocal
echo [1/3] Installing Python dependencies...
pip install -r requirements.txt

echo.
echo [2/3] Building standalone PC Drop.exe...
pyinstaller --clean --noconfirm --onefile --windowed --icon=icon.ico --add-data "icon.ico;." --add-data "desktop_assets;desktop_assets" --collect-all customtkinter --hidden-import PIL._tkinter_finder --hidden-import PIL.ImageTk --name "PC Drop" PC_Drop.pyw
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
    echo Portable EXE ready at: dist\PC Drop.exe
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
move /Y "%SETUP_TEMP%\PC_Drop_Setup.exe" "Output\PC_Drop_Setup.exe" >nul || exit /b 1
rmdir "%SETUP_TEMP%"

echo.
echo Build complete!
echo Portable EXE:   dist\PC Drop.exe
echo Windows Setup:  Output\PC_Drop_Setup.exe
pause
