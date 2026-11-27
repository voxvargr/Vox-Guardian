Set-Location -LiteralPath 'F:\Vox Guardian'
git add -A 2>$null | Out-Null
git -c user.name=VoxVargr -c user.email=voxvargr@local commit -m 'Signature expansion: Samsung Find Mobile, smart-glasses, hardware candidates (Pigtail/BLE-Hound, MIT)' | ForEach-Object { [Console]::WriteLine($_) }
git log --oneline | Select-Object -First 2 | ForEach-Object { [Console]::WriteLine($_) }
