# Launch "All Ultimate Selection" (NeoForge 21.1.268 / MC 1.21.1 / loader 4.0.45) directly,
# mimicking what the CF app does: BootstrapLauncher + full classpath + CF game args.
# Token: the XBL JWT from Windows Credential Manager (MCLMS|<hash>) - proven usable by the
# IWS account seal (checked 18:22 today with this same October-stamped token).
$ErrorActionPreference = 'Stop'

$src = @"
using System;
using System.Runtime.InteropServices;
public class CredApiL {
  [DllImport("advapi32.dll", CharSet=CharSet.Unicode, SetLastError=true)]
  public static extern bool CredRead(string target, int type, int flags, ref IntPtr cred);
  [DllImport("advapi32.dll")]
  public static extern bool CredFree(IntPtr cred);
}
"@
Add-Type -TypeDefinition $src

$hash = "d7a6f2b4b2644c86944079f415a3b449"
$targets = @(
  "MCLMS|$hash",
  "MCLMS|39AF83F5-273F-46CB-9203-E7B95F119BF7|$hash",
  "LegacyGeneric:target=MCLMS|$hash"
)
$token = $null
foreach ($t in $targets) {
  foreach ($ty in 1, 2, 3) {
    $c = [IntPtr]::Zero
    if ([CredApiL]::CredRead($t, $ty, 0, [ref]$c)) {
      $sz = [Runtime.InteropServices.Marshal]::ReadInt32($c, 0x20)
      $bp = [Runtime.InteropServices.Marshal]::ReadIntPtr($c, 0x28)
      if ($bp -ne [IntPtr]::Zero -and $sz -gt 0) {
        $bytes = New-Object byte[] $sz
        [Runtime.InteropServices.Marshal]::Copy($bp, $bytes, 0, $sz)
        $txt = [Text.Encoding]::UTF8.GetString($bytes)
        $m = [Regex]::Match($txt, 'eyJ[A-Za-z0-9_-]+\.eyJ[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+')
        if ($m.Success) {
          $token = $m.Value
          "TOKEN from target=$t (len $($token.Length))"
          break
        }
      }
      [CredApiL]::CredFree($c) | Out-Null
    }
  }
  if ($token) { break }
}
if (-not $token) { "NO TOKEN FOUND"; exit 1 }

# --- paths ---
$ROOT   = "C:\Users\Desktop\curseforge\minecraft"
$INST   = Join-Path $ROOT "Instances\All Ultimate Selection [The Ultimate All-in-One Mods]"
$VER    = Join-Path $ROOT "Install\versions\neoforge-21.1.268"
$LIBS   = Join-Path $ROOT "Install\libraries"
# Java 25 (epsilon) = the startup-hang fix: JDK 21 Resolver.makeGraph is O(n^3) over
# automatic-module read edges (441 jars -> ~40s silent phase; WER killed attempt 7 at ~36s).
# JDK 24+ carries the one-line guard that flattens the propagation -> near-instant.
# MC 1.21.1/NeoForge 21.1 officially targets 21 but runs on 25 (Nitro/Argentum confirm);
# -Version-21 -XX:+IgnoreUnrecognizedVMOptions keeps the arg list safe either way.
# Override with:  $env:MIMIC_JAVA = "C:\...\java-runtime-delta\bin\java.exe"
$JAVA = if ($env:MIMIC_JAVA) { $env:MIMIC_JAVA } `
        else { Join-Path $ROOT "Install\java\java-runtime-epsilon\bin\java.exe" }
# java -version writes to stderr; with ErrorActionPreference=Stop a 2>&1 redirect
# would raise NativeCommandError -> capture via cmd /c instead.
$JAVA_VER = (cmd /c "`"$JAVA`" -version 2>&1" | Select-Object -First 1)
"USING JAVA: $JAVA"
"  -> $JAVA_VER"
$MCJSON = Join-Path $ROOT "Install\versions\1.21.1\1.21.1.json"
$NFJSON = Join-Path $ROOT "Install\versions\neoforge-21.1.268\neoforge-21.1.268.json"

# --- classpath: neoforge profile libs + inherited 1.21.1 libs ---
function Add-Libs($json, $list) {
  foreach ($lib in $json.libraries) {
    if ($lib.downloads -and $lib.downloads.artifact) {
      $p = Join-Path $LIBS $lib.downloads.artifact.path
      if ((Test-Path $p) -and $seen.Add($p)) { $list.Add($p) }
    }
  }
}
$cp = New-Object System.Collections.Generic.List[string]
$seen = New-Object 'System.Collections.Generic.HashSet[string]' ([StringComparer]::OrdinalIgnoreCase)
$nfj = Get-Content $NFJSON -Raw | ConvertFrom-Json
Add-Libs $nfj $cp
$mcj = Get-Content $MCJSON -Raw | ConvertFrom-Json
# mc libs that neoforge does not already provide (securejarhandler rejects duplicate classpath keys)
foreach ($lib in $mcj.libraries) {
  if ($lib.downloads -and $lib.downloads.artifact) {
    $p = Join-Path $LIBS $lib.downloads.artifact.path
    if ((Test-Path $p) -and $seen.Add($p)) { $cp.Add($p) }
  }
}
foreach ($p in $cp) { [void]$seen.Add($p) }
$cp.Add((Join-Path $VER "neoforge-21.1.268.jar"))
$cpStr = [string]::Join(';', $cp.ToArray())
"classpath entries: $($cp.Count)"

# --- JVM args (from neoforge json) ---
$jvm = @()
foreach ($a in $nfj.arguments.jvm) {
  if ($a -is [string]) { $jvm += $a }
  elseif ($a.PSObject.Properties.Name -contains 'value') {
    $s = $a.value
    if ($a.PSObject.Properties.Name -contains 'rules') {
      $os = $a.rules | Where-Object { $_.os -and $_.os.name -eq 'windows' }
      if ($os -and $os.action -eq 'allow') { $jvm += $s }
    } else { $jvm += $s }
  }
}
$SEP = ';'
$jvm = $jvm | ForEach-Object {
  $_ -replace '\$\{library_directory\}', $LIBS.Replace('\', '\\') `
     -replace '\$\{version_name\}', 'neoforge-21.1.268' `
     -replace '\$\{classpath_separator\}', $SEP
}
"JVM args: $($jvm.Count)"

# --- game args (from neoforge + inherited mc json) ---
$game = @()
foreach ($a in $nfj.arguments.game) {
  if ($a -is [string]) { $game += $a }
  elseif ($a.PSObject.Properties.Name -contains 'value') { $game += $a.value }
}
foreach ($a in $mcj.arguments.game) {
  if ($a -is [string]) { $game += $a }
  elseif ($a.PSObject.Properties.Name -contains 'value') { $game += $a.value }
}
# NOTE: the json game args already carry every option (--username, --gameDir, --assetsDir,
# --assetIndex, --uuid, --accessToken, --userType, --xuid, --versionType, --quickPlay*, --demo...).
# Do NOT append more - jopt-simple rejects duplicate options. Just substitute placeholders.
# substitute the vanilla/forge placeholder tokens the CF app fills in before launching
$subs = @{
  '${auth_player_name}'   = 'AvatarPatch'
  '${version_name}'       = 'neoforge-21.1.268'
  '${game_directory}'     = $INST
  '${assets_root}'        = (Join-Path $ROOT 'Install\assets')
  '${assets_index_name}'  = '17'
  '${auth_uuid}'          = '856609afea9142ea94fed3144014c53d'
  '${auth_access_token}'  = $token
  '${auth_xuid}'          = '2533275031809804'
  '${clientid}'           = 'a93e10-f5fc89-1acc36-31c3af-b54599'
  '${user_type}'          = 'msa'
  '${version_type}'       = 'release'
  '${resolution_width}'   = '1024'
  '${resolution_height}'  = '768'
  '${quickPlayPath}'      = (Join-Path $INST 'Quickplay\5f8927a6-9cc9-4fe3-abc4-09a56ea19251.json')
  '${quickPlaySingleplayer}' = ''
  '${quickPlayMultiplayer}'  = ''
  '${quickPlayRealms}'       = ''
  '${launchTarget}'       = 'forgeclient'
}
$game = $game | ForEach-Object {
  $s = $_
  foreach ($k in $subs.Keys) { $s = $s.Replace($k, $subs[$k]) }
  $s
}
# PowerShell DROPS empty-string arguments when passing to native exes, leaving dangling options
# (jopt: "Option quickPlayRealms requires an argument"). Strip option+empty-value pairs.
$clean = New-Object System.Collections.Generic.List[string]
for ($i = 0; $i -lt $game.Count; $i++) {
  $t = $game[$i]
  if ($t -match '^--' -and $i + 1 -lt $game.Count) {
    $v = $game[$i + 1]
    if ($v -eq '' -or ($t -eq '--quickPlayPath' -and -not (Test-Path -LiteralPath $v))) { $i++; continue }
  }
  $clean.Add($t)
}
$game = $clean.ToArray()
"game args: $($game.Count)"

# --- launch ---
$env:MIMIC_ENGINE_ACCESS_TOKEN = $token
# -XX:+IgnoreUnrecognizedVMOptions: CF's arg list may contain flags removed in Java 25.
$allArgs = @('-Xmx9984M', '-Xms512M', '-XX:+IgnoreUnrecognizedVMOptions') + $jvm + @('-cp', $cpStr, 'cpw.mods.bootstraplauncher.BootstrapLauncher') + $game
# optional headless test: $env:MIMIC_TEST = "title-shot=PATH" / "args=FLAGS" / "os=NAME/ARCH" -> -Dmimic.engine.test=MODE
if ($env:MIMIC_TEST) { $allArgs = @("-Dmimic.engine.test=$env:MIMIC_TEST") + $allArgs; "TEST MODE: $env:MIMIC_TEST" }
"launching java..."
& $JAVA @allArgs
"JAVA EXIT CODE: $LASTEXITCODE"