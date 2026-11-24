param(
    [string[]]$Target,
    [string]$JavaHome
)
$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path $PSScriptRoot -Parent
if ($JavaHome) { $env:JAVA_HOME = (Resolve-Path -LiteralPath $JavaHome).Path }
$targets = @(Get-Content -LiteralPath (Join-Path $projectRoot 'targets.json') -Raw | ConvertFrom-Json)
if ($Target) {
    foreach ($id in $Target) {
        if ($id -notin $targets.id) { throw "Unknown target: $id" }
    }
    $targets = @($targets | Where-Object { $_.id -in $Target })
}
$versionLine = Get-Content -LiteralPath (Join-Path $projectRoot 'gradle.properties') | Where-Object { $_.StartsWith('mod_version=') }
$version = $versionLine.Substring('mod_version='.Length).Trim()
$outputDirectory = Join-Path $projectRoot "dist/$version"
New-Item -ItemType Directory -Path $outputDirectory -Force | Out-Null
Add-Type -AssemblyName System.IO.Compression.FileSystem
$manifest = @()
foreach ($item in $targets) {
    $platformDirectory = Join-Path $projectRoot "platforms/$($item.id)"
    Push-Location -LiteralPath $platformDirectory
    try {
        & ./gradlew.bat clean build
        if ($LASTEXITCODE -ne 0) { throw "Build failed: $($item.id)" }
    } finally { Pop-Location }
    $name = "mcphonebrowser-$($item.id)-$version.jar"
    $source = Join-Path $platformDirectory "build/libs/$name"
    $archive = [IO.Compression.ZipFile]::OpenRead($source)
    try {
        $entries = @($archive.Entries | ForEach-Object { $_.FullName })
        if ($entries | Where-Object { $_ -match 'PortSmoke|NeoProbe|FabricProbe|^com/november/|^de/keksuccino/|^org/cef/' }) {
            throw "Unexpected probe or dependency classes in $name"
        }
        $spi = $archive.GetEntry('META-INF/services/com.november.mcphone.api.client.app.IPhoneApp')
        if (!$spi) { throw "Missing App SPI in $name" }
        $reader = [IO.StreamReader]::new($spi.Open())
        try { $provider = $reader.ReadToEnd().Trim() } finally { $reader.Dispose() }
        if ($provider -ne 'com.mcphone.addon.browser.client.BrowserApp') { throw "Incorrect App SPI in $name" }
        $class = $archive.GetEntry('com/mcphone/addon/browser/client/BrowserApp.class')
        $stream = $class.Open()
        try {
            $header = [byte[]]::new(8)
            $stream.ReadExactly($header)
            $major = [int]$header[6] * 256 + $header[7]
            if ($major -ne ([int]$item.java + 44)) { throw "Incorrect Java bytecode version in $name" }
        } finally { $stream.Dispose() }
        $metadataPath = if ($item.loader -eq 'fabric') { 'fabric.mod.json' } else { 'META-INF/neoforge.mods.toml' }
        $reader = [IO.StreamReader]::new($archive.GetEntry($metadataPath).Open())
        try { $metadata = $reader.ReadToEnd() } finally { $reader.Dispose() }
        if (!$metadata.Contains($version) -or !$metadata.Contains($item.minecraft) -or $metadata.Contains('FabricProbe')) {
            throw "Incorrect metadata in $name"
        }
    } finally { $archive.Dispose() }
    $destination = Join-Path $outputDirectory $name
    Copy-Item -LiteralPath $source -Destination $destination -Force
    $manifest += [ordered]@{ target=$item.id; file=$name; java=$item.java; rinku=$item.rinku; sha256=(Get-FileHash -LiteralPath $destination -Algorithm SHA256).Hash; bytes=(Get-Item -LiteralPath $destination).Length }
}
if (!$Target) {
    $manifest | ConvertTo-Json -Depth 4 | Set-Content -LiteralPath (Join-Path $outputDirectory 'manifest.json') -Encoding utf8
    $manifest | ForEach-Object { "$($_.sha256)  $($_.file)" } | Set-Content -LiteralPath (Join-Path $outputDirectory 'SHA256SUMS.txt') -Encoding utf8
    $bundle = Join-Path $projectRoot "dist/mcphonebrowser-$version-all-targets.zip"
    $bundleFiles = @($manifest | ForEach-Object { Join-Path $outputDirectory $_.file })
    $bundleFiles += Join-Path $outputDirectory 'manifest.json'
    $bundleFiles += Join-Path $outputDirectory 'SHA256SUMS.txt'
    Compress-Archive -LiteralPath $bundleFiles -DestinationPath $bundle -Force
}
Write-Host "Verified $($manifest.Count) browser builds in $outputDirectory"
