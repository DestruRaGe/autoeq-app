@echo off
rem Pokrece emulator „Medium Phone" (Android 17), instalira debug verziju i ukljucuje mikrofon racunara.
rem Upotreba: tools\emulator.cmd   (iz foldera auto_eq_android)
set SDK=%LOCALAPPDATA%\Android\Sdk
start "" "%SDK%\emulator\emulator.exe" -avd Medium_Phone_API_37.0 -no-boot-anim -gpu auto -allow-host-audio
"%SDK%\platform-tools\adb.exe" -s emulator-5554 wait-for-device
:boot
for /f %%b in ('"%SDK%\platform-tools\adb.exe" -s emulator-5554 shell getprop sys.boot_completed') do if "%%b"=="1" goto ready
timeout /t 2 /nobreak >nul
goto boot
:ready
"%SDK%\platform-tools\adb.exe" -s emulator-5554 install -r app\build\outputs\apk\debug\app-debug.apk
"%SDK%\platform-tools\adb.exe" -s emulator-5554 emu avd hostmicon
"%SDK%\platform-tools\adb.exe" -s emulator-5554 shell am start -n rs.skrivan.autoeq.debug/rs.skrivan.autoeq.MainActivity
