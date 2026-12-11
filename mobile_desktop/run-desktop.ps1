# Rebuilds the desktop app as fast as it can and opens it again (Windows, for working on the app).
#
#   .\mobile_desktop\run-desktop.ps1                  build what changed, close the app that's open, open the new one
#   .\mobile_desktop\run-desktop.ps1 -NoBuild         just open it again
#   .\mobile_desktop\run-desktop.ps1 -Api http://localhost:18080
#   .\mobile_desktop\run-desktop.ps1 -Stop            close the app and the Gradle kept running for builds
#
# Start the backend on its own first (.\start.cmd backend), so closing the app doesn't stop it.
# Fast because: one Gradle stays running between builds with the Kotlin compiler inside it and Kotlin's incremental build
# for multiplatform on (a change of a few files takes seconds, not minutes); the app runs from copies of its two jars, so
# the next build never waits for it; the classpath is worked out once and only again when a build file changes.
# Plain ASCII and Windows PowerShell 5.1, like start.ps1.

param(
    [switch]$NoBuild,
    [switch]$Stop,
    [string]$Api
)

$ErrorActionPreference = 'Stop'
$Root = $PSScriptRoot
$Build = Join-Path $Root 'build'
$SetupFile = Join-Path $Build 'desktop-run-setup.txt'
$ArgsFile = Join-Path $Build 'desktop-run-args.txt'
$RunJars = Join-Path $Build 'run-jars'
# Always the same, or Gradle starts a second one instead of reusing the one that's running.
$GradleFlags = @('--project-dir', $Root, '--offline', '-q', '--console=plain',
    '-Pkotlin.compiler.execution.strategy=in-process',
    '-Pkotlin.internal.incremental.enableUnsafeOptimizationsForMultiplatform=true',
    '-Dorg.gradle.jvmargs=-Xmx2560m -XX:MaxMetaspaceSize=768m -Dfile.encoding=UTF-8')

function Say([string]$Text) { Write-Host '==> ' -ForegroundColor Green -NoNewline; Write-Host $Text }
function Die([string]$Text) { Write-Host "xx  $Text" -ForegroundColor Red; exit 1 }

function Find-Jdk {
    $candidates = @()
    if ($env:JAVA_HOME) { $candidates += $env:JAVA_HOME }
    $gradleJdks = Join-Path $env:USERPROFILE '.gradle\jdks'
    if (Test-Path $gradleJdks) { $candidates += (Get-ChildItem $gradleJdks -Directory | Where-Object { $_.Name -match '21' } | Sort-Object Name -Descending | ForEach-Object { $_.FullName }) }
    $tools = Join-Path (Split-Path $Root -Parent) '.tools'
    if (Test-Path $tools) { $candidates += (Get-ChildItem $tools -Directory | ForEach-Object { $_.FullName }) }
    foreach ($dir in $candidates) {
        if ((Test-Path (Join-Path $dir 'bin\javac.exe')) -and (Test-Path (Join-Path $dir 'bin\java.exe'))) { return $dir }
    }
    return $null
}

function Invoke-Gradle([string[]]$Arguments) {
    # Called by its full path: cmd skips the current folder when NoDefaultCurrentDirectoryInExePath is set.
    & (Join-Path $Root 'gradlew.bat') @($GradleFlags + $Arguments)
    return $LASTEXITCODE
}

# The app this script opened: the Java whose command line names its argument file.
function Stop-App {
    $running = @(Get-CimInstance Win32_Process -Filter "Name='java.exe'" | Where-Object { $_.CommandLine -like '*desktop-run-args.txt*' })
    foreach ($process in $running) {
        # Closed like a click on its X first, so a sign-in renewal in progress can finish; forced only if it doesn't go.
        $app = Get-Process -Id $process.ProcessId -ErrorAction SilentlyContinue
        if ($app -and $app.CloseMainWindow()) { $app.WaitForExit(6000) | Out-Null }
        Stop-Process -Id $process.ProcessId -Force -ErrorAction SilentlyContinue
        Wait-Process -Id $process.ProcessId -Timeout 10 -ErrorAction SilentlyContinue
    }
}

# The run task's classpath, Java options and main class, asked of Gradle once and again only when a build file changed.
function Get-RunSetup {
    $buildFiles = @('build.gradle.kts', 'settings.gradle.kts', 'gradle.properties', 'gradle\libs.versions.toml',
        'desktopApp\build.gradle.kts', 'shared\build.gradle.kts') | ForEach-Object { Join-Path $Root $_ } | Where-Object { Test-Path $_ }
    $stale = -not (Test-Path $SetupFile)
    if (-not $stale) {
        $made = (Get-Item $SetupFile).LastWriteTimeUtc
        $stale = @($buildFiles | Where-Object { (Get-Item $_).LastWriteTimeUtc -gt $made }).Count -gt 0
    }
    if ($stale) {
        Say 'Working out the classpath (only after a build file changed)'
        $init = Join-Path $Build 'print-run-setup.gradle'
        Set-Content -Path $init -Encoding ASCII -Value @'
gradle.projectsEvaluated {
    def app = gradle.rootProject.project(':desktopApp')
    app.tasks.register('printRunSetup') {
        def run = app.tasks.named('run').get()
        doLast {
            println 'CP=' + run.classpath.asPath
            println 'MAIN=' + run.mainClass.get()
            run.allJvmArgs.each { println 'ARG=' + it }
        }
    }
}
'@
        $output = & (Join-Path $Root 'gradlew.bat') @($GradleFlags + @('--no-configuration-cache', '--init-script', $init, ':desktopApp:printRunSetup'))
        if ($LASTEXITCODE -ne 0) { Die 'Gradle could not say how the app runs (see above).' }
        $lines = @($output | Where-Object { $_ -match '^(CP|MAIN|ARG)=' })
        if (-not ($lines | Where-Object { $_ -like 'CP=*' })) { Die 'Gradle gave no classpath.' }
        Set-Content -Path $SetupFile -Encoding UTF8 -Value $lines
    }
    return Get-Content $SetupFile -Encoding UTF8
}

if (-not (Test-Path $Build)) { New-Item -ItemType Directory -Force $Build | Out-Null }

if ($Stop) {
    Stop-App
    $jdk = Find-Jdk
    if ($jdk) { $env:JAVA_HOME = $jdk }
    & (Join-Path $Root 'gradlew.bat') --stop | Out-Null
    Say 'The app and the build Gradle are stopped.'
    exit 0
}

$jdk = Find-Jdk
if (-not $jdk) { Die 'No JDK 21 found. Run .\start.cmd app once: it fetches one.' }
$env:JAVA_HOME = $jdk

if (-not $NoBuild) {
    $started = Get-Date
    Say 'Building what changed'
    if ((Invoke-Gradle @(':desktopApp:jar', ':shared:jvmJar', ':desktopApp:prepareAppResources')) -ne 0) { Die "The app didn't build (see above). The app that was open stays open." }
    Say ('Built in {0:N0} s' -f ((Get-Date) - $started).TotalSeconds)
}

$setup = Get-RunSetup
$classpath = ($setup | Where-Object { $_ -like 'CP=*' } | Select-Object -First 1).Substring(3)
$main = ($setup | Where-Object { $_ -like 'MAIN=*' } | Select-Object -First 1).Substring(5)
$jvmArgs = @($setup | Where-Object { $_ -like 'ARG=*' } | ForEach-Object { $_.Substring(4) })

Stop-App

# Copies of the app's own jars, so the next build can write the real ones while this app runs.
New-Item -ItemType Directory -Force $RunJars | Out-Null
$appJar = Join-Path $Root 'desktopApp\build\libs\desktopApp.jar'
$sharedJar = Join-Path $Root 'shared\build\libs\shared-jvm.jar'
foreach ($jar in @($appJar, $sharedJar)) {
    if (-not (Test-Path $jar)) { Die "$jar is missing: run it once without -NoBuild." }
    Copy-Item $jar $RunJars -Force
    $classpath = $classpath.Replace($jar, (Join-Path $RunJars (Split-Path $jar -Leaf)))
}

if (-not $Api) {
    if ($env:SAPORINI_API_BASE_URL) { $Api = $env:SAPORINI_API_BASE_URL }
    elseif ($env:POS_API_PORT) { $Api = "http://localhost:$($env:POS_API_PORT)" }
    else { $Api = 'http://localhost:8080' }
}

# A Java argument file: the classpath is too long for a comfortable command line, and quoting stays simple.
$quoted = { param($value) '"' + $value.Replace('\', '\\') + '"' }
$argLines = @()
$argLines += $jvmArgs | ForEach-Object { & $quoted $_ }
# The backend as a Java setting: the app is started by Windows below and doesn't get this script's environment.
$argLines += & $quoted ('-Dsaporini.api.baseUrl=' + $Api)
# No class archive (-XX:+AutoCreateSharedArchive, as on Linux): Java can't write one while a security program hooks into
# it (SentinelOne here), and the app then stops at once.
$argLines += '-cp'
$argLines += & $quoted $classpath
$argLines += $main
Set-Content -Path $ArgsFile -Encoding Default -Value $argLines

# Started by Windows (WMI), not as this script's child: a child would hold on to this script's output, so whoever ran the
# script (a terminal, an agent) would wait until the app closes.
$log = Join-Path $Build 'desktop.log'
$java = Join-Path $jdk 'bin\java.exe'
$line = "cmd.exe /d /c `"`"$java`" @`"$ArgsFile`" > `"$log`" 2>&1`""
$hidden = New-CimInstance -ClassName Win32_ProcessStartup -ClientOnly -Property @{ ShowWindow = [uint16]0 }
$started = Invoke-CimMethod -ClassName Win32_Process -MethodName Create `
    -Arguments @{ CommandLine = $line; CurrentDirectory = (Join-Path $Root 'desktopApp'); ProcessStartupInformation = $hidden }
if ($started.ReturnValue -ne 0) { Die "Windows didn't start the app (code $($started.ReturnValue))." }
Say "The app is opening (backend $Api). Its output: $log"
