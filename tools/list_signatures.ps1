Select-String -Path 'core-observation\src\main\kotlin\com\voxguardian\core\observation\SignatureDatabase.kt' -Pattern 'SignatureRule\(' |
  ForEach-Object { [Console]::WriteLine($_.Line.Trim()) }
