#!/bin/bash
# Arranca servidores de verdad para probar Alkoba Red. Uso: servidores.sh carpeta-de-trabajo. Usuario "ana", contraseña $CLAVE o "clave ñ1".
set -eu
CLAVE=${CLAVE:-clave ñ1}
D=$(realpath "$1"); mkdir -p "$D"/{comun,lectura,sftp,dav,var}
echo "hola desde el NAS" > "$D/comun/leeme.txt"; echo "hola por ssh" > "$D/sftp/leeme.txt"; echo "hola por webdav" > "$D/dav/leeme.txt"
id ana >/dev/null 2>&1 || useradd -M -s /usr/sbin/nologin ana
chown -R ana "$D/comun" "$D/lectura"
cat > "$D/smb.conf" <<S
[global]
  smb ports = 4450
  server min protocol = SMB2
  map to guest = never
  state directory = $D/var
  cache directory = $D/var
  lock directory = $D/var
  pid directory = $D/var
  private dir = $D/var
  ncalrpc dir = $D/var/ncalrpc
  log file = $D/var/log
  passdb backend = tdbsam:$D/var/passdb.tdb
  load printers = no
  disable spoolss = yes
[comun]
  path = $D/comun
  read only = no
[lectura]
  path = $D/lectura
  read only = yes
S
printf '%s\n%s\n' "$CLAVE" "$CLAVE" | smbpasswd -c "$D/smb.conf" -s -a ana
smbd -D -s "$D/smb.conf"
openssl req -x509 -newkey rsa:2048 -nodes -keyout "$D/tls.key" -out "$D/tls.crt" -days 30 -subj /CN=nas.local 2>/dev/null
echo "ana:$CLAVE" | chpasswd; usermod -d "$D/sftp" ana; chown ana "$D/sftp"
ssh-keygen -q -t ed25519 -N '' -f "$D/ssh_ed25519" <<<y >/dev/null; ssh-keygen -q -t rsa -N '' -f "$D/ssh_rsa" <<<y >/dev/null
cat > "$D/sshd.conf" <<S
Port 2222
HostKey $D/ssh_ed25519
HostKey $D/ssh_rsa
PidFile $D/var/sshd.pid
UsePAM no
PasswordAuthentication yes
Subsystem sftp internal-sftp
ForceCommand internal-sftp
S
mkdir -p /run/sshd; "$(command -v sshd)" -f "$D/sshd.conf" -E "$D/sshd.log"
nohup rclone serve webdav "$D/dav" --addr :8080 --user ana --pass "$CLAVE" --cache-dir "$D/var/c2" >"$D/dav.log" 2>&1 &
nohup rclone serve webdav "$D/dav" --addr :8443 --user ana --pass "$CLAVE" --cert "$D/tls.crt" --key "$D/tls.key" --cache-dir "$D/var/c3" >"$D/davs.log" 2>&1 &
sleep 3
for p in 4450 2222 8080 8443; do (exec 3<>"/dev/tcp/127.0.0.1/$p") && echo "$p en marcha"; done
