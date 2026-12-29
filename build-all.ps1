param(
   [string[]]$Targets = @(
      '1.21-1.21.1',
      '1.21.2-1.21.3',
      '1.21.4',
      '1.21.5',
      '1.21.6-1.21.8',
      '1.21.9-1.21.10',
      '1.21.11',
      '26.1-26.1.2',
      '26.2',
      '26.3',
      '26.4'
   )
)

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $MyInvocation.MyCommand.Path
$dist = Join-Path $root 'dist'
New-Item -ItemType Directory -Force -Path $dist | Out-Null

if (Test-Path 'D:\java25') {
   $env:JAVA_HOME = 'D:\java25'
   $env:PATH = "D:\java25\bin;$env:PATH"
}

foreach ($ver in $Targets) {
   $dir = Join-Path $root "versions\$ver"
   if (-not (Test-Path $dir)) {
      throw "Version directory not found: $dir"
   }
   Write-Host "=== Building $ver ===" -ForegroundColor Cyan
   Push-Location $dir
   try {
      & .\gradlew.bat build --no-daemon
      if ($LASTEXITCODE -ne 0) {
         throw "Build failed for $ver (exit $LASTEXITCODE)"
      }
      $jar = Get-ChildItem (Join-Path $dir 'build\libs') -Filter "fakeplayer-manager-$ver-*.jar" |
         Where-Object { $_.Name -notlike '*-sources.jar' } |
         Select-Object -First 1
      if ($null -eq $jar) {
         throw "Built JAR not found for $ver"
      }
      Copy-Item -Force $jar.FullName (Join-Path $dist $jar.Name)
      Write-Host "OK: dist\$($jar.Name) ($([Math]::Round($jar.Length / 1024, 1)) KB)" -ForegroundColor Green
   } finally {
      Pop-Location
   }
}

Write-Host "`nAll $($Targets.Count) target(s) built into $dist" -ForegroundColor Green
