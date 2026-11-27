Select-String -Path 'core-observation\src\main\kotlin\com\voxguardian\core\observation\GuardianEngine.kt' -Pattern 'baseline' -Context 2,16 |
  ForEach-Object {
    [Console]::WriteLine('=== line ' + $_.LineNumber)
    $_.Context.PreContext | ForEach-Object { [Console]::WriteLine($_) }
    [Console]::WriteLine('>> ' + $_.Line)
    $_.Context.PostContext | ForEach-Object { [Console]::WriteLine($_) }
  }
