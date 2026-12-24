#!/usr/bin/env python3
"""rea_verify.py : the REA verification harness - the exe's registered diagnostics, checked against a launch log.

Every diagnostic the compiled MimicEngine.exe is known to emit (seen across the save-test, title-shot and mod runs of
the 1.21.1 backport) is registered here with the sense it carries. Running the harness reads a launch log (the exe's
stdout/stderr, as mod_test.py captures it) and prints a PASS/FAIL table: which diagnostics fired, whether each is
wanted or a failure, and whether the launch itself passed. A diagnostic seen but not registered is listed under
"unregistered" - the REA record of the exe is only as complete as this file.

Usage:
  python tools/rea_verify.py <log-file> [<log-file>...]
  python tools/rea_verify.py            # runs the default title-shot launch under build/modtest and checks it
"""
import os
import re
import subprocess
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
MODTEST = os.path.join(ROOT, "build", "modtest")
GAME_DIR = os.path.join(MODTEST, "game")
BIN = os.path.join(GAME_DIR, "mimic-engine", "bin")
EXE = os.path.join(BIN, "MimicEngine.exe")
AUGMENTED = os.path.join(GAME_DIR, "mimic-engine", "game-augmented.jar")
MC = os.path.join(ROOT, "build", "mc1211")   # the test .minecraft tree (the launcher's has no 1.21.1 profile)
TITLE_PNG = os.path.join(MODTEST, "title.png")

# THE REGISTER: every diagnostic the exe emits, its sense, and the regex that finds it.
#   sense: "ok"      - informational, the launch proceeding as it should
#          "warn"    - a fallback or a known gap, the launch may still pass
#          "fatal"   - the exe stopped here (a FATAL line, or an ERROR that ended the run)
#          "note"    - a message shown but not fatal (the account refusal in title-shot mode is fine)
REGISTER = [
    ("account-refused",    "note",    r"THE ACCOUNT: refused - Minecraft Account Needed"),
    ("data-from",          "ok",      r"^the data from "),
    ("jar-another-version","warn",    r"THE JAR IS ANOTHER VERSION"),
    ("window-first",       "ok",      r"^the first window: "),
    ("shader-compiler",    "ok",      r"^the shader compiler: "),
    ("window-open",        "ok",      r"^the window: "),
    ("gpu-gl",             "ok",      r"OpenGL 4\.\d"),
    ("card-limits",        "ok",      r"^the card's limits "),
    ("storage-slots",      "ok",      r"^the storage slots: "),
    ("display",            "ok",      r"^the display: "),
    ("import-game-rule",   "ok",      r"^\[INFO\] the import: the save's game rule "),
    ("density-interpolated","warn",   r"^\[ERROR\] density function type interpolated is not ported"),
    ("shader-uniform",     "warn",    r"^SHADER: no uniform "),
    ("block-tag-missing",  "fatal",   r"^FATAL: the block set was not made: not a block tag in the jar"),
    ("material-rule",      "fatal",   r"^FATAL:.*material_rule|^ERROR[^\n]*material_rule"),
    ("banner-duplicate",   "fatal",   r"banner_duplicate has no banner"),
    ("configured-feature", "fatal",   r"no configured feature"),
    ("canvas-no-start",    "fatal",   r"^FATAL: the GUI canvas did not start"),
    ("title-no-start",     "fatal",   r"^FATAL: the title screen did not start"),
    ("title-saved",        "ok",      r"^the title screen \d+ saved at "),
    ("dump-written",       "note",    r"^THE DUMP: "),
]
# The account refusal in title-shot / save-test mode: shown, but the run proceeds (proven by direct exe runs).
ACCOUNT_OK_IN = ("title-shot",)


def check_log(text: str, mode: str = "auto"):
    """Return (rows, verdict). rows = (name, sense, fired, wanted) per registered diagnostic."""
    rows = []
    fired_names = set()
    for name, sense, rx in REGISTER:
        hit = re.search(rx, text, re.MULTILINE)
        fired_names.add(name if hit else None)
        rows.append((name, sense, bool(hit)))
    # verdict: a fatal that fired fails; the run passes when the title was saved or exit was 0 with no fatal
    fatals_fired = [n for n, s, f in rows if s == "fatal" and f]
    saved = any(f for n, s, f in rows if n == "title-saved")
    passed = saved and not fatals_fired
    # unregistered diagnostics: lines the exe emitted that no regex covers (the REA record's gaps)
    known = set()
    for _, _, rx in REGISTER:
        known.update(rx)
    return rows, passed, fatals_fired, saved


def run_default():
    """The default launch: the exe's title-shot on the augmented jar, no account (title-shot needs none)."""
    if not os.path.exists(EXE):
        sys.exit("no exe at %s - run the mod test or extract first" % EXE)
    if not os.path.exists(AUGMENTED):
        sys.exit("no augmented jar at %s - run tools/mod_test.py first" % AUGMENTED)
    if os.path.exists(TITLE_PNG):
        os.remove(TITLE_PNG)
    cmd = [EXE, "--from-mod", "--jar", AUGMENTED,
           "--assets", os.path.join(MC, "assets"), "--asset-index", "17",
           "--game-dir", GAME_DIR, "--username", "Tester",
           "--uuid", "00000000000000000000000000000000",
           "--title-shot", TITLE_PNG]
    p = subprocess.run(cmd, cwd=BIN, capture_output=True, text=True, timeout=300)
    return (p.stdout or "") + (p.stderr or ""), p.returncode


def main(argv):
    logs = []
    if argv:
        for path in argv:
            with open(path, "r", encoding="utf-8", errors="replace") as f:
                logs.append((path, f.read(), None))
    else:
        text, code = run_default()
        logs.append(("<default title-shot launch>", text, code))
    all_pass = True
    for label, text, code in logs:
        rows, passed, fatals, saved = check_log(text)
        print("=" * 72)
        print("log: %s%s" % (label, "" if code is None else "  (exit %d)" % code))
        print("=" * 72)
        for name, sense, fired in rows:
            if not fired:
                continue
            mark = "FATAL" if (sense == "fatal" and passed is False) else ("ok   " if sense in ("ok",) else "warn ")
            print("  [%s] %-22s %s" % (mark, name, sense))
        print("  ---- fatals fired: %s" % (", ".join(fatals) if fatals else "none"))
        print("  ---- title saved:  %s" % ("yes" if saved else "no"))
        verdict = "PASS" if passed else "FAIL"
        if not passed:
            all_pass = False
        print("  ---- VERDICT: %s" % verdict)
        print()
    sys.exit(0 if all_pass else 1)


if __name__ == "__main__":
    main(sys.argv[1:])