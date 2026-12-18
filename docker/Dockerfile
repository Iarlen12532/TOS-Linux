FROM ubuntu:24.04
ENV DEBIAN_FRONTEND=noninteractive
RUN apt-get update && apt-get install -y --no-install-recommends xfce4 xfce4-terminal mousepad ristretto plank dbus-x11 tigervnc-standalone-server tigervnc-tools novnc websockify git ca-certificates curl sassc libglib2.0-dev-bin libxml2-utils gtk2-engines-murrine gtk-update-icon-cache fonts-inter fonts-noto-color-emoji adwaita-icon-theme librsvg2-common
RUN install -d /etc/apt/keyrings \
 && curl -fsSL https://packages.mozilla.org/apt/repo-signing-key.gpg -o /etc/apt/keyrings/mozilla.asc \
 && echo "deb [signed-by=/etc/apt/keyrings/mozilla.asc] https://packages.mozilla.org/apt mozilla main" > /etc/apt/sources.list.d/mozilla.list \
 && printf 'Package: *\nPin: origin packages.mozilla.org\nPin-Priority: 1000\n' > /etc/apt/preferences.d/mozilla \
 && apt-get update && apt-get install -y firefox
RUN apt-get update && apt-get install -y --no-install-recommends librsvg2-bin x11-xserver-utils \
 && rsvg-convert -w 2560 -h 1600 -o /usr/share/backgrounds/tos.png /usr/share/backgrounds/tos.svg \
 && apt-get clean
