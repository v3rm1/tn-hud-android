#!/data/data/com.termux/files/usr/bin/bash
# One-time setup of the Obsidian vault sync on this phone (run in Termux):
#   bash /sdcard/Download/obsidian-phone/setup.sh
set -e
H=/sdcard/Download/obsidian-phone
V=/storage/emulated/0/Documents/obsidian-dashboard
echo "== installing git, ssh, inotify-tools, flock, gawk, termux-api"
pkg install -y git openssh inotify-tools util-linux gawk termux-api >/dev/null
mkdir -p ~/.ssh ~/bin ~/.termux/boot ~/.obsync
chmod 700 ~/.ssh
[ -f ~/.ssh/obsidian_phone ] || ssh-keygen -q -t ed25519 -N '' -C 'obsidian-phone (Termux)' -f ~/.ssh/obsidian_phone
grep -q 'IdentityFile ~/.ssh/obsidian_phone' ~/.ssh/config 2>/dev/null || printf 'Host github.com\n  IdentityFile ~/.ssh/obsidian_phone\n  IdentitiesOnly yes\n' >> ~/.ssh/config
grep -q '^github.com ssh-ed25519' ~/.ssh/known_hosts 2>/dev/null || echo 'github.com ssh-ed25519 AAAAC3NzaC1lZDI1NTE5AAAAIOMqqnkVzrm0SdG6UOoqKLsabgH5C9okWi0dh2l9GKJl' >> ~/.ssh/known_hosts
install -m 700 $H/obsync $H/obsyncd ~/bin/
install -m 700 $H/boot-obsyncd ~/.termux/boot/obsyncd
grep -q '^allow-external-apps' ~/.termux/termux.properties 2>/dev/null || echo 'allow-external-apps = true' >> ~/.termux/termux.properties
termux-reload-settings 2>/dev/null || true
git config --global --add safe.directory "$V"
git config --global user.name 'v3rm1_UiA'
git config --global user.email "$(git config --global user.email || echo you@example.com)"
git config --global pull.rebase true
grep -q 'HOME/bin' ~/.bashrc 2>/dev/null || echo 'export PATH="$HOME/bin:$PATH"' >> ~/.bashrc
export PATH="$HOME/bin:$PATH"
cp ~/.ssh/obsidian_phone.pub $H/deploy-key.pub
echo
echo "== add this key on GitHub (tick 'Allow write access'):"
echo "   https://github.com/v3rm1/obsidian-dashboard/settings/keys/new"
echo
cat ~/.ssh/obsidian_phone.pub
echo
command -v termux-clipboard-set >/dev/null && termux-clipboard-set < ~/.ssh/obsidian_phone.pub && echo "(copied to the clipboard)"
echo "== waiting for GitHub to accept the key..."
until ssh -o BatchMode=yes -T git@github.com 2>&1 | grep -q 'successfully authenticated'; do sleep 10; done
echo "== key accepted; first sync"
bash ~/bin/obsync && echo "   $(cat ~/.obsync/status)" || { echo "   $(cat ~/.obsync/status)"; exit 1; }
nohup ~/bin/obsyncd >/dev/null 2>&1 &
echo "== done: the vault syncs on its own (and after each restart, through Termux:Boot)."
