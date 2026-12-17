#!/bin/bash
set -e
R=https://packages.termux.dev/apt/termux-main
curl -fsSL $R/dists/stable/main/binary-aarch64/Packages -o Packages
deps() { awk -v p="$1" '$0=="Package: "p{a=1;next} a&&/^Depends:/{print;exit} a&&/^$/{exit}' Packages | sed 's/^Depends: //; s/ ([^)]*)//g; s/ *| *[^,]*//g; s/,//g'; }
seen=""; todo="proot"
while [ -n "$todo" ]; do
  set -- $todo; p=$1; shift; todo="$*"
  case " $seen " in *" $p "*) continue;; esac
  seen="$seen $p"
  f=$(awk -v p="$p" '$0=="Package: "p{a=1} a&&/^Filename:/{print $2; exit}' Packages)
  [ -n "$f" ] || continue
  curl -fsSL "$R/$f" -o p.deb && dpkg-deb -x p.deb ext
  todo="$todo $(deps $p)"
done
U=ext/data/data/com.termux/files/usr
J=app/src/main/jniLibs/arm64-v8a
mkdir -p $J
cp $U/bin/proot $J/libproot.so
cp $U/libexec/proot/loader $J/libproot-loader.so
queue="libproot.so"
while [ -n "$queue" ]; do
  set -- $queue; cur=$1; shift; queue="$*"
  for need in $(patchelf --print-needed $J/$cur); do
    [ -e "$U/lib/$need" ] || continue
    new="lib$(echo ${need#lib} | sed 's/\.so.*//').so"
    if [ ! -e $J/$new ]; then
      cp -L $U/lib/$need $J/$new
      patchelf --set-soname $new $J/$new
      queue="$queue $new"
    fi
    [ "$need" = "$new" ] || patchelf --replace-needed $need $new $J/$cur
  done
done
ls -la $J
for l in $J/*.so; do echo "$l precisa de: $(patchelf --print-needed $l | tr '\n' ' ')"; done
