import re, base64, json, datetime, glob, os

now = datetime.datetime.now(datetime.timezone.utc)
roots = [
    os.path.expandvars(r"%APPDATA%\Curseforge\Local Storage\leveldb"),
    os.path.expandvars(r"%APPDATA%\Curseforge\IndexedDB"),
    os.path.expandvars(r"%APPDATA%\Curseforge\Session Storage"),
]
seen = {}
hits = {}
for root in roots:
    for dp, dn, fn in os.walk(root):
        for f in fn:
            p = os.path.join(dp, f)
            try:
                raw = open(p, "rb").read()
            except Exception:
                continue
            n = raw.count(b"eyJ")
            if n:
                hits[os.path.relpath(p, root)] = n
                if n and n < 10:
                    for m in re.finditer(rb"eyJ.{0,60}", raw):
                        print(f"  [{os.path.relpath(p, root)}] {m.group(0)[:70]}")
            txt = raw.decode("utf-8", "replace")
            for m in re.finditer(r"eyJ[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+(?:\.[A-Za-z0-9_-]+)?", txt):
                tok = m.group(0)
                seen.setdefault(tok, os.path.relpath(p, root))
print("files containing 'eyJ':", hits)
# UTF-16 decode pass (Electron localStorage strings are wide)
for root in roots:
    for dp, dn, fn in os.walk(root):
        for f in fn:
            p = os.path.join(dp, f)
            try:
                raw = open(p, "rb").read()
            except Exception:
                continue
            txt = raw.decode("utf-16-le", "replace")
            for m in re.finditer(r"eyJ[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+(?:\.[A-Za-z0-9_-]+)?", txt):
                seen.setdefault(m.group(0), os.path.relpath(p, root) + " (utf16)")
# app.db pass (utf8 + utf16)
for p in [os.path.expandvars(r"%APPDATA%\Curseforge\agent\database\app.db")]:
    raw = open(p, "rb").read()
    for enc in ("utf-8", "utf-16-le"):
        txt = raw.decode(enc, "replace")
        for m in re.finditer(r"eyJ[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+(?:\.[A-Za-z0-9_-]+)?", txt):
            seen.setdefault(m.group(0), "app.db " + enc)
        n = txt.count("accessToken")
        if n:
            print(f"app.db {enc}: accessToken x{n}")
        for m in list(re.finditer(rb"accessToken", raw))[:5]:
            s = raw[m.start():m.start()+300]
            print("  ctx:", s[:200])

def b64url(seg):
    seg = seg.replace("-", "+").replace("_", "/")
    seg += "=" * ((4 - len(seg) % 4) % 4)
    return base64.urlsafe_b64decode(seg)

print(f"total candidate tokens: {len(seen)}")
for tok, src in sorted(seen.items(), key=lambda kv: -len(kv[0])):
    parts = tok.split(".")
    info = [f"len={len(tok)} segs={len(parts)} src={src}"]
    try:
        pl = json.loads(b64url(parts[1]))
        exp = pl.get("exp")
        if exp:
            e = datetime.datetime.fromtimestamp(exp, datetime.timezone.utc)
            verdict = "EXPIRED" if e < now else "VALID"
            info.append(f"exp={exp} -> {e:%Y-%m-%d %H:%M} UTC {verdict}")
        keys = [k for k in ("sub","xuid","auth","ver","auth_player_name","name","displayName","username","accessToken","refresh_token","uuid","profile_id","type") if k in pl]
        for k in keys:
            info.append(f"{k}={str(pl[k])[:60]}")
        if not keys and not exp:
            info.append("payload keys: " + ",".join(list(pl.keys())[:12]))
    except Exception as ex:
        info.append(f"payload fail: {ex}")
    print(" | ".join(info))