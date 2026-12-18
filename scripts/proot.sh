#!/bin/bash
set -ex
R=https://packages.termux.dev/apt/termux-main
curl -fsSL $R/dists/stable/main/binary-aarch64/Packages -o Packages
for n in proot libtalloc libandroid-shmem; do
  f=$(awk -v p="$n" '$0=="Package: "p{a=1} a&&/^Filename:/{print $2; exit}' Packages)
  curl -fsSL "$R/$f" -o $n.deb
  dpkg-deb -x $n.deb ext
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
    if [ -e "$U/lib/$need" ]; then
      new="lib$(echo ${need#lib} | sed 's/\.so.*//').so"
      if [ ! -e $J/$new ]; then
        cp -L $U/lib/$need $J/$new
        patchelf --set-soname $new $J/$new
        queue="$queue $new"
      fi
      if [ "$need" != "$new" ]; then patchelf --replace-needed $need $new $J/$cur; fi
    fi
  done
done
ls -la $J
for l in $J/*.so; do echo "$l precisa de: $(patchelf --print-needed $l | tr '\n' ' ')"; done
