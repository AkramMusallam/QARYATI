param(
    [Parameter(Mandatory = $true)] [string] $JarPath,
    [string] $ResultsDirectory = (Join-Path $PSScriptRoot ('../target/k6-results/' + (Get-Date -Format 'yyyyMMdd-HHmmss')))
)

$ErrorActionPreference = 'Stop'
if (-not $env:K6_ADMIN_PASSWORD) { throw 'Set K6_ADMIN_PASSWORD for the seeded benchmark admin.' }
$jar = Get-Item -LiteralPath $JarPath
if ($jar.PSIsContainer) { throw 'JarPath must be the packaged Spring Boot JAR.' }
if (Test-Path -LiteralPath $ResultsDirectory) { throw 'Choose a new results directory.' }

$project = "qaryati-k6-$PID-$(Get-Date -Format 'yyyyMMddHHmmss')"
$composeFile = Join-Path $PSScriptRoot 'compose.yml'
$base = 'http://127.0.0.1:18083'
$previousJar = $env:QARYATI_K6_JAR
$previousCache = $env:QARYATI_K6_CACHE
$listener = [Net.Sockets.TcpListener]::new([Net.IPAddress]::Loopback, 18083)
try { $listener.Start() } finally { $listener.Stop() }
$results = (New-Item -ItemType Directory -Path $ResultsDirectory -Force).FullName

function Invoke-BenchmarkCompose {
    docker compose --ansi never -p $project -f $composeFile @args
    if ($LASTEXITCODE -ne 0) { throw "Benchmark Docker Compose failed with exit code $LASTEXITCODE." }
}

function Invoke-Workload([string] $Script, [string] $Summary) {
    Write-Host "Running $Summary"
    k6 run --quiet --no-color --summary-export (Join-Path $results "$Summary.json") (Join-Path $PSScriptRoot $Script)
    if ($LASTEXITCODE -ne 0) { throw "k6 workload $Summary failed with exit code $LASTEXITCODE." }
}

$env:QARYATI_K6_JAR = $jar.FullName.Replace('\', '/')
$env:QARYATI_K6_CACHE = 'caffeine'
try {
    Invoke-BenchmarkCompose up -d --wait --wait-timeout 120
    k6 run --quiet --no-color (Join-Path $PSScriptRoot 'seed.js')
    if ($LASTEXITCODE -ne 0) { throw 'Benchmark seed failed.' }

    $credentials = @{ username = 'admin'; password = $env:K6_ADMIN_PASSWORD } | ConvertTo-Json -Compress
    $auth = Invoke-RestMethod -Uri "$base/api/v1/auth/login" -Method Post -ContentType 'application/json' -Body $credentials
    $headers = @{ Authorization = "Bearer $($auth.token)" }
    Invoke-Workload 'read-heavy.js' 'read-heavy'

    $cacheOrder = 'none', 'caffeine', 'caffeine', 'none', 'none', 'caffeine'
    for ($index = 0; $index -lt $cacheOrder.Count; $index++) {
        $round = [int][Math]::Floor($index / 2) + 1
        $mode = $cacheOrder[$index]
        $env:QARYATI_K6_CACHE = $mode
        Write-Host "Starting cache round $round with $mode"
        Invoke-BenchmarkCompose up -d --no-deps --force-recreate --wait --wait-timeout 90 app
        k6 run --quiet --no-color --summary-mode disabled --duration 5s (Join-Path $PSScriptRoot 'village-detail.js')
        if ($LASTEXITCODE -ne 0) { throw "Cache warm-up failed for $mode." }
        $backend = (Invoke-RestMethod -Uri "$base/actuator/caches/villages" -Headers $headers).target
        $expected = if ($mode -eq 'none') { 'NoOpCache' } else { 'caffeine' }
        if ($backend -notmatch $expected) { throw "Unexpected cache implementation for $mode`: $backend" }
        Invoke-Workload 'village-detail.js' "detail-$mode-$round"
    }

    Invoke-Workload 'write-authenticated.js' 'write-authenticated'
} finally {
    try { Invoke-BenchmarkCompose down --volumes } finally {
        $env:QARYATI_K6_JAR = $previousJar
        $env:QARYATI_K6_CACHE = $previousCache
    }
}

Write-Host "Saved benchmark summaries to $results"
