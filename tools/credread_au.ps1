# credread_au.ps1 - read all MCLMS credential targets and decode JWT expiries.
$src = @'
using System;using System.Runtime.InteropServices;
public class CredApi {
  [StructLayout(LayoutKind.Sequential)] public struct FT { public uint Lo; public uint Hi; }
  [StructLayout(LayoutKind.Sequential)] public struct CI {
    public uint Flags; public uint Type; [MarshalAs(UnmanagedType.LPWStr)] public string Name;
    [MarshalAs(UnmanagedType.LPWStr)] public string Comment; public FT LastWritten;
    public uint BlobSize; public IntPtr Blob; public uint Persist; public uint AttrCount;
    public IntPtr Attrs; [MarshalAs(UnmanagedType.LPWStr)] public string Alias; [MarshalAs(UnmanagedType.LPWStr)] public string User;
  }
  [DllImport("advapi32",ExactSpelling=true,CharSet=CharSet.Unicode,EntryPoint="CredReadW")]
  public static extern bool CredRead(string target, uint type, uint flags, out IntPtr cred);
}
'@
Add-Type -TypeDefinition $src
$targets = @(
 'MCLMS|d7a6f2b4b2644c86944079f415a3b449',
 'MCLMS|39AF83F5-273F-46CB-9203-E7B95F119BF7|d7a6f2b4b2644c86944079f415a3b449',
 'MCLMS|39AF83F5-273F-46CB-9203-E7B95F119BF7|d7a6f2b4b2644c86944079f415a3b449|001',
 'MCLMS|mojangClientToken',
 'MCLMS|d7a6f2b4b2644c86944079f415a3b449|AzureToken'
)
$nowUtc = (Get-Date).ToUniversalTime()
foreach ($t in $targets) {
  $p = [IntPtr]::Zero
  $ok = [CredApi]::CredRead($t, 1, 0, [ref]$p)
  Write-Output ("=== {0} === ok={1}" -f $t, $ok)
  if (-not $ok) { continue }
  $ci = [Runtime.InteropServices.Marshal]::PtrToStructure($p, [type][CredApi+CI])
  $fticks = [long]$ci.LastWritten.Lo + ([long]$ci.LastWritten.Hi -shl 32)
  $dt = [DateTime]::new(1601,1,1).Add([TimeSpan]::FromTicks($fticks)).ToUniversalTime()
  Write-Output ("  type={0} user={1} lastWrittenUTC={2} blobSize={3}" -f $ci.Type, $ci.User, $dt.ToString('yyyy-MM-dd HH:mm:ss'), $ci.BlobSize)
  if ($ci.BlobSize -le 0) { continue }
  $bytes = New-Object byte[] $ci.BlobSize
  [Runtime.InteropServices.Marshal]::Copy($ci.Blob, $bytes, 0, $ci.BlobSize) | Out-Null
  $txt = [Text.Encoding]::UTF8.GetString($bytes)
  $jwtSeen = $false
  foreach ($m in [regex]::Matches($txt, 'eyJ[A-Za-z0-9_-]+\.eyJ[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+')) {
    $jwtSeen = $true
    $parts = $m.Value.Split('.')
    $payload = $parts[1].Replace('-','+').Replace('_','/')
    $payload = $payload.PadRight([int](($payload.Length + 3) / 4 * 4), '=')
    $json = [Text.Encoding]::UTF8.GetString([Convert]::FromBase64String($payload)) | ConvertFrom-Json
    Write-Output ("  JWT: exp={0} iat={1} auth={2} ver={3} hash={4} xuid={5}" -f $json.exp, $json.iat, $json.auth, $json.ver, $json.hash, $json.xuid)
    if ($json.exp) {
      $expDT = [DateTime]::new(1970,1,1).AddSeconds($json.exp).ToUniversalTime()
      $verdict = if ($expDT -lt $nowUtc) { 'EXPIRED' } else { 'VALID' }
      Write-Output ("  exp = {0} UTC  {1}" -f $expDT.ToString('yyyy-MM-dd HH:mm:ss'), $verdict)
    }
  }
  if (-not $jwtSeen) {
    $head = $txt.Substring(0, [Math]::Min(200, $txt.Length)).Replace("`n", ' ')
    Write-Output ("  blob head: {0}" -f $head)
  }
}