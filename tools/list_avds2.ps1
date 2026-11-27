$out = & 'F:\AndroidSdk\emulator\emulator.exe' -list-avds 2>&1
$out | Set-Content -LiteralPath 'F:\Vox Guardian\avd-list.txt'
[Console]::WriteLine($out)
