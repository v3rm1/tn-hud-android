#!/usr/bin/env python3
"""pcbus: the PC end of TN-HUD's "run on my pc".

The phone writes "- 2026-12-24 10:30 RUN k3f9 git pull" to <vault>/phone/ToPC.md. This script pulls the vault, runs each RUN line
that has no answer yet, and writes "- <when> RESULT k3f9 exit 0" with the output indented ("  | line") to phone/FromPC.md,
then commits and pushes the vault so the phone can read it.

Only commands in the allow file run, and never through a shell. The allow file (default ~/.config/pcbus/allow, one entry per line,
# for comments) holds a command ("git pull") or a prefix ending in * ("make *"). Without it nothing runs.

  PCBUS_VAULT   the vault's folder (default ~/Documents/obsidian-dashboard)
  PCBUS_ALLOW   the allow file
  python3 pcbus.py          once
  python3 pcbus.py --watch  every 60 seconds
"""
import os
import re
import shlex
import subprocess
import sys
import time

VAULT = os.path.expanduser(os.environ.get("PCBUS_VAULT", "~/Documents/obsidian-dashboard"))
ALLOW = os.path.expanduser(os.environ.get("PCBUS_ALLOW", "~/.config/pcbus/allow"))
RUN = re.compile(r"^- (\S+ \S+) RUN (\S+) (.+)$")
RESULT = re.compile(r"^- \S+ \S+ RESULT (\S+) exit -?\d+\s*$")


def requests(to_text):
    """[(id, command)] of the RUN lines"""
    out = []
    for ln in to_text.splitlines():
        m = RUN.match(ln)
        if m:
            out.append((m.group(2), m.group(3).strip()))
    return out


def answered(from_text):
    return {m.group(1) for m in (RESULT.match(ln) for ln in from_text.splitlines()) if m}


def pending(to_text, from_text):
    done = answered(from_text)
    return [(i, c) for i, c in requests(to_text) if i not in done]


def allowed(cmd, allow_lines):
    for a in allow_lines:
        a = a.strip()
        if not a or a.startswith("#"):
            continue
        if a.endswith("*"):
            if cmd.startswith(a[:-1]):
                return True
        elif cmd == a:
            return True
    return False


def run(cmd):
    try:
        p = subprocess.run(shlex.split(cmd), capture_output=True, text=True, timeout=120, cwd=os.path.expanduser("~"))
        text = (p.stdout + p.stderr).strip()
        return p.returncode, text
    except subprocess.TimeoutExpired:
        return 124, "timed out after 120 s"
    except Exception as e:  # a missing program, a bad quote
        return 127, "%s: %s" % (type(e).__name__, e)


def result_block(when, rid, code, text):
    lines = text.splitlines()[-30:]
    body = "".join("  | %s\n" % ln[:300] for ln in lines)
    return "- %s RESULT %s exit %d\n%s" % (when, rid, code, body)


def git(*args):
    return subprocess.run(["git", "-C", VAULT] + list(args), capture_output=True, text=True)


def once():
    git("pull", "--rebase", "--autostash")
    to_p, from_p = os.path.join(VAULT, "phone", "ToPC.md"), os.path.join(VAULT, "phone", "FromPC.md")
    to_text = open(to_p).read() if os.path.exists(to_p) else ""
    from_text = open(from_p).read() if os.path.exists(from_p) else ""
    allow = open(ALLOW).read().splitlines() if os.path.exists(ALLOW) else []
    todo = pending(to_text, from_text)
    if not todo:
        return 0
    add = ""
    for rid, cmd in todo:
        when = time.strftime("%Y-%m-%d %H:%M")
        if allowed(cmd, allow):
            code, text = run(cmd)
        else:
            code, text = 126, "not allowed: add it to %s" % ALLOW
        add += result_block(when, rid, code, text)
    with open(from_p, "a") as f:
        f.write(add)
    git("add", "phone/FromPC.md")
    git("commit", "-m", "pcbus: %d answered" % len(todo))
    git("push")
    return len(todo)


if __name__ == "__main__":
    if "--watch" in sys.argv:
        while True:
            once()
            time.sleep(60)
    else:
        print("answered", once())
