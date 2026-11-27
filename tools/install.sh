#!/bin/zsh
# Installs the mod without breaking a running game: copy to a temp file, then rename into place.
# Older versions of the mod are removed, because two copies of one mod stop the game from starting.
set -e
cd "$(dirname "$0")/.."
V=$(sed -n 's/^version=//p' gradle.properties)
NAME="giant-friend-$V.jar"
for D in "$HOME/Library/Application Support/minecraft/lior-giant/mods" "$HOME/Desktop/ליאור" "$HOME/Desktop/ליאור/CurseForge"; do
  cp "build/libs/$NAME" "$D/.giant-friend.tmp"
  mv -f "$D/.giant-friend.tmp" "$D/$NAME"
  for old in "$D"/giant-friend-*.jar(N); do
    [[ "${old:t}" == "$NAME" ]] || rm "$old"
  done
done
rsync -a --exclude build --exclude .gradle --exclude run ./ "$HOME/Desktop/ליאור/קוד המקור/"
pgrep -f lior-giant >/dev/null && echo "installed $NAME (game is running - restart it to get the update)" || echo "installed $NAME"
