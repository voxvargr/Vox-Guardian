@echo off
cd /d "F:\Vox Guardian"
call gradlew.bat :core-observation:testDebugUnitTest :core-model:testDebugUnitTest :app:testDebugUnitTest assembleDebug --console=plain > outputs\build-for-phone.txt 2>&1
echo TEST_EXIT=%ERRORLEVEL% >> outputs\build-for-phone.txt
