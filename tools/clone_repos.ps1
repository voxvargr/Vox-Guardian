$ErrorActionPreference = 'Continue'
$projectRoot = Split-Path -Parent $PSScriptRoot
Set-Location -LiteralPath $projectRoot
New-Item -ItemType Directory -Force -Path 'vendor-repos' | Out-Null
$repos = @(
    'https://github.com/seemoo-lab/AirGuard',
    'https://github.com/GH0ST3CH/BLE-Hound',
    'https://github.com/benbaker76/Pigtail',
    'https://github.com/VREMSoftwareDevelopment/WiFiAnalyzer',
    'https://github.com/opendroneid/receiver-android',
    'https://github.com/RikkaApps/Shizuku-API'
)
$log = Join-Path $projectRoot 'vendor-repos\clone-log.txt'
foreach ($r in $repos) {
    $name = ($r -split '/')[-1] -replace '\.git$',''
    if (Test-Path -LiteralPath "vendor-repos\$name") {
        [Console]::WriteLine("SKIP $name (exists)")
        continue
    }
    [Console]::WriteLine("CLONE $name ...")
    git clone --depth 1 $r "vendor-repos\$name" 2>&1 | ForEach-Object { [Console]::WriteLine($_) }
}
[Console]::WriteLine('ALL_CLONES_DONE')
