export DISPLAY=:1 XDG_RUNTIME_DIR=/tmp/run LIBGL_ALWAYS_SOFTWARE=1 GDK_BACKEND=x11 GSETTINGS_BACKEND=keyfile
export MOZ_DISABLE_CONTENT_SANDBOX=1 MOZ_DISABLE_GMP_SANDBOX=1 MOZ_DISABLE_RDD_SANDBOX=1 MOZ_DISABLE_SOCKET_PROCESS_SANDBOX=1
printf '127.0.0.1 localhost\n::1 localhost\n' > /etc/hosts
dbus-uuidgen --ensure 2>/dev/null
mkdir -p $XDG_RUNTIME_DIR /tmp/.X11-unix ~/.vnc
chmod 700 $XDG_RUNTIME_DIR; chmod 1777 /tmp/.X11-unix
rm -rf /tmp/.X1-lock /tmp/.X11-unix/X1
echo "$1" | vncpasswd -f > ~/.vnc/passwd && chmod 600 ~/.vnc/passwd
Xtigervnc :1 -localhost -rfbport 5901 -SecurityTypes VncAuth -PasswordFile ~/.vnc/passwd -geometry 1600x1000 -depth 24 &
websockify --web /usr/share/novnc 127.0.0.1:6080 127.0.0.1:5901 &
sleep 2
while sleep 4; do
  livre=$(awk '/^MemAvailable/{print $2}' /proc/meminfo)
  [ "$livre" -lt 900000 ] || continue
  pid=$(for f in /proc/[0-9]*; do
    awk -v p=${f#/proc/} '/^Name:/{n=$2} /^VmRSS:/{print $2, p, n}' $f/status 2>/dev/null
  done | sort -rn | awk '$3!~/tos|^X|xf|plank|dbus|websockify|proot|bash|awk|sort|python/{print $2; exit}')
  [ -n "$pid" ] && kill $pid
done &
eval "$(dbus-launch --sh-syntax)"
export DBUS_SESSION_BUS_ADDRESS
( while sleep 2; do
  [ -f /tmp/tos-dpi ] || continue
  d=$(cat /tmp/tos-dpi)
  xfconf-query -c xsettings -p /Xft/DPI -n -t int -s $d && xfconf-query -c xfce4-panel -p /panels/panel-1/size -n -t uint -s $((28*d/96)) && rm -f /tmp/tos-dpi
done ) &
exec startxfce4
