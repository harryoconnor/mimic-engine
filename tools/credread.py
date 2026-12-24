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

def decode_jwt(tok):
    parts = tok.split(".")
    out = []
    for i, name in enumerate(("header","payload","signature")):
        if i >= len(parts): break
        try:
            if name == "signature":
                out.append(f"sig={parts[2][:24]}...")
            else:
                out.append(f"{name}={json.loads(b64url(parts[i]))}")
        except Exception as e:
            out.append(f"{name}=<fail {e}>")
    return " ".join(out)

def find_jwts(txt):
    # header.payload.signature, dots allowed inside; loose then validate
    res = []
    for m in re.finditer(r'eyJ[A-Za-z0-9_-]+\.eyJ[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+', txt):
        res.append(m.group(0))
    return res

targets = [
 "MCLMS|d7a6f2b4b2644c86944079f415a3b449",
 "MCLMS|39AF83F5-273F-46CB-9203-E7B95F119BF7|d7a6f2b4b2644c86944079f415a3b449",
 "MCLMS|39AF83F5-273F-46CB-9203-E7B95F119BF7|d7a6f2b4b2644c86944079f415a3b449|001",
 "MCLMS|mojangClientToken",
 "MCLMS|d7a6f2b4b2644c86944079f415a3b449|AzureToken",
]
now = datetime.datetime.now(datetime.timezone.utc)
for t in targets:
    p = c_void_p()
    ok = adv.CredReadW(t, 1, 0, byref(p))
    print("="*70)
    print("TARGET:", t, "ok=", bool(ok), "err=", ctypes.get_last_error() if not ok else 0)
    if not ok: continue
    ci = ctypes.cast(p, POINTER(CRED_W)).contents
    ft = ci.LastWritten.Lo | (ci.LastWritten.Hi << 32)
    dt = datetime.datetime(1601,1,1,tzinfo=datetime.timezone.utc) + datetime.timedelta(microseconds=ft/10)
    print(f"  type={ci.Type} persist={ci.Persist} user={ci.UserName} lastWrittenUTC={dt:%Y-%m-%d %H:%M:%S} blobSize={ci.BlobSize}")
    if not ci.BlobSize or not ci.Blob: continue
    raw = ctypes.string_at(ci.Blob, ci.BlobSize)
    txt = raw.decode("utf-8","replace")
    # MCToken marker?
    mi = txt.find("MCToken ")
    if mi >= 0:
        print(f"  [MCToken marker at {mi}]")
        tail = txt[mi+8:]
        mm = re.match(r'(eyJ[A-Za-z0-9_.-]+)', tail)
        if mm:
            print("  MCToken decoded:", decode_jwt(mm.group(1))[:400])
    jwts = find_jwts(txt)
    print(f"  JWTs found: {len(jwts)}")
    for j in jwts:
        try:
            pl = json.loads(b64url(j.split('.')[1]))
            exp = pl.get("exp")
            verdict = ""
            if exp:
                e = datetime.datetime.fromtimestamp(exp, datetime.timezone.utc)
                verdict = "EXPIRED" if e < now else "VALID"
                verdict += f" ({(e-now)}"
            print("   ", decode_jwt(j)[:300])
            print(f"    exp={exp} -> {e:%Y-%m-%d %H:%M:%S} UTC {verdict}" if exp else f"    exp={exp}")
        except Exception as ex:
            print("    parse fail:", ex)
    if not jwts and mi < 0:
        print("  blob head:", repr(txt[:160]))