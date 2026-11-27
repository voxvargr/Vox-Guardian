@echo off
cd /d "F:\Vox Guardian"
call gradlew.bat assembleDebug --console=plain > build-log.txt 2>&1
echo BUILD_EXIT=%ERRORLEVEL% >> build-log.txt
