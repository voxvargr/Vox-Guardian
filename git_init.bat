@echo off
cd /d "F:\Vox Guardian"
if not exist .git (
  git init -b main >> outputs\git-init.txt 2>&1
  git add -A >> outputs\git-init.txt 2>&1
  git -c user.name=VoxVargr -c user.email=voxvargr@local commit -m "Vox Guardian: M0-M6 implementation state after Codex session" >> outputs\git-init.txt 2>&1
  echo GIT_EXIT=%ERRORLEVEL% >> outputs\git-init.txt
) else (
  echo ALREADY_INITIALIZED >> outputs\git-init.txt
)
