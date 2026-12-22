#!/bin/bash
# Only a one-use DawnLab command, reachable on the private network during the job.
set -euo pipefail
umask 077
cd "$RUNNER_TEMP"
base="$RUNNER_TEMP/dawnlab"
mkdir -m700 "$base"
cd "$base"
user=$(id -un)
[[ "$user" == runner ]]
mv "$RUNNER_TEMP/one-time-host" host
cp "$RUNNER_TEMP/one-time-host.pub" host.pub
ssh-keygen -q -t ed25519 -N '' -f smoke
cat > authorized_keys <<EOF
restrict,pty $(cat smoke.pub)
EOF
cat > service.conf <<EOF
Port 42381
ListenAddress 127.0.0.1
HostKey $base/host
PidFile $base/service.pid
AuthorizedKeysFile $base/authorized_keys
AuthenticationMethods publickey
PasswordAuthentication no
KbdInteractiveAuthentication no
PermitRootLogin no
AllowUsers $user
DisableForwarding yes
PermitUserEnvironment no
PermitUserRC no
X11Forwarding no
MaxSessions 1
MaxAuthTries 2
LoginGraceTime 25
ClientAliveInterval 30
ClientAliveCountMax 3
ForceCommand $base/sign
EOF
cat > sign <<'ENTRY'
#!/bin/bash
set -euo pipefail
umask 077
cd "$(dirname "$0")"
if [[ ! -f live ]]; then
  echo 'PASS restricted local terminal'
  exit 0
fi
[[ "$SSH_ORIGINAL_COMMAND" =~ ^[a-fA-F0-9]{40}$ ]] || exit 2
mkdir single-session || exit 3
trap 'stty echo || true; touch finished' EXIT
stty -echo
source ./paths
echo 'DawnLab 0.2 | one-time Apple development signing'
echo 'Only continue with a test account. This third-party program will use its login to register this phone and request an Apple development certificate.'
echo 'This is sideload on the GitHub Mac. Your typing is hidden. Ctrl+C cancels.'
echo 'The Apple session and signing key are local to this temporary machine.'
echo 'Only the development IPA including the Apple profile is returned.'
touch login-started
"$VIRTUAL_ENV/bin/python" -c 'from sideload.cli import main;raise SystemExit(main())' auth login
touch signed-in
"$VIRTUAL_ENV/bin/python" "$PWD/device.py"
ENTRY
chmod 700 sign
printf 'export VIRTUAL_ENV=%q\nexport PATH=%q\nexport PYTHONPATH=%q\n' \
 "$RUNNER_TEMP/venv" "$RUNNER_TEMP/venv/bin:/usr/bin:/bin:/usr/sbin:/sbin" \
 "$RUNNER_TEMP/sideload-f014cf0254dc7b61133c5a676577f15b1cd42038/src" > paths
cp "$GITHUB_WORKSPACE/ci/dawnlab_device.py" device.py
/usr/sbin/sshd -t -f "$base/service.conf"
/usr/sbin/sshd -D -e -f "$base/service.conf" &
server=$!
private=0
cleanup() {
  kill "$server" 2>/dev/null || true
  if [[ $private == 1 ]]; then sudo /usr/local/bin/tailscale serve --tcp=4422 off >/dev/null 2>&1 || true; fi
}
trap cleanup EXIT
sleep 1
echo "[127.0.0.1]:42381 $(cat host.pub)" > known
ssh -tt -F /dev/null -o ConnectTimeout=6 -o BatchMode=yes -o IdentitiesOnly=yes -o StrictHostKeyChecking=yes \
  -o UserKnownHostsFile="$base/known" -i smoke -p 42381 "$user@127.0.0.1" test-command | grep -F 'PASS restricted local terminal'
echo 'PASS one-time command only; no shell or forwarding'
if [[ "$1" != live ]]; then exit 0; fi
echo 'restrict,pty ssh-ed25519 AAAAC3NzaC1lZDI1NTE5AAAAIKQSXUJFgndu9mdIv9CwMx404vm4TQ/c8gv7S3pXTXUL dawnlab-one-time' > authorized_keys
touch live
sudo /usr/local/bin/tailscale serve --bg --tcp=4422 tcp://127.0.0.1:42381
private=1
echo "Compare this one-time host fingerprint on the Windows signing terminal:"
ssh-keygen -lf host.pub
echo "Ready for one signing session"
for tick in {1..360}; do
  if [[ -f finished ]]; then
    if [[ ! -f signed-in ]]; then echo "Apple sign-in did not complete"; exit 1; fi
    test -s "$RUNNER_TEMP/DawnLab-0.2-device.ipa"
    echo "PASS verified development IPA"
    exit 0
  fi
  sleep 2
done
echo "No finished user session within 12 minutes."
exit 1