"""Saca las capturas del registro de un run de «Pantallas»: python3 scripts/ui/shots.py <run_id> <carpeta>"""
import base64, subprocess, sys, os
log = subprocess.run(["gh", "run", "view", sys.argv[1], "--log", "-R", "oluengo/tansu"], capture_output=True, text=True).stdout
out = sys.argv[2]; os.makedirs(out, exist_ok=True)
name, buf, logcat = None, [], []
mode = None
for line in log.splitlines():
    t = line.split("\t", 2)[-1].replace("\ufeff", "")
    t = t.split(" ", 1)[1] if t[:4].isdigit() and " " in t else t
    if t.startswith("=== SHOT "): mode, name = "shot", t[9:].strip(); buf = []; continue
    if t.startswith("=== LOGCAT"): mode = "log"; continue
    if t.startswith("=== END"):
        if mode == "shot" and name: open(f"{out}/{name}.png", "wb").write(base64.b64decode("".join(buf)))
        mode = None; continue
    if mode == "shot": buf.append(t.strip())
    elif mode == "log": logcat.append(t)
open(f"{out}/logcat.txt", "w").write("\n".join(logcat))
print(sorted(os.listdir(out)))
