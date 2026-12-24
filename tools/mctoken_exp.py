import ctypes, base64, json, datetime, re
from ctypes import Structure, wintypes, byref, c_void_p, c_wchar_p, POINTER

class FILETIME(Structure):
    _fields_ = [("Lo", wintypes.DWORD), ("Hi", wintypes.DWORD)]

class CRED_W(Structure):
    _fields_ = [
        ("Flags", wintypes.DWORD),
        ("Type", wintypes.DWORD),
        ("TargetName", wintypes.LPWSTR),
        ("Comment", wintypes.LPWSTR),
        ("LastWritten", FILETIME),
        ("BlobSize", wintypes.DWORD),
        ("Blob", wintypes.LPVOID),
        ("Persist", wintypes.DWORD),
        ("AttrCount", wintypes.DWORD),
        ("Attrs", wintypes.LPVOID),
        ("TargetAlias", wintypes.LPWSTR),
        ("UserName", wintypes.LPWSTR),
    ]

adv = ctypes.WinDLL("advapi32", use_last_error=True)
adv.CredReadW.argtypes = [c_wchar_p, wintypes.DWORD, wintypes.DWORD, POINTER(c_void_p)]
adv.CredReadW.restype = wintypes.BOOL

def b64url(seg):
    seg = seg.replace("-","+").replace("_","/")
    seg += "=" * ((4 - len(seg) % 4) % 4)
    return base64.urlsafe_b64decode(seg)

now = datetime.datetime.now(datetime.timezone.utc)
p = c_void_p()
t = "MCLMS|39AF83F5-273F-46CB-9203-E7B95F119BF7|d7a6f2b4b2644c86944079f415a3b449"
ok = adv.CredReadW(t, 1, 0, byref(p))
print("ok=", bool(ok))
ci = ctypes.cast(p, POINTER(CRED_W)).contents
raw = ctypes.string_at(ci.Blob, ci.BlobSize)
txt = raw.decode("utf-8","replace")
print("blob len:", len(txt))
mi = txt.find("MCToken ")
tail = txt[mi+8:]
tok = re.match(r'(eyJ[A-Za-z0-9_-]*\.eyJ[A-Za-z0-9_-]*)', tail).group(1)
print("token prefix len:", len(tok))
print("first 120 chars of token:", tok[:120])

# scan for ANY '.' separators present
print("dot positions in captured token:", [m.start() for m in re.finditer(r'\.', tok)][:10])

# try: find all '.' in full blob after marker
dots = [m.start() for m in re.finditer(r'\.', tail)]
print("all dot positions in tail (first 15):", dots[:15])

# attempt decode of header (should work), then find payload boundaries by scanning
h = re.match(r'(eyJ[A-Za-z0-9_-]+)', tail).group(1)
print("header raw len:", len(h), "header mod4:", len(h)%4)
try:
    print("header:", b64url(h[:len(h)-(len(h)%4)] if len(h)%4 else h))
except Exception as e:
    print("header decode fail:", e)

# Blob is fixed-size: payload continues to end of buffer. Pad to multiple of 4.
pl_seg = tail[tail.index('.')+1:]
print("payload seg len:", len(pl_seg), "mod4:", len(pl_seg)%4)
pl_seg = re.sub(r'[^A-Za-z0-9_+/=-]', '', pl_seg)
print("payload seg len after strip:", len(pl_seg), "mod4:", len(pl_seg)%4)
# blob is fixed-size: payload truncated. Drop trailing chars to reach mod4==0,
# decode incrementing to find longest valid JSON prefix.
base = pl_seg[:len(pl_seg) - (len(pl_seg) % 4)]  # 2388 chars -> 1791 bytes
pl_raw = None
for keep in (len(base), len(base)-2, len(base)-3):
    if keep <= 0: continue
    try:
        cand = b64url(pl_seg[:keep])
        pl_raw = cand
        print(f"decoded {keep} chars -> {len(cand)} bytes")
        break
    except Exception as e:
        print(f"keep={keep} fail: {e}")
if pl_raw is None:
    raise SystemExit("no decodable prefix")
print("payload bytes len:", len(pl_raw))
# find where JWT payload JSON ends (balanced braces)
depth = 0; end = -1
for i, ch in enumerate(pl_raw.decode("utf-8","replace")):
    if ch == "{": depth += 1
    elif ch == "}":
        depth -= 1
        if depth == 0:
            end = i+1; break
print("payload JSON ends at byte:", end, "of", len(pl_raw))
txt2 = pl_raw.decode("utf-8","replace")
print("---- payload decoded head (0-400) ----")
print(repr(txt2[:400]))
print("---- payload decoded tail (-200:) ----")
print(repr(txt2[-200:]))
# qfl is a huge comma list -> find exp/iat/nbf by regex on decoded text
for key in ("exp","iat","nbf","auth","xuid","roles"):
    m = re.search(r'"%s"\s*:\s*("[^"]*"|\[[^\]]*\]|\d+)' % key, txt2)
    if m:
        print(f"{key}: {m.group(0)[:120]}")
    else:
        print(f"{key}: (not present in decoded prefix)")
exp_m = re.search(r'"exp"\s*:\s*(\d+)', txt2)
if exp_m:
    e = datetime.datetime.fromtimestamp(int(exp_m.group(1)), datetime.timezone.utc)
    verdict = "EXPIRED" if e < now else "VALID"
    print(f"\nexp={exp_m.group(1)} -> {e:%Y-%m-%d %H:%M:%S} UTC  {verdict}  (delta {e-now})")
else:
    print("\nexp truncated out of the 2560-byte buffer -> MCToken carries no usable exp here")