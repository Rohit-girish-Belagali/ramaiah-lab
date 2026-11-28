#!/bin/bash
# Manages CodeLab on AWS. Set up your own credentials first with `aws configure`.
#   ./deploy.sh up        create the server and install CodeLab   (starts AWS charges)
#   ./deploy.sh update    upload a new build to the same server
#   ./deploy.sh stop      pause the server  (storage and the IP address are still billed)
#   ./deploy.sh start     resume it
#   ./deploy.sh status    show the address and state
#   ./deploy.sh backup    download the class data
#   ./deploy.sh down      delete everything, including all class data
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
STACK="${CODELAB_STACK:-codelab}"
REGION="${AWS_REGION:-ap-south-1}"
TYPE="${CODELAB_INSTANCE_TYPE:-t3.medium}"
KEY_NAME="$STACK-key"
KEY_FILE="$HOME/.ssh/$KEY_NAME.pem"
HOSTS_FILE="$HOME/.ssh/$STACK-known-hosts"
aws_() { aws --region "$REGION" "$@"; }

output() {
    aws_ cloudformation describe-stacks --stack-name "$STACK" \
        --query "Stacks[0].Outputs[?OutputKey=='$1'].OutputValue" --output text
}
confirm() {
    echo "$1"
    read -r -p "Type yes to continue: " answer
    [ "$answer" = "yes" ] || { echo "Cancelled. Nothing changed."; exit 1; }
}
ssh_opts=(-i "$KEY_FILE" -o StrictHostKeyChecking=accept-new -o UserKnownHostsFile="$HOSTS_FILE" -o ConnectTimeout=8)

install_app() {
    local ip="$1"
    "$ROOT/build.sh"
    local bundle="$ROOT/build/server-bundle"
    rm -rf "$bundle" && mkdir -p "$bundle"
    cp -R "$ROOT/dist/codelab.jar" "$ROOT/dist/lib" "$ROOT/deploy/runner" "$ROOT/deploy/server/setup.sh" \
        "$ROOT/deploy/server/mail.env.example" "$bundle/"

    echo "Waiting for the server to accept connections…"
    for _ in $(seq 1 40); do
        ssh "${ssh_opts[@]}" "ubuntu@$ip" true 2>/dev/null && break
        sleep 6
    done
    ssh "${ssh_opts[@]}" "ubuntu@$ip" 'cloud-init status --wait >/dev/null; rm -rf ~/codelab-upload'
    scp "${ssh_opts[@]}" -q -r "$bundle" "ubuntu@$ip:codelab-upload"
    ssh "${ssh_opts[@]}" "ubuntu@$ip" "sudo bash codelab-upload/setup.sh $ip"

    # The folder to hand to students: the app, the server address and its certificate.
    local pack="$ROOT/student-package"
    rm -rf "$pack" && mkdir -p "$pack"
    cp -R "$ROOT/dist/codelab.jar" "$ROOT/dist/lib" "$pack/"
    scp "${ssh_opts[@]}" -q "ubuntu@$ip:/etc/codelab/server.crt" "$pack/codelab-server.crt"
    echo "https://$ip:8443" > "$pack/codelab-server.txt"
    printf '#!/bin/sh\ncd "$(dirname "$0")" && exec java -jar codelab.jar\n' > "$pack/CodeLab.command"
    printf '@echo off\r\ncd /d "%%~dp0"\r\nstart javaw -jar codelab.jar\r\n' > "$pack/CodeLab.bat"
    chmod +x "$pack/CodeLab.command"

    echo
    echo "CodeLab is live at https://$ip:8443"
    echo "Give students the folder: $pack   (they need Java 17 or newer)"
    echo "Teacher's first password:  ssh -i $KEY_FILE ubuntu@$ip sudo cat /var/lib/codelab/data/first-login.txt"
}

command -v aws >/dev/null || { echo "Install the AWS CLI first."; exit 1; }
account() { aws_ sts get-caller-identity --query Account --output text; }

case "${1:-}" in
  up)
    echo "AWS account: $(account)   region: $REGION"
    confirm "This creates one $TYPE server, 20 GB of storage and a public IP address. AWS charges for them until you run './deploy.sh down'."
    if ! aws_ ec2 describe-key-pairs --key-names "$KEY_NAME" >/dev/null 2>&1; then
        [ -e "$KEY_FILE" ] && { echo "$KEY_FILE exists but AWS has no key named $KEY_NAME. Move the file away first."; exit 1; }
        mkdir -p "$HOME/.ssh"
        (umask 077; aws_ ec2 create-key-pair --key-name "$KEY_NAME" --key-type ed25519 \
            --query KeyMaterial --output text > "$KEY_FILE")
    fi
    MY_IP="$(curl -sf --max-time 10 https://checkip.amazonaws.com | tr -d '[:space:]')"
    aws_ cloudformation deploy --stack-name "$STACK" --template-file "$ROOT/deploy/aws/cloudformation.yaml" \
        --parameter-overrides "KeyName=$KEY_NAME" "AdminCidr=$MY_IP/32" "InstanceType=$TYPE"
    install_app "$(output PublicIp)"
    ;;
  update) install_app "$(output PublicIp)" ;;
  stop)   aws_ ec2 stop-instances --instance-ids "$(output InstanceId)" >/dev/null && echo "Stopping. Storage and the IP address are still billed." ;;
  start)  aws_ ec2 start-instances --instance-ids "$(output InstanceId)" >/dev/null && echo "Starting at https://$(output PublicIp):8443" ;;
  status)
    echo "Address: https://$(output PublicIp):8443"
    aws_ ec2 describe-instances --instance-ids "$(output InstanceId)" --query 'Reservations[0].Instances[0].State.Name' --output text
    ;;
  backup)
    file="$ROOT/codelab-backup-$(date +%Y%m%d-%H%M%S).tar.gz"
    (umask 077; ssh "${ssh_opts[@]}" "ubuntu@$(output PublicIp)" 'sudo tar -C /var/lib/codelab -czf - data' > "$file")
    echo "Saved $file (contains student data: keep it private)"
    ;;
  down)
    echo "AWS account: $(account)   region: $REGION"
    confirm "This permanently deletes the server and ALL class data. Run './deploy.sh backup' first if you need it."
    aws_ cloudformation delete-stack --stack-name "$STACK"
    aws_ cloudformation wait stack-delete-complete --stack-name "$STACK"
    rm -f "$HOSTS_FILE"
    echo "Deleted. The SSH key pair $KEY_NAME remains (it costs nothing)."
    ;;
  *) sed -n '2,10p' "$0"; exit 2 ;;
esac
