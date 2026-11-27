$f = 'core-observation\src\test\kotlin\com\voxguardian\core\observation\SignatureAndSchedulerTest.kt'
Select-String -Path $f -Pattern 'fun ' | ForEach-Object { [Console]::WriteLine($_.LineNumber.ToString() + ': ' + $_.Line.Trim()) }
