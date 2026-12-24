# Starts the TE Admin Panel from the JAR in this folder, with the settings from panel.env.
# Windows counterpart of start.sh. Runs in the foreground; the Windows service (WinSW, deploy/windows/,
# docs/installation.md "As a Windows service") starts this script too, so both read the same panel.env.
#
#   powershell -ExecutionPolicy Bypass -File .\start.ps1                       # Ctrl+C stops it
#   powershell -ExecutionPolicy Bypass -File .\start.ps1 --server.port=9090    # arguments go to the panel
#   powershell -ExecutionPolicy Bypass -File .\start.ps1 --rollback            # next start: JAR before the last update
#
# Which JAR and what a panel update does: as in start.sh (current file in PANEL_APP_DIR, exit code 75, way back only
# when the new JAR failed before changing the database; docs/installation.md#panel-update).
#
# Works with Windows PowerShell 5.1 and PowerShell 7. Keep this file ASCII: Windows PowerShell reads
# a file without BOM in the ANSI code page.
$ErrorActionPreference = 'Stop'
Set-Location -LiteralPath $PSScriptRoot

# --- Never as administrator or SYSTEM --------------------------------------------------------------
$identity = [Security.Principal.WindowsIdentity]::GetCurrent()
$principal = New-Object Security.Principal.WindowsPrincipal($identity)
if ($identity.User.Value -eq 'S-1-5-18' -or
    $principal.IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)) {
    [Console]::Error.WriteLine('Do not run the panel as administrator or SYSTEM. Use a normal user, or the ' +
        'service account from docs/installation.md ("As a Windows service").')
    exit 1
}

# --- Settings ---------------------------------------------------------------------------------------
$envFile = Join-Path $PSScriptRoot 'panel.env'
if (-not (Test-Path -LiteralPath $envFile -PathType Leaf)) {
    [Console]::Error.WriteLine('panel.env is missing: copy panel.env.example to panel.env and fill it in.')
    exit 1
}

# Same format as for start.sh and systemd: KEY=value, no quotes, # starts a comment line.
$lineNumber = 0
foreach ($line in Get-Content -LiteralPath $envFile -Encoding UTF8) {
    $lineNumber++
    $trimmed = $line.Trim()
    if ($trimmed -eq '' -or $trimmed.StartsWith('#')) { continue }
    $separator = $line.IndexOf('=')
    if ($separator -lt 1) {
        [Console]::Error.WriteLine("panel.env line ${lineNumber}: expected KEY=value.")
        exit 1
    }
    $key = $line.Substring(0, $separator).Trim()
    if ($key -notmatch '^[A-Za-z_][A-Za-z0-9_]*$') {
        [Console]::Error.WriteLine("panel.env line ${lineNumber}: invalid name '$key'.")
        exit 1
    }
    [Environment]::SetEnvironmentVariable($key, $line.Substring($separator + 1), 'Process')
}

# panel.env holds the database password and the secret key: warn when groups of users may read it.
$broad = @('S-1-1-0', 'S-1-5-11', 'S-1-5-32-545')   # Everyone, Authenticated Users, Users
foreach ($rule in (Get-Acl -LiteralPath $envFile).Access) {
    if ($rule.AccessControlType -ne 'Allow') { continue }
    try { $sid = $rule.IdentityReference.Translate([Security.Principal.SecurityIdentifier]).Value } catch { continue }
    if ($broad -contains $sid) {
        Write-Warning "panel.env is readable by '$($rule.IdentityReference)'. Restrict it (docs/installation.md, 'As a Windows service')."
        break
    }
}

# --- Data folder ------------------------------------------------------------------------------------
if (-not $env:PANEL_DATA_DIR) { $env:PANEL_DATA_DIR = Join-Path $PSScriptRoot 'data' }
New-Item -ItemType Directory -Force -Path $env:PANEL_DATA_DIR | Out-Null

# --- Java and JAR -----------------------------------------------------------------------------------
# An app folder next to the script counts without the variable, so a --rollback by hand finds the same state.
if (-not $env:PANEL_APP_DIR) {
    $env:PANEL_APP_DIR = $PSScriptRoot
    if (Test-Path -LiteralPath (Join-Path $PSScriptRoot 'app') -PathType Container) { $env:PANEL_APP_DIR = Join-Path $PSScriptRoot 'app' }
}
$appDir = $env:PANEL_APP_DIR
$updateDir = Join-Path $env:PANEL_DATA_DIR 'update'
$pendingFile = Join-Path $updateDir 'pending'
$failedFile = Join-Path $updateDir 'failed'

# The launcher's own switch is taken out, everything else goes to the panel.
$rollback = $args -contains '--rollback'
# Windows PowerShell 5.1 marks values of $args that start with a dash as parameters and then passes them on without
# quotes: --x=C:\Program Files\d would reach Java in two pieces. A copy of the string has no such mark.
$panelArgs = @($args | Where-Object { $_ -ne '--rollback' } | ForEach-Object { [string]::Copy($_) })

# A file name only, never a path: the state files are written by the panel and must not point anywhere else.
function Test-JarName([string] $name) {
    return ($name -match '^te-admin-panel(-[0-9A-Za-z.+-]+)?\.jar$') -and ($name -notmatch '\.\.')
}

function Read-State([string] $file, [string] $key) {
    if (-not (Test-Path -LiteralPath $file -PathType Leaf)) { return '' }
    foreach ($line in Get-Content -LiteralPath $file -Encoding UTF8) {
        if ($line.StartsWith("$key=")) { return $line.Substring($key.Length + 1) }
    }
    return ''
}

function Write-Text([string] $file, [string[]] $lines) {
    $temporary = "$file.tmp"
    [IO.File]::WriteAllLines($temporary, $lines)
    Move-Item -LiteralPath $temporary -Destination $file -Force
}

function Set-Current([string] $name) { Write-Text (Join-Path $appDir 'current') @($name) }

function Set-Attempts([int] $count) {
    $lines = Get-Content -LiteralPath $pendingFile -Encoding UTF8 | ForEach-Object { if ($_ -like 'attempts=*') { "attempts=$count" } else { $_ } }
    Write-Text $pendingFile @($lines)
}

function Test-AppJar([string] $name) { return (Test-JarName $name) -and (Test-Path -LiteralPath (Join-Path $appDir $name) -PathType Leaf) }

# The JAR the release shipped stays next to this script; updates land in PANEL_APP_DIR.
function Find-Jar([string] $name) {
    if (-not (Test-JarName $name)) { return $null }
    foreach ($dir in @($appDir, $PSScriptRoot)) {
        $path = Join-Path $dir $name
        if (Test-Path -LiteralPath $path -PathType Leaf) { return $path }
    }
    return $null
}

# Which JAR starts: the file named in `current` of the first folder when there is one, otherwise the highest version
# in all folders (same rule as start.sh). Picking by name would start an older JAR next to a newer one once one is kept for
# going back. Self-contained, so a test can run it alone. Returns the JAR as FileInfo, or an error text as string.
function Select-PanelJar([string[]] $folders) {
    $currentFile = Join-Path $folders[0] 'current'
    if (Test-Path -LiteralPath $currentFile -PathType Leaf) {
        $name = ((Get-Content -LiteralPath $currentFile -Raw) -replace '\s', '')
        if ($name -notmatch '^te-admin-panel(-[0-9A-Za-z.+-]+)?\.jar$' -or $name.Contains('..')) {
            return "current must name a te-admin-panel*.jar in $($folders[0]), found '$name'."
        }
        foreach ($folder in $folders) {
            $named = Join-Path $folder $name
            if (Test-Path -LiteralPath $named -PathType Leaf) { return Get-Item -LiteralPath $named }
        }
        return "current names $name, which is not in $($folders -join ' or ')."
    }
    $ranked = foreach ($folder in $folders) {
        foreach ($file in (Get-ChildItem -LiteralPath $folder -File -ErrorAction SilentlyContinue |
                Where-Object { $_.Name -like 'te-admin-panel*' -and $_.Extension -eq '.jar' })) {
            # A name without a version sorts lowest; a pre-release is older than the release of the same number.
            $key = [pscustomobject]@{ File = $file; Major = 0; Minor = 0; Patch = 0; Release = 0; Pre = '' }
            if ($file.Name -match '^te-admin-panel-(\d+)\.(\d+)\.(\d+)(-[0-9A-Za-z.-]*)?\.jar$') {
                $key.Major = [long]$Matches[1]; $key.Minor = [long]$Matches[2]; $key.Patch = [long]$Matches[3]
                if ($Matches[4]) { $key.Pre = $Matches[4].Substring(1) } else { $key.Release = 1 }
            }
            $key
        }
    }
    $best = $ranked | Sort-Object Major, Minor, Patch, Release, Pre |
        Select-Object -Last 1
    if (-not $best) { return "No te-admin-panel*.jar in $($folders -join ' or ')." }
    return $best.File
}

# What the last update left behind decides the JAR of this start.
function Invoke-Decision {
    if (-not (Test-Path -LiteralPath $pendingFile -PathType Leaf)) { return }
    $target = Read-State $pendingFile 'target'
    $previous = Read-State $pendingFile 'previous'
    $attempts = Read-State $pendingFile 'attempts'
    if (-not (Test-AppJar $target)) {
        [Console]::Error.WriteLine("Panel update: $target is not in $appDir, starting without the update.")
        Move-Item -LiteralPath $pendingFile -Destination (Join-Path $updateDir 'abandoned') -Force
        return
    }
    if ($attempts -eq '' -or $attempts -eq '0') {
        Set-Current $target
        Set-Attempts 1
        [Console]::Error.WriteLine("Panel update: starting $target.")
        return
    }
    $changed = Read-State $failedFile 'changesets'
    if ((Test-Path -LiteralPath $failedFile -PathType Leaf) -and $changed -eq '0' -and (Find-Jar $previous)) {
        # The new JAR failed before it touched the schema: the old one runs on this database as before.
        Set-Current $previous
        $reason = Read-State $failedFile 'reason'
        Write-Text (Join-Path $updateDir 'rolled-back') (@(Get-Content -LiteralPath $pendingFile -Encoding UTF8) + @("reason=$reason"))
        Remove-Item -LiteralPath $pendingFile, $failedFile -Force
        [Console]::Error.WriteLine("Panel update to $target failed before changing the database, back to $previous.")
    } elseif ($attempts -eq '1') {
        Remove-Item -LiteralPath $failedFile -Force -ErrorAction SilentlyContinue
        Set-Attempts 2
        [Console]::Error.WriteLine("Panel update: $target did not start, trying once more.")
    } else {
        [Console]::Error.WriteLine("Panel update to $target failed after changing the database. The previous JAR needs the " +
            "database backup from $updateDir\backup\: restore it, then run start.ps1 --rollback (docs/installation.md#panel-update).")
        exit 1
    }
}

if ($rollback) {
    $previous = Read-State $pendingFile 'previous'
    if (-not $previous) { $previous = Read-State (Join-Path $updateDir 'last') 'previous' }
    if (-not (Find-Jar $previous)) {
        [Console]::Error.WriteLine("No previous JAR known in $appDir or $PSScriptRoot.")
        exit 1
    }
    Set-Current $previous
    Remove-Item -LiteralPath $pendingFile, $failedFile -Force -ErrorAction SilentlyContinue
    [Console]::Error.WriteLine("The next start uses $previous. Restore the database backup first if the schema changed.")
    exit 0
}

$java = 'java'
if ($env:JAVA_HOME) {
    $candidate = Join-Path $env:JAVA_HOME 'bin\java.exe'
    if (Test-Path -LiteralPath $candidate -PathType Leaf) { $java = $candidate }
}
if (-not (Get-Command $java -ErrorAction SilentlyContinue)) {
    [Console]::Error.WriteLine('java not found: install a Java 25 runtime, or set JAVA_HOME in panel.env.')
    exit 1
}

$javaOptions = '-XX:MaxRAMPercentage=75'
if ($env:JAVA_OPTS) { $javaOptions = $env:JAVA_OPTS }

while ($true) {
    Invoke-Decision
    $selected = Select-PanelJar @($appDir, $PSScriptRoot)
    if ($selected -is [string]) {
        [Console]::Error.WriteLine($selected)
        exit 1
    }
    $jar = $selected.FullName
    $env:PANEL_LAUNCHER = '2'
    $env:PANEL_LAUNCHER_JAR = [IO.Path]::GetFileName($jar)
    $javaArguments = @($javaOptions -split '\s+' | Where-Object { $_ -ne '' }) + @('-jar', $jar) + $panelArgs
    & $java @javaArguments
    $code = $LASTEXITCODE
    # 75 = the panel installed an update and wants the new JAR; an unfinished update decides on the next round.
    if ($code -eq 75 -or (Test-Path -LiteralPath $pendingFile -PathType Leaf)) { continue }
    exit $code
}
