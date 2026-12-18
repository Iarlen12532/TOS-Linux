FROM ubuntu:24.04
ENV DEBIAN_FRONTEND=noninteractive
RUN apt-get update && apt-get install -y --no-install-recommends xfce4 xfce4-terminal mousepad ristretto plank dbus-x11 tigervnc-standalone-server tigervnc-tools novnc websockify git ca-certificates curl sassc libglib2.0-dev-bin libxml2-utils gtk2-engines-murrine gtk-update-icon-cache fonts-inter fonts-noto-color-emoji adwaita-icon-theme librsvg2-common librsvg2-bin x11-xserver-utils
RUN install -d /etc/apt/keyrings \
 && curl -fsSL https://packages.mozilla.org/apt/repo-signing-key.gpg -o /etc/apt/keyrings/mozilla.asc \
 && echo "deb [signed-by=/etc/apt/keyrings/mozilla.asc] https://packages.mozilla.org/apt mozilla main" > /etc/apt/sources.list.d/mozilla.list \
 && printf 'Package: *\nPin: origin packages.mozilla.org\nPin-Priority: 1000\n' > /etc/apt/preferences.d/mozilla \
 && apt-get update && apt-get install -y firefox
RUN git clone --depth 1 https://github.com/vinceliuice/WhiteSur-gtk-theme /tmp/ws-gtk \
 && git clone --depth 1 https://github.com/vinceliuice/WhiteSur-icon-theme /tmp/ws-icon \
 && (cd /tmp/ws-gtk && ./install.sh -d /usr/share/themes -c Light) \
 && (cd /tmp/ws-icon && ./install.sh -d /usr/share/icons) \
 ; rm -rf /tmp/ws-gtk /tmp/ws-icon; apt-get clean; true
COPY rootfs/ /
RUN rsvg-convert -w 2560 -h 1600 -o /usr/share/backgrounds/tos.png /usr/share/backgrounds/tos.svg
