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
source ./paths
"$VIRTUAL_ENV/bin/python" "$PWD/../apple_connectivity.py" check
echo 'Apple services reachable. No credentials have been submitted.'
stty echo
echo 'DawnLab 0.2 | Keyboard check: type READY then press Enter. Do not enter your Apple ID yet.'
echo '先输入 READY 并按回车。此时不要输入账号密码。'
while read -r reply; do
  if [[ "$reply" == READY || "$reply" == ready ]]; then break; fi
  echo 'Please type READY first. 请只输入 READY 再按回车。'
done
[[ "${reply:-}" == READY || "${reply:-}" == ready ]] || exit 1
unset reply
echo 'Keyboard OK.'
if [[ ! -f live ]]; then
  echo 'PASS restricted local terminal'
  exit 0
fi
[[ "$SSH_ORIGINAL_COMMAND" =~ ^[a-fA-F0-9]{40}$ ]] || exit 2
mkdir single-session || exit 3
source ./paths
echo 'DawnLab 0.2 | one-time Apple development signing'
echo 'Only continue with a test account. This third-party program will use its login to register this phone and request an Apple development certificate.'
echo 'Apple ID is visible. Password is hidden. Press Enter after each prompt.'
echo '账号正常显示，密码不会显示，逐项回车。请勿分享登录界面或验证码。'
echo 'The Apple session and signing key are local to this temporary machine.'
echo 'Only the development IPA including the Apple profile is returned.'
on_exit() {
  code=$?
  if [[ $code != 0 ]]; then
    echo "Login or signing stopped. Please remember only the error code, never share account details."
    echo "登录或签名未完成，请只记下错误码，不要发送账号信息。按回车可关闭窗口。"
    read -r -t 120 _ || true
  else
    echo 'Signing verified. Press Enter to close.'
    read -r -t 10 _ || true
  fi
  touch finished
}
trap on_exit EXIT
touch login-started
echo '如手机弹出本次登录确认，请核对后允许，按终端提示输入验证码。'
if "$VIRTUAL_ENV/bin/python" "$PWD/login.py"; then
  :
else
  status=$?
  [[ "$status" == 10 ]] || exit 1
  echo '输入 RETRY 并回车可手动重试一次。直接回车结束。'
  read -r -t 120 choice || exit 1
  [[ "$choice" == RETRY ]] || exit 1
  unset choice
  touch retry-started
  "$VIRTUAL_ENV/bin/python" "$PWD/../apple_connectivity.py" check
  "$VIRTUAL_ENV/bin/python" "$PWD/login.py"
fi
touch signed-in
"$VIRTUAL_ENV/bin/python" "$PWD/device.py"
ENTRY
bash -n sign
chmod 700 sign
printf 'export VIRTUAL_ENV=%q\nexport PATH=%q\nexport PYTHONPATH=%q\n' \
 "$RUNNER_TEMP/venv" "$RUNNER_TEMP/venv/bin:/usr/bin:/bin:/usr/sbin:/sbin" \
 "$RUNNER_TEMP/sideload-f014cf0254dc7b61133c5a676577f15b1cd42038/src" > paths
cp "$GITHUB_WORKSPACE/ci/dawnlab_login.py" login.py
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
printf 'READY\n' | ssh -tt -F /dev/null -o ConnectTimeout=6 -o BatchMode=yes -o IdentitiesOnly=yes -o StrictHostKeyChecking=yes \
  -o UserKnownHostsFile="$base/known" -i smoke -p 42381 "$user@127.0.0.1" test-command > "$base/smoke.log"
grep -F 'Keyboard OK.' "$base/smoke.log"
grep -F 'PASS restricted local terminal' "$base/smoke.log"
echo 'PASS one-time command only; no shell or forwarding'
if [[ "$1" != live ]]; then exit 0; fi
echo 'restrict,pty ssh-ed25519 AAAAC3NzaC1lZDI1NTE5AAAAIH/fCOrQjYGWzQ7SHqBU6nnFTQUAq03UmjubQDK0Hm/d dawnlab-one-time' > authorized_keys
touch live
sudo /usr/local/bin/tailscale serve --bg --tcp=4422 tcp://127.0.0.1:42381
private=1
echo "Compare this one-time host fingerprint on the Windows signing terminal:"
ssh-keygen -lf host.pub
echo "Ready for one signing session"
for tick in {1..360}; do
  for stage in login-started failed-input failed-network failed-native-provider failed-authentication failed-two-factor failed-keychain failed-developer-team retry-started signed-in team-selected signature-produced; do
    if [[ -f "$stage" && ! -f "reported-$stage" ]]; then
      echo "Session stage: $stage"
      touch "reported-$stage"
    fi
  done
  if [[ -f finished ]]; then
    if [[ ! -f signed-in ]]; then echo "Apple sign-in did not complete"; exit 1; fi
    if [[ ! -s "$RUNNER_TEMP/DawnLab-0.2-device.ipa" ]]; then echo "Device signing or verification did not complete"; exit 1; fi
    echo "PASS verified development IPA"
    exit 0
  fi
  sleep 2
done
echo "No finished user session within 12 minutes."
exit 1