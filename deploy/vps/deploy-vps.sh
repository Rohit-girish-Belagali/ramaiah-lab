#!/bin/bash
# Installs or updates Ramaiah Lab on any Ubuntu 22.04 or 24.04 server you can reach with SSH.
#   ./deploy/vps/deploy-vps.sh USER@SERVER_IP            check the server first, then install
#   ./deploy/vps/deploy-vps.sh USER@SERVER_IP --check    only check the server; change nothing
# USER needs sudo. The server's firewall must allow TCP ports 22 and 8443.
set -euo pipefail
TARGET="${1:?Usage: deploy-vps.sh USER@SERVER_IP [--check]}"
MODE="${2:-install}"
HOST="${TARGET#*@}"
[[ "$HOST" =~ ^[0-9]{1,3}(\.[0-9]{1,3}){3}$ ]] || { echo "Use the server's IPv4 address (for example ubuntu@203.0.113.7), not a name."; exit 1; }
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
HOSTS_FILE="$HOME/.ssh/ramaiah-lab-known-hosts"
mkdir -p "$HOME/.ssh"
ssh_opts=(-o StrictHostKeyChecking=accept-new -o UserKnownHostsFile="$HOSTS_FILE" -o ConnectTimeout=10)

echo "== Checking $TARGET"
ssh "${ssh_opts[@]}" "$TARGET" 'bash -s' <<'REMOTE' || { echo "Could not check the server. Fix the problem above and run again."; exit 1; }
set -e
. /etc/os-release
echo "System : $PRETTY_NAME"
case "$VERSION_ID" in 22.04|24.04) ;; *) echo "PROBLEM: only Ubuntu 22.04 and 24.04 are supported."; exit 1;; esac
echo "CPUs   : $(nproc)"
mem=$(awk '/MemTotal/ {print int($2/1024)}' /proc/meminfo); echo "Memory : ${mem} MB"
[ "$mem" -ge 1800 ] || { echo "PROBLEM: at least 2 GB of memory is needed (4 GB is better for a full class)."; exit 1; }
disk=$(df -Pm / | awk 'NR==2 {print $4}'); echo "Free disk: ${disk} MB"
[ "$disk" -ge 8000 ] || { echo "PROBLEM: at least 8 GB of free disk is needed."; exit 1; }
sudo -n true 2>/dev/null && echo "sudo   : works without a password" || echo "sudo   : will ask for your password during install"
echo "Checks passed."
REMOTE

if [ "$MODE" = "--check" ]; then echo "Check only: nothing was installed."; exit 0; fi

echo "== Building"
"$ROOT/build.sh"
bundle="$ROOT/build/server-bundle"
rm -rf "$bundle" && mkdir -p "$bundle"
cp -R "$ROOT/dist/codelab.jar" "$ROOT/dist/lib" "$ROOT/deploy/runner" "$ROOT/deploy/server/setup.sh" "$ROOT/deploy/server/mail.env.example" "$bundle/"

echo "== Uploading and installing (this takes a few minutes the first time)"
ssh "${ssh_opts[@]}" "$TARGET" 'rm -rf ~/codelab-upload'
scp "${ssh_opts[@]}" -q -r "$bundle" "$TARGET:codelab-upload"
ssh -t "${ssh_opts[@]}" "$TARGET" "sudo bash codelab-upload/setup.sh $HOST"

echo "== Making the folder for students"
pack="$ROOT/student-package"
rm -rf "$pack" && mkdir -p "$pack"
cp -R "$ROOT/dist/codelab.jar" "$ROOT/dist/lib" "$pack/"
scp "${ssh_opts[@]}" -q "$TARGET:/etc/codelab/server.crt" "$pack/codelab-server.crt"
echo "https://$HOST:8443" > "$pack/codelab-server.txt"
printf '#!/bin/sh\ncd "$(dirname "$0")" && exec java -jar codelab.jar\n' > "$pack/CodeLab.command"
printf '@echo off\r\ncd /d "%%~dp0"\r\nstart javaw -jar codelab.jar\r\n' > "$pack/CodeLab.bat"
chmod +x "$pack/CodeLab.command"

echo
echo "Ramaiah Lab is running at https://$HOST:8443"
echo "Give students this folder (Java 17 or newer needed): $pack"
echo "Teacher's first password: ssh $TARGET sudo cat /var/lib/codelab/data/first-login.txt"
