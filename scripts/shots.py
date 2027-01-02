import os, re, subprocess, sys, time, xml.etree.ElementTree as ET, zipfile
from xml.sax.saxutils import escape, quoteattr
PKG = "com.aidevance.voicereader"
EMU = ".agents/skills/emulator/scripts/emulator.ts"
os.makedirs("shots", exist_ok=True)

def sh(*a, data=None, check=False, t=120):
    r = subprocess.run(a, input=data, capture_output=True, timeout=t)
    if check and r.returncode: raise SystemExit(f"{a}: {r.stdout.decode()} {r.stderr.decode()}")
    return r.stdout
def adb(*a, **k): return sh("adb", *a, **k)
def log(*a): print(time.strftime("%H:%M:%S"), *a, flush=True)
def shot(name):
    open(f"shots/{name}.png", "wb").write(adb("exec-out", "screencap", "-p")); log("shot", name)
def nodes():
    for _ in range(6):
        out = adb("exec-out", "uiautomator", "dump", "/dev/tty").decode(errors="replace")
        m = re.search(r"<\?xml.*</hierarchy>", out, re.S)
        if m: return list(ET.fromstring(m[0]).iter("node"))
        time.sleep(1)
    log("no dump:", out[:200]); return []
def label(n): return n.get("text") or n.get("content-desc") or ""
def texts(): return [label(n) for n in nodes() if label(n)]
def find(p):
    for n in nodes():
        if re.search(p, label(n)): return [int(x) for x in re.findall(r"\d+", n.get("bounds"))], label(n)
def tap(p, wait=20):
    end = time.time() + wait
    while time.time() < end:
        f = find(p)
        if f:
            (a, b, c, d), name = f
            adb("shell", "input", "tap", str((a + c) // 2), str((b + d) // 2)); log("tap", name[:60]); time.sleep(1.5); return True
        time.sleep(1)
    log("NOT FOUND", p, texts()[:40]); return False
def heard():
    out = adb("shell", f"cat /data/data/{PKG}/no_backup/heard/* 2>/dev/null").decode(errors="replace")
    return sum(int(b) - int(a) for a, b in re.findall(r"(?m)^(\d+) (\d+)", out)) // 1000
def openbook():
    adb("shell", "am", "force-stop", PKG); adb("shell", "monkey", "-p", PKG, "-c", "android.intent.category.LAUNCHER", "1"); time.sleep(6)
    if find("^Close reader$"): return
    if not find("^Read along$"): tap("Wonderful Wizard"); time.sleep(3)

sh("mkdir", "-p", "oz")
for i in range(1, 7):
    sh("curl", "-sfL", "--retry", "3", "-o", f"oz/{i:02}.mp3", f"https://archive.org/download/wonderfulwizardoz6_1705_librivox/wizardoz6_{i:02}_baum_64kb.mp3", check=True)
sh("curl", "-sfL", "--retry", "3", "-o", "oz.epub", "https://www.gutenberg.org/cache/epub/55/pg55-images-3.epub", check=True)
z = zipfile.ZipFile("oz.epub"); pics = [n for n in z.namelist() if re.search(r"cover.*\.(jpe?g|png)$", n, re.I)]
log("covers", pics[:3])
if pics: open("oz/cover.jpg", "wb").write(z.read(pics[0]))
adb("shell", "mkdir -p '/sdcard/testfiles/Audiobooks/The Wonderful Wizard of Oz'")
for f in sorted(os.listdir("oz")): adb("push", f"oz/{f}", "/sdcard/testfiles/Audiobooks/The Wonderful Wizard of Oz/" + f, check=True)
adb("shell", f"run-as {PKG} sh -c 'cat > files/oz.epub'", data=open("oz.epub", "rb").read())
for c in ("enter", "clock -e hhmm 1000", "battery -e level 100 -e plugged false", "network -e wifi show -e level 4 -e mobile hide", "notifications -e visible false"):
    adb("shell", "settings put global sysui_demo_allowed 1; am broadcast -a com.android.systemui.demo -e command " + c)
sh(EMU, "open", "BookOverview"); time.sleep(15); shot("1-library")
books = sh(EMU, "books", "--all").decode(); log(books)
book = [l.rsplit(" | ", 1)[1] for l in books.splitlines() if "Oz" in l][0]
log(sh(EMU, "open", "Settings").decode()[-300:]); time.sleep(5); log(texts()[:30])
tap("^Theme$"); tap("^Dark$"); tap("^Color scheme$"); tap("^Forest$"); time.sleep(2); shot("1-settings"); log(texts()[:30])
adb("shell", "am", "force-stop", PKG)
prefs = f'<?xml version="1.0" encoding="utf-8" standalone="yes" ?>\n<map><string name={quoteattr("file:" + book)}>file:///data/user/0/{PKG}/files/oz.epub</string></map>'
adb("shell", f"run-as {PKG} sh -c 'cat > shared_prefs/reader.xml'", data=prefs.encode())
for l in adb("install", "-r", "app/build/outputs/apk/foss/release/app-foss-release.apk").decode().splitlines(): log(l)
log(adb("shell", "dumpsys", "package", PKG).decode().count("DEBUGGABLE"), "debuggable flags"); log(adb("root")); time.sleep(3); adb("wait-for-device")
openbook(); time.sleep(4); shot("2-player")
ok = tap("^Read along$"); time.sleep(6); shot("3-text"); log(texts()[:25])
tap("^Download speech model")
for _ in range(60):
    if not find(r"speech model| of 29| MB of "): break
    time.sleep(2)
log("model ready"); time.sleep(3)
def pss():
    m = re.search(r"TOTAL PSS:\s+(\d+)", adb("shell", "dumpsys", "meminfo", PKG).decode()); return int(m[1]) // 1024 if m else None
def grow(name, seconds):
    start = time.time()
    while True:
        log(name, round(time.time() - start), "s: heard", heard(), "s, memory", pss(), "MB")
        if time.time() - start > seconds: return
        time.sleep(4)
def opening(name):
    f = find("^Read along$")
    if not f: log("NO BUTTON", texts()[:30]); return
    a, b, c, d = f[0]; start = time.time(); adb("shell", "input", "tap", str((a + c) // 2), str((b + d) // 2))
    for i in range(6):
        open(f"shots/{name}-{i}-{time.time() - start:.1f}s.png", "wb").write(adb("exec-out", "screencap", "-p"))
    log(name, [x[:200] for x in texts() if len(x) > 30][:3])
tap("^Play$"); grow("PAGE OPEN", 60); tap("^Pause$"); shot("4-follow"); tap("^Close reader$")
log(adb("shell", f"run-as {PKG} cat shared_prefs/reader.xml || cat /data/data/{PKG}/shared_prefs/reader.xml").decode(errors="replace")[-700:])
def section(): return [x for x in texts() if re.search(r"^\d+ / \d+$", x)]
for n in ("5-next-chapter", "6-next-chapter-again"):
    tap("^Next track$"); opening(n); log(n, "at once", section()); time.sleep(25); shot(n + "-exact"); log(n, "later", section()); tap("^Close reader$")
tap("^Read along$"); time.sleep(4)
adb("shell", "input", "swipe", "500", "1100", "500", "1100", "1200"); time.sleep(2); shot("7-selected"); log(texts()[-12:])
tap("^Actions$"); time.sleep(2); shot("7-actions")
log("CRASHES", adb("logcat", "-b", "crash", "-d").decode(errors="replace")[:6000])
