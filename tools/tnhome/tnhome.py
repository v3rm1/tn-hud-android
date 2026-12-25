#!/usr/bin/env python3
"""tnhome: TN-HUD's home rows in a terminal, over your own Wi-Fi.

On the phone: Settings > Home on your PC, switch it on; it shows an address and a key. Then here, once:

  python3 tnhome.py pair 192.168.0.20:8743      (asks for the key, so that it stays out of the shell's history)

  python3 tnhome.py           the rows, live, until Ctrl-C (every 5 seconds; --every N)
  python3 tnhome.py once      the rows, once
  python3 tnhome.py json      what the phone sent, for scripts

It only reads. The phone answers at home on the Wi-Fi, and while it is awake; asleep it may take a minute. The key is kept in
~/.config/tnhome (readable by you alone; TNHOME_CONF for another place). Nothing but Python's standard library is needed.
"""
import base64
import getpass
import hashlib
import hmac
import http.client
import json
import os
import secrets
import sys
import time

CONF = os.path.expanduser(os.environ.get("TNHOME_CONF", "~/.config/tnhome"))
BLUE, DIM, RED, ORANGE, RESET = "\033[38;5;111m", "\033[38;5;244m", "\033[38;5;204m", "\033[38;5;215m", "\033[0m"
MARK = {0: "", 1: " ~", 2: " ?", 3: " \u2248"}        # measured, forecast, guess, a forecast that keeps coming true


class Wrong(Exception):
    pass


def mac(key, *parts):
    return hmac.new(key, b"".join(parts), hashlib.sha256).digest()


def read_key(text):
    """the 32 letters and digits as bytes; spaces don't matter"""
    s = "".join(c for c in text.upper() if c in "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567")
    if len(s) != 32:
        raise Wrong("the key has 32 letters and digits; that was %d" % len(s))
    return base64.b32decode(s)


def sign(key, ms, nonce):
    return mac(key, ("GET /rows\n%d\n%s" % (ms, nonce)).encode()).hex()


def stream(key, iv, text):
    k, out = mac(key, b"enc"), bytearray()
    for i in range(0, len(text), 32):
        out += bytes(a ^ b for a, b in zip(text[i:i + 32], mac(k, iv, (i // 32).to_bytes(4, "big"))))
    return bytes(out)


def unseal(key, nonce, blob):
    if len(blob) < 48:
        raise Wrong("the answer is cut short")
    iv, ct, tag = blob[:16], blob[16:-32], blob[-32:]
    if not hmac.compare_digest(tag, mac(mac(key, b"mac"), iv, nonce.encode(), ct)):
        raise Wrong("the answer isn't signed with your key")
    return stream(key, iv, ct).decode("utf-8")


def fetch(host, key, timeout=8):
    ms, nonce = int(time.time() * 1000), secrets.token_hex(16)
    con = http.client.HTTPConnection(host, timeout=timeout)
    try:
        con.request("GET", "/rows", headers={"X-Time": str(ms), "X-Nonce": nonce, "X-Auth": sign(key, ms, nonce)})
        return json.loads(unseal(key, nonce, con.getresponse().read(1 << 20)))
    finally:
        con.close()


def clean(s):
    """no control characters: a notification's text mustn't steer the terminal"""
    return "".join(c for c in str(s) if c.isprintable())


def draw(d, width, colour=True):
    def c(col, s):
        return col + s + RESET if colour else s
    hm = lambda ms: time.strftime("%H:%M", time.localtime(ms / 1000))
    rows = [[clean(r[0]), clean(r[1]), clean(r[2]), int(r[3]), int(r[4])] for r in d["rows"]]
    kw = max([len(r[0]) for r in rows] + [6])
    out = [c(BLUE, "tn-hud") + c(DIM, "  %s  %s" % (clean(d["view"]).lower(), hm(d["at"]))), ""]
    for k, v, right, sure, alert in rows:
        room = max(10, width - kw - 6 - len(right))
        v += MARK.get(sure, "")
        v = v if len(v) <= room else v[:room - 1] + "\u2026"
        out.append(c(RED if alert else DIM, ("! " if alert else "  ") + k.ljust(kw)) + "  " + c(RED if alert else BLUE, v.ljust(room)) + "  " + c(DIM, right))
    if d["events"]:
        out.append("")
    for a, b, title, odds in d["events"]:
        out.append("  " + c(ORANGE, "%s-%s" % (hm(a), hm(b))) + "  " + clean(title) + ("  " + c(DIM, clean(odds)) if odds else ""))
    return "\n".join(out)


def save(host, key_text):
    read_key(key_text)
    os.makedirs(os.path.dirname(CONF) or ".", exist_ok=True)
    with os.fdopen(os.open(CONF, os.O_WRONLY | os.O_CREAT | os.O_TRUNC, 0o600), "w") as f:
        json.dump({"host": host, "key": key_text}, f)
    os.chmod(CONF, 0o600)


def load():
    try:
        with open(CONF) as f:
            d = json.load(f)
        return d["host"], read_key(d["key"])
    except FileNotFoundError:
        raise Wrong("not paired yet: tnhome.py pair <the address the phone shows>")


def main(argv):
    if argv[:1] == ["pair"]:
        if len(argv) != 2:
            raise Wrong("tnhome.py pair <address:8743>")
        save(argv[1], getpass.getpass("the key the phone shows: "))
        print("paired; trying it")
        argv = ["once"]
    host, key = load()
    every = max(2, int(argv[argv.index("--every") + 1])) if "--every" in argv else 5
    width = lambda: os.get_terminal_size().columns if sys.stdout.isatty() else 80
    if argv[:1] == ["json"]:
        print(json.dumps(fetch(host, key), ensure_ascii=False))
        return
    if argv[:1] == ["once"]:
        print(draw(fetch(host, key), width(), sys.stdout.isatty()))
        return
    last, seen = None, 0
    while True:
        note = ""
        try:
            last, seen = fetch(host, key), time.time()
        except (OSError, http.client.HTTPException):
            note = "no answer" + (", last heard %d s ago" % (time.time() - seen) if seen else "") + ": the phone may be asleep or out"
        sys.stdout.write("\033[H\033[2J" + (draw(last, width()) if last else "") + ("\n\n" + DIM + note + RESET if note else "") + "\n")
        sys.stdout.flush()
        time.sleep(every)


if __name__ == "__main__":
    try:
        main(sys.argv[1:])
    except KeyboardInterrupt:
        pass
    except (OSError, http.client.HTTPException) as e:
        sys.exit("no answer from the phone (%s): is it awake, at home and switched on in Settings, with this key?" % e)
    except Wrong as e:
        sys.exit(str(e))
