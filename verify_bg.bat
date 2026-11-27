@echo off
cd /d "F:\Vox Guardian"
call gradlew.bat assembleDebug testDebugUnitTest --console=plain > outputs\verify-after-codex.txt 2>&1
echo VERIFY_EXIT=%ERRORLEVEL% >> outputs\verify-after-codex.txt
