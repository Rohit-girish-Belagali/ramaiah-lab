#!/bin/bash
# Installs or updates CodeLab on the server. Run as root from the uploaded folder:
#   sudo bash setup.sh PUBLIC_IP
set -euo pipefail
PUBLIC_IP="${1:?Give the public IP address of this server}"
[[ "$PUBLIC_IP" =~ ^[0-9]{1,3}(\.[0-9]{1,3}){3}$ ]] || { echo "That is not an IPv4 address."; exit 1; }
HERE="$(cd "$(dirname "$0")" && pwd)"

if ! command -v docker >/dev/null || ! command -v java >/dev/null; then
    apt-get update
    DEBIAN_FRONTEND=noninteractive apt-get install -y docker.io openjdk-17-jdk-headless
fi
systemctl enable --now docker

id codelab >/dev/null 2>&1 || useradd --system --create-home --home-dir /var/lib/codelab --shell /usr/sbin/nologin codelab
usermod -aG docker codelab

echo "Building the sandbox image (takes a few minutes the first time)…"
docker build -t codelab-runner:1 "$HERE/runner"

install -d -m 755 /opt/codelab /opt/codelab/lib
install -m 644 "$HERE/codelab.jar" /opt/codelab/codelab.jar
install -m 644 "$HERE"/lib/*.jar /opt/codelab/lib/
install -d -m 700 -o codelab -g codelab /var/lib/codelab/data /var/lib/codelab/tmp
install -d -m 750 -o root -g codelab /etc/codelab

# A certificate for this IP address. It is kept across updates so students keep the same file.
if [ ! -f /etc/codelab/server.p12 ] || ! grep -qx "$PUBLIC_IP" /etc/codelab/ip 2>/dev/null; then
    export KEYPASS="$(head -c 24 /dev/urandom | base64 | tr -dc 'A-Za-z0-9')"
    rm -f /etc/codelab/server.p12
    keytool -genkeypair -alias codelab -keyalg RSA -keysize 3072 -validity 365 -dname "CN=CodeLab" \
        -ext "SAN=ip:$PUBLIC_IP" -storetype PKCS12 -keystore /etc/codelab/server.p12 -storepass:env KEYPASS
    keytool -exportcert -rfc -alias codelab -keystore /etc/codelab/server.p12 -storepass:env KEYPASS \
        -file /etc/codelab/server.crt
    (umask 077; echo "CODELAB_KEYSTORE_PASSWORD=$KEYPASS" > /etc/codelab/env)
    echo "$PUBLIC_IP" > /etc/codelab/ip
    unset KEYPASS
fi
chown root:codelab /etc/codelab/server.p12
chmod 640 /etc/codelab/server.p12
chmod 644 /etc/codelab/server.crt

# Email settings are optional and filled in by the person who runs the server. Never overwritten here.
if [ ! -f /etc/codelab/mail.env ]; then
    install -m 600 -o root -g root "$HERE/mail.env.example" /etc/codelab/mail.env
fi
echo "CODELAB_PUBLIC_URL=https://$PUBLIC_IP:8443" > /etc/codelab/address.env

# PrivateTmp is deliberately not used: Docker must be able to see the folders the server creates.
cat > /etc/systemd/system/codelab.service <<UNIT
[Unit]
Description=CodeLab server
After=docker.service network-online.target
Requires=docker.service

[Service]
User=codelab
SupplementaryGroups=docker
EnvironmentFile=/etc/codelab/env
EnvironmentFile=/etc/codelab/address.env
EnvironmentFile=-/etc/codelab/mail.env
ExecStart=/usr/bin/java -Xmx512m -Djava.io.tmpdir=/var/lib/codelab/tmp -jar /opt/codelab/codelab.jar server --host 0.0.0.0 --port 8443 --data /var/lib/codelab/data --keystore /etc/codelab/server.p12 --sandbox docker --workers $(nproc)
Restart=on-failure
RestartSec=5
NoNewPrivileges=true
ProtectSystem=strict
ProtectHome=true
ReadWritePaths=/var/lib/codelab

[Install]
WantedBy=multi-user.target
UNIT
systemctl daemon-reload
systemctl enable codelab
systemctl restart codelab

for _ in $(seq 1 90); do
    if curl -sf --cacert /etc/codelab/server.crt --resolve "$PUBLIC_IP:8443:127.0.0.1" "https://$PUBLIC_IP:8443/health" >/dev/null; then
        echo "CodeLab is running."
        exit 0
    fi
    sleep 2
done
echo "The server did not start. Recent log:"
journalctl -u codelab -n 40 --no-pager
exit 1
