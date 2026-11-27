Select-String -Path 'core-observation\src\main\kotlin\com\voxguardian\core\observation\GuardianEngine.kt' -Pattern 'STATIONARY' -CaseSensitive:$false |
  ForEach-Object { [Console]::WriteLine($_.LineNumber.ToString() + ': ' + $_.Line.Trim()) }
