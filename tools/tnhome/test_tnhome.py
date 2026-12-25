"""python3 test_tnhome.py: the same figures as PcHomeTest.java, so both ends agree"""
import tnhome as t

KEY = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
k = t.read_key("abcd efgh ijkl mnop qrst uvwx yz23 4567")
assert k == t.read_key(KEY) and len(k) == 20
n, iv = "00112233445566778899aabbccddeeff", bytes(range(16))
print("sign", t.sign(k, 1700000000000, n))
text = '{"rows":"caf\u00e9, ' + "x" * 40 + '"}'
ct = t.stream(k, iv, text.encode())
blob = iv + ct + t.mac(t.mac(k, b"mac"), iv, n.encode(), ct)
print("seal", blob.hex())
assert t.unseal(k, n, blob) == text
for bad in (blob[:-1] + bytes([blob[-1] ^ 1]), blob[:20] + bytes([blob[20] ^ 1]) + blob[21:], blob[:40]):
    try:
        t.unseal(k, n, bad)
        raise SystemExit("a tampered answer passed")
    except t.Wrong:
        pass
try:
    t.unseal(k, "f" * 32, blob)
    raise SystemExit("an answer to another question passed")
except t.Wrong:
    pass
d = {"at": 0, "view": "NOW", "rows": [["cell", "62%", "", 0, 0], ["rain", "in 12 min\u001b[31m", "", 1, 1]], "events": [[0, 60000, "standup", "83 %"]]}
s = t.draw(d, 60, False)
assert "\u001b" not in s and "! rain" in s and "in 12 min[31m ~" in s and "standup  83 %" in s, s
print("tnhome ok")
