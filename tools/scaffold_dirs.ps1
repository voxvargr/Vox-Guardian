$ErrorActionPreference = 'Stop'
$root = 'F:\Vox Guardian'
$dirs = @(
    "$root\gradle",
    "$root\app\src\main\kotlin\com\voxguardian\app",
    "$root\app\src\main\res\values",
    "$root\core-model\src\main\kotlin\com\voxguardian\core\model",
    "$root\core-observation\src\main\kotlin\com\voxguardian\core\observation",
    "$root\core-observation\src\test\kotlin\com\voxguardian\core\observation"
)
foreach ($d in $dirs) {
    New-Item -ItemType Directory -Force -Path $d | Out-Null
    [Console]::WriteLine('OK ' + $d)
}
# Copy gradle wrapper from AirGuard (Apache 2.0, wrapper files are Apache-licensed Gradle bits)
Copy-Item "$root\vendor-repos\AirGuard\gradlew" "$root\gradlew" -Force
Copy-Item "$root\vendor-repos\AirGuard\gradlew.bat" "$root\gradlew.bat" -Force
New-Item -ItemType Directory -Force -Path "$root\gradle\wrapper" | Out-Null
Copy-Item "$root\vendor-repos\AirGuard\gradle\wrapper\gradle-wrapper.jar" "$root\gradle\wrapper\" -Force
[Console]::WriteLine('WRAPPER_COPIED')
