Get-ChildItem -Recurse -File -LiteralPath 'F:\Vox Guardian' |
  Where-Object { $_.FullName -notmatch '\\build\\|\\\.git\\|vendor-repos' } |
  ForEach-Object { $_.FullName.Replace('F:\Vox Guardian\','') + ' (' + [math]::Round($_.Length/1KB,1) + ' KB)' }
