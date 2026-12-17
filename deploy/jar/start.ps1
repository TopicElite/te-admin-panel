# Starts the TE Admin Panel from the JAR in this folder, with the settings from panel.env.
# Windows counterpart of start.sh. Runs in the foreground; the Windows service (WinSW, deploy/windows/,
# docs/installation.md "As a Windows service") starts this script too, so both read the same panel.env.
#
#   powershell -ExecutionPolicy Bypass -File .\start.ps1                       # Ctrl+C stops it
#   powershell -ExecutionPolicy Bypass -File .\start.ps1 --server.port=9090    # arguments go to the panel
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
$jar = Get-ChildItem -LiteralPath $PSScriptRoot -File |
    Where-Object { $_.Name -like 'te-admin-panel*' -and $_.Extension -eq '.jar' } |
    Sort-Object Name | Select-Object -First 1
if (-not $jar) {
    [Console]::Error.WriteLine("No te-admin-panel*.jar in $PSScriptRoot.")
    exit 1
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
$javaArguments = @($javaOptions -split '\s+' | Where-Object { $_ -ne '' }) + @('-jar', $jar.FullName) + $args

& $java @javaArguments
exit $LASTEXITCODE
