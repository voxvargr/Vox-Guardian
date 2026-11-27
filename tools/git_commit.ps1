Set-Location -LiteralPath 'F:\Vox Guardian'
git add -A 2>$null | Out-Null
git -c user.name=VoxVargr -c user.email=voxvargr@local commit -m 'Snapshot: post-Codex M0-M6 implementation state' | ForEach-Object { [Console]::WriteLine($_) }
git log --oneline | ForEach-Object { [Console]::WriteLine($_) }
