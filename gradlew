#!/bin/sh

set -eu

APP_HOME=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
GRADLE_VERSION=8.10.2
DIST="$HOME/.gradle/wrapper/dists/gradle-$GRADLE_VERSION-bin"
ZIP="$DIST/gradle-$GRADLE_VERSION-bin.zip"
INSTALL="$DIST/gradle-$GRADLE_VERSION"

if [ ! -x "$INSTALL/bin/gradle" ]; then
  mkdir -p "$DIST"
  if [ ! -f "$ZIP" ]; then
    curl --fail --location --retry 3 "https://services.gradle.org/distributions/gradle-$GRADLE_VERSION-bin.zip" --output "$ZIP"
  fi
  rm -rf "$INSTALL.tmp"
  mkdir "$INSTALL.tmp"
  unzip -q "$ZIP" -d "$INSTALL.tmp"
  mv "$INSTALL.tmp/gradle-$GRADLE_VERSION" "$INSTALL"
  rmdir "$INSTALL.tmp"
fi

exec "$INSTALL/bin/gradle" "$@"
