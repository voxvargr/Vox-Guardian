@echo off
cd /d "F:\Vox Guardian"
call gradlew.bat :core-observation:testDebugUnitTest :app:testDebugUnitTest assembleDebug --console=plain > outputs\baseline-test-run.txt 2>&1
echo TEST_EXIT=%ERRORLEVEL% >> outputs\baseline-test-run.txt
