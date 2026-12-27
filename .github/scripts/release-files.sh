#!/bin/sh
# The files of a release of the tool, from the build to the release. install.sh is one of them, so that its address never
# changes.
#
#   release-files.sh collect <folder>   copies them there, after "verify"
#   release-files.sh check <folder>     fails unless exactly these files are there, with the right checksums and the
#                                       install.sh of this checkout
#
# <folder> is a full path. Needs python3, to read XML.
set -eu
cd "$(dirname "$0")/../.."

refuse() {
    printf 'The files of the release: %s\n' "$1" >&2
    exit 1
}

check() {
    names=$(printf '%s\n' $files | LC_ALL=C sort)
    found=$(ls -A "$1" | LC_ALL=C sort)
    [ "$names" = "$found" ] || refuse "expected
$names
but found
$found"
    for file in $files; do
        if [ -L "$1/$file" ] || [ ! -f "$1/$file" ] || [ ! -s "$1/$file" ]; then refuse "$file is not a file or is empty"; fi
    done
    for one in "$zip" aquila-cli.zip; do
        sum=$(sha256sum <"$1/$one")
        [ "$(cat "$1/$one.sha256")" = "${sum%% *}  $one" ] || refuse "$one.sha256 does not fit $one"
    done
    cmp -s "$1/$zip" "$1/aquila-cli.zip" || refuse "$zip and aquila-cli.zip are not the same"
    cmp -s install.sh "$1/install.sh" || refuse "install.sh is not the one of this commit"
    for file in $files; do echo "- $file"; done
}

version=$(python3 -I -c '
import xml.etree.ElementTree as ElementTree
print(ElementTree.parse("pom.xml").getroot().findtext("{*}version", "").strip())')
[ -n "$version" ] || refuse "pom.xml has no version"
zip=aquila-cli-$version.zip
files="$zip $zip.sha256 aquila-cli.zip aquila-cli.zip.sha256 install.sh"

[ $# -eq 2 ] || refuse "say what to do, and with which folder"
case $1 in
    collect)
        mkdir "$2"
        for file in $files; do
            if [ "$file" = install.sh ]; then cp install.sh "$2/"; else cp "target/$file" "$2/"; fi
        done
        check "$2"
        ;;
    check) check "$2" ;;
    *) refuse "there is nothing called $1" ;;
esac
