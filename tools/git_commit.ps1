Set-Location -LiteralPath 'F:\Vox Guardian'
git add -A 2>$null | Out-Null
git -c user.name=VoxVargr -c user.email=voxvargr@local commit -m 'Learned location baseline for stationary surveillance awareness' | ForEach-Object { [Console]::WriteLine($_) }
git log --oneline | Select-Object -First 3 | ForEach-Object { [Console]::WriteLine($_) }
