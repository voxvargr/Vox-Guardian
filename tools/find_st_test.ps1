Select-String -Path 'core-observation\src\test\kotlin\com\voxguardian\core\observation\GuardianEngineTest.kt' -Pattern 'STATIONARY' -Context 4,8 |
  ForEach-Object {
    [Console]::WriteLine('--- match at line ' + $_.LineNumber)
    $_.Context.PreContext | ForEach-Object { [Console]::WriteLine('  PRE: ' + $_) }
    [Console]::WriteLine('  HIT: ' + $_.Line)
    $_.Context.PostContext | ForEach-Object { [Console]::WriteLine('  POST: ' + $_) }
  }
