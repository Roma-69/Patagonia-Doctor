# Publica una version oficial de Patagonia Doctor en GitHub.
#
# 1. Sube versionCode y versionName (X.Y.Z) en app/build.gradle.kts y haz commit y push.
# 2. powershell -ExecutionPolicy Bypass -File publicar.ps1 -Novedades "Que cambio"
#
# Compila, prueba, comprueba la firma y publica el APK. Las apps instaladas lo encuentran solas.
# Con -SoloComprobar revisa todo y no publica nada.

param(
    [string]$Novedades = '',
    [switch]$SoloComprobar
)

$ErrorActionPreference = 'Continue'
Set-Location $PSScriptRoot
$Repo = 'Roma-69/Patagonia-Doctor'

function Fallar($t) { Write-Host "ERROR: $t" -ForegroundColor Red; exit 1 }

$gradle = Get-Content app/build.gradle.kts -Raw
if ($gradle -notmatch 'versionName = "(\d+\.\d+\.\d+)"') { Fallar 'versionName debe tener la forma X.Y.Z.' }
$version = $Matches[1]
if ($gradle -notmatch 'versionCode = (\d+)') { Fallar 'No encontre versionCode.' }
$compilacion = [int]$Matches[1]
# La misma huella que comprueba la app antes de instalar.
$reglas = Get-Content app/src/main/java/com/doctormovil/app/ReglasActualizacion.kt -Raw
if ($reglas -notmatch 'HUELLA = "([0-9a-f]{64})"') { Fallar 'No encontre la huella oficial.' }
$huella = $Matches[1]

if (git status --porcelain) { Fallar 'Hay cambios sin guardar. Haz commit antes de publicar.' }
git fetch -q origin
if ((git rev-parse HEAD) -ne (git rev-parse origin/main)) { Fallar 'El codigo local y el de GitHub no coinciden. Haz push antes de publicar.' }

$json = gh api "repos/$Repo/releases?per_page=100"
if ($LASTEXITCODE -ne 0) { Fallar 'No pude consultar GitHub.' }
foreach ($p in @($json | ConvertFrom-Json | ForEach-Object { $_ })) {
    if ($p.tag_name -match '^v(\d+\.\d+\.\d+)$' -and [version]$Matches[1] -ge [version]$version) { Fallar "Ya esta publicada la $($p.tag_name)." }
    if ($p.body -match 'Compilaci.n: (\d+)' -and [int]$Matches[1] -ge $compilacion) { Fallar "La $($p.tag_name) ya uso la compilacion $($Matches[1]). Sube versionCode." }
}

if (-not $env:JAVA_HOME) { $env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr' }
& .\gradlew.bat testDebugUnitTest lintRelease assembleRelease --console=plain -q
if ($LASTEXITCODE -ne 0) { Fallar 'No compila o falla alguna prueba.' }

$compilado = 'app/build/outputs/apk/release/app-release.apk'
if (-not (Test-Path $compilado)) { Fallar 'No hay APK firmado. Falta la linea firma= en local.properties.' }
$tools = Get-ChildItem "$env:LOCALAPPDATA\Android\Sdk\build-tools" -Directory | Sort-Object Name -Descending | Select-Object -First 1
$firma = & "$($tools.FullName)\apksigner.bat" verify --print-certs $compilado
if ($LASTEXITCODE -ne 0 -or -not ($firma -match "certificate SHA-256 digest: $huella")) { Fallar 'El APK no lleva la firma oficial.' }

$apk = "Patagonia-Doctor-$version.apk"
Copy-Item $compilado $apk -Force
$sha = (Get-FileHash $apk -Algorithm SHA256).Hash.ToLower()
Write-Host "Patagonia Doctor $version (compilacion $compilacion) lista. SHA-256: $sha" -ForegroundColor Green
if ($SoloComprobar) { exit 0 }
if (-not $Novedades.Trim()) { Fallar 'Falta -Novedades "Que cambio".' }

$notas = New-TemporaryFile
$o = [char]0x00F3
[IO.File]::WriteAllText($notas.FullName, "$Novedades`n`nCompilaci${o}n: $compilacion`nSHA-256: ``$sha``", (New-Object Text.UTF8Encoding $false))
gh release create "v$version" $apk --repo $Repo --target main --title "Patagonia Doctor $version" --notes-file $notas.FullName
$codigo = $LASTEXITCODE
Remove-Item $notas.FullName
if ($codigo -ne 0) { Fallar "No se pudo publicar. Revisa https://github.com/$Repo/releases por si quedo a medias." }
