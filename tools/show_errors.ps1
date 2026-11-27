Select-String -Path 'F:\Vox Guardian\outputs\baseline-test-run.txt' -Pattern 'e: file' |
  Select-Object -First 12 | ForEach-Object { [Console]::WriteLine($_.Line) }
