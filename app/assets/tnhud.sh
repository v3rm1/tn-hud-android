#!/data/data/com.termux/files/usr/bin/env bash
# tnhud: TN-HUD from a script. "tnhud help" says what it can do.
# The key never goes over the line: TN-HUD sends a number used once, and what is asked goes back signed with both.
port=${TNHUD_PORT:-8744}
key=${TNHUD_KEY:-$(cat "$HOME/.config/tnhud/key" 2>/dev/null)}
[ -n "$key" ] || { echo "tnhud: no key. In TN-HUD: Settings, Scripts, Set up in Termux." >&2; exit 2; }
{ exec 3<>"/dev/tcp/127.0.0.1/$port"; } 2>/dev/null || { echo "tnhud: TN-HUD does not answer. Is Scripts on in its settings?" >&2; exit 2; }
IFS=' ' read -r -t 5 hello once <&3
[ "$hello" = TNHUD1 ] || { echo "tnhud: something else answers on port $port" >&2; exit 2; }
ask=
for a in "${@:-help}"; do a=${a//[$'\t\r\n']/ }; ask+="${ask:+$'\t'}$a"; done
sum() { sha256sum | cut -c1-64; }
sign=$(printf '%s' "$key$(printf '%s' "$key$once$ask" | sum)" | sum)
printf '%s %s\n' "$sign" "$ask" >&3
IFS= read -r how <&3
case $how in
  ok) exec cat <&3 ;;
  no) cat <&3 >&2; exit 1 ;;
  *) echo "tnhud: no answer. A new key? Set up in Termux again." >&2; exit 2 ;;
esac
