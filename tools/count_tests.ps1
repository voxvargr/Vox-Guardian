# Count test results from latest test run XML reports
$total = 0; $failures = 0; $errors = 0; $skipped = 0
Get-ChildItem -Recurse -Filter '*.xml' -Path 'F:\Vox Guardian\core-observation\build\test-results','F:\Vox Guardian\app\build\test-results' -ErrorAction SilentlyContinue |
  ForEach-Object {
    try {
      [xml]$doc = Get-Content -LiteralPath $_.FullName
      if ($doc.testsuite) {
        $total += [int]$doc.testsuite.tests
        $failures += [int]$doc.testsuite.failures
        $errors += [int]$doc.testsuite.errors
        $skipped += [int]$doc.testsuite.skipped
      }
    } catch {}
  }
[Console]::WriteLine("TOTAL=$total FAILURES=$failures ERRORS=$errors SKIPPED=$skipped")
