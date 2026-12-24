# dump_au.ps1 - watch the AU launch output; once script-engine coremod loading starts,
# take jstack thread dumps of the java process every 12s to see whether the main thread
# is deadlocked or just slow. Usage: powershell -File dump_au.ps1 <outputFile> <dumpDir>
param(
    [Parameter(Mandatory=$true)][string]$OutFile,
    [Parameter(Mandatory=$true)][string]$DumpDir,
    [int]$TimeoutSec = 180
)

$JSTACK = 'E:\JusticianAI\portable\re_tools\jdk21\jdk-21.0.12.1+1\bin\jstack.exe'
New-Item -ItemType Directory -Force -Path $DumpDir | Out-Null

# Phase 1: wait for the script-engine line
$deadline = (Get-Date).AddSeconds($TimeoutSec)
while ((Get-Date) -lt $deadline) {
    if ((Test-Path $OutFile) -and (Select-String -Path $OutFile -Pattern 'script-engine' -Quiet -ErrorAction SilentlyContinue)) {
        Write-Output "[$(Get-Date -Format HH:mm:ss)] script-engine line seen - starting dumps"
        break
    }
    $j = Get-Process java -ErrorAction SilentlyContinue
    if (-not $j) {
        # java not up yet or already gone; keep waiting until deadline
    }
    Start-Sleep -Milliseconds 500
}

# Phase 2: dump every 12s while java lives
$n = 0
while ($n -lt 6) {
    $j = Get-Process java -ErrorAction SilentlyContinue | Select-Object -First 1
    if (-not $j) { Write-Output "[$(Get-Date -Format HH:mm:ss)] java gone - stop dumping"; break }
    $n++
    $f = Join-Path $DumpDir ("dump{0}.txt" -f $n)
    Write-Output "[$(Get-Date -Format HH:mm:ss)] dump $n -> pid $($j.Id)"
    & $JSTACK $j.Id > $f 2>&1
    if ($LASTEXITCODE -ne 0) {
        Write-Output "[$(Get-Date -Format HH:mm:ss)] jstack attach failed ($LASTEXITCODE), trying -F"
        & $JSTACK -F $j.Id > $f 2>&1
    }
    Start-Sleep -Seconds 12
}
Write-Output "[$(Get-Date -Format HH:mm:ss)] dump_au done"