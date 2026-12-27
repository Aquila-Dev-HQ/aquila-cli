#!/usr/bin/env bash
# For development: builds the tool and puts "aquila" on your PATH. The release zip is unpacked into ~/.aquila/cli and
# ~/.local/bin/aquila links to it. Run it again after a change. It skips the tests; "mvn clean install" runs them.
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
dest="$HOME/.aquila/cli"
bin="$HOME/.local/bin"

if [ -e "$bin/aquila" ] && [ ! -L "$bin/aquila" ]; then
    echo "$bin/aquila exists and is not a link made by this script; move it away first." >&2
    exit 1
fi

(cd "$here" && mvn -q clean package -DskipTests)

mkdir -p "$dest" "$bin"
unzip -oq "$here"/target/aquila-cli-*.zip -d "$dest"
ln -sfn "$dest/aquila" "$bin/aquila"

echo "Installed: $bin/aquila"
case ":$PATH:" in
    *":$bin:"*) ;;
    *) echo "$bin is not on your PATH yet: add it, or open a new login shell." ;;
esac
