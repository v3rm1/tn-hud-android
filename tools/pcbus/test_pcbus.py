import pcbus

TO = "- 2026-12-24 10:30 note without a command\n- 2026-12-24 10:31 RUN a1 git pull\n- 2026-12-24 10:32 RUN b2 make build\n"
FROM = "- 2026-12-24 10:40 RESULT a1 exit 0\n  | Already up to date.\n"

assert pcbus.requests(TO) == [("a1", "git pull"), ("b2", "make build")]
assert pcbus.answered(FROM) == {"a1"}
assert pcbus.pending(TO, FROM) == [("b2", "make build")]
assert pcbus.allowed("git pull", ["# comment", "git pull"])
assert pcbus.allowed("make build", ["make *"])
assert not pcbus.allowed("rm -rf /", ["git pull", "make *"])
assert not pcbus.allowed("git pull && rm x", ["git pull"])
assert not pcbus.allowed("git pull", [])
code, text = pcbus.run("echo hi")
assert code == 0 and text == "hi", (code, text)
code, text = pcbus.run("definitely-not-a-program")
assert code == 127
code, text = pcbus.run("echo 'a b' && echo no-shell")
assert text == "a b && echo no-shell", text       # no shell: && is just an argument
blk = pcbus.result_block("2026-12-24 10:41", "b2", 0, "one\ntwo")
assert blk == "- 2026-12-24 10:41 RESULT b2 exit 0\n  | one\n  | two\n", blk
print("pcbus ok")
