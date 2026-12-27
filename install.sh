#!/bin/sh
# Installs the aquila command-line tool, or upgrades it: downloads a release, checks it, puts it in ~/.aquila/cli and
# links ~/.local/bin/aquila to it. Nothing is changed unless the download is whole and its checksum matches.
#
# It can be told more through environment variables:
#   AQUILA_VERSION        the version to install, such as 0.1.0 (default: the latest)
#   AQUILA_HOME           the folder of the tool (default: ~/.aquila/cli)
#   AQUILA_BIN            the folder of the link (default: ~/.local/bin)
#   AQUILA_DOWNLOAD_BASE  where the releases are (default: the tool's page on GitHub)
#
# The shell may be reading this file from a download, so everything is in functions and the last line starts it: if
# the download is cut off, that line is missing and nothing happens.
set -eu

needed_java=25
zip_name=aquila-cli.zip

main() {
    java_found=
    fetcher=
    hasher=
    unpacker=
    temp=
    stage=
    made_home=

    choose_folders
    choose_address
    check_java
    choose_programs

    trap clean_up EXIT
    trap 'exit 129' HUP
    trap 'exit 130' INT
    trap 'exit 143' TERM
    temp=$(mktemp -d "${TMPDIR:-/tmp}/aquila-install.XXXXXX" 2>/dev/null) || fail "cannot make a temporary folder in ${TMPDIR:-/tmp}."

    say "Downloading $address/$zip_name"
    download "$zip_name"
    download "$zip_name.sha256"
    check_sum
    unpack
    put_in_place
    say "Installed $installed_version in $tool_home"
    link_tool
}

say() {
    printf '%s\n' "$1"
}

fail() {
    printf 'aquila: %s\n' "$1" >&2
    exit 1
}

# Removes only what this run made: its temporary folder, the new files not yet in place, and an empty new folder.
clean_up() {
    if [ -n "$temp" ]; then rm -rf "$temp"; fi
    if [ -n "$stage" ]; then rm -rf "$stage"; fi
    if [ -n "$made_home" ]; then rmdir "$tool_home" 2>/dev/null || :; fi
}

choose_folders() {
    if [ -z "${HOME:-}" ] && { [ -z "${AQUILA_HOME:-}" ] || [ -z "${AQUILA_BIN:-}" ]; }; then
        fail "HOME is not set, so there is no folder to install in. Set AQUILA_HOME and AQUILA_BIN."
    fi
    if [ "$(id -u)" = 0 ] && [ -z "${AQUILA_HOME:-}" ]; then
        fail "do not run this as root: it installs for one user. To do it all the same, set AQUILA_HOME to a folder."
    fi
    tool_home=${AQUILA_HOME:-$HOME/.aquila/cli}
    bin=${AQUILA_BIN:-$HOME/.local/bin}
    tool_home=${tool_home%/}
    bin=${bin%/}
    case $tool_home in /*) ;; *) fail "AQUILA_HOME must be a full path, starting with /." ;; esac
    case $bin in /*) ;; *) fail "AQUILA_BIN must be a full path, starting with /." ;; esac

    # The files of a release replace those of the same name, so do not mix them with somebody's own files.
    # (.aquila-new.* is what an install that was killed may have left.)
    if [ -d "$tool_home" ] && [ ! -f "$tool_home/aquila-cli.jar" ] &&
        ls -A "$tool_home" | grep -v '^\.aquila-new\.' >/dev/null; then
        fail "$tool_home has other files in it. Set AQUILA_HOME to a new or empty folder."
    fi
}

# A release is at <base>/download/v<version>/, and the newest one also at <base>/latest/download/.
choose_address() {
    base=${AQUILA_DOWNLOAD_BASE:-https://github.com/Aquila-Dev-HQ/aquila-cli/releases}
    base=${base%/}
    case $base in
        https://*) protocols='=https' ;;
        *@*) refuse_address ;;
        http://127.0.0.1 | http://127.0.0.1[:/]* | http://localhost | http://localhost[:/]*) protocols='=http,https' ;;
        *) refuse_address ;;
    esac
    version=${AQUILA_VERSION:-latest}
    if [ "$version" = latest ]; then
        address=$base/latest/download
    else
        address=$base/download/v${version#v}
    fi
}

refuse_address() {
    fail "AQUILA_DOWNLOAD_BASE must start with https:// (plain http only for this machine), but it is $base"
}

# Looks for Java as the tool's own launcher does: JAVA_HOME first, then the PATH.
check_java() {
    if [ -n "${JAVA_HOME:-}" ]; then
        java_found=$JAVA_HOME/bin/java
        if [ ! -f "$java_found" ] || [ ! -x "$java_found" ]; then
            fail "JAVA_HOME is $JAVA_HOME, but there is no Java there. Set it to a JDK $needed_java or newer, or unset it."
        fi
        origin="JAVA_HOME ($JAVA_HOME)"
    elif java_found=$(command -v java); then
        origin="your PATH ($java_found)"
    else
        fail "Java was not found: JAVA_HOME is not set and there is no java on your PATH. Install a JDK $needed_java or newer."
    fi

    # The line looks like: openjdk version "25.0.1" 2025-10-21. Java 8 and older say 1.8 for 8.
    java_version=$("$java_found" -version 2>&1 | sed -n 's/^[^"]* version "\([^"]*\)".*/\1/p' | sed 1q)
    major=${java_version#1.}
    major=${major%%[!0-9]*}
    if [ -z "$major" ]; then
        fail "Java $needed_java or newer is needed, but the one from $origin does not tell its version. Set JAVA_HOME to a newer JDK."
    fi
    if [ "$major" -lt "$needed_java" ]; then
        fail "Java $needed_java or newer is needed, but this is Java $major, from $origin. Set JAVA_HOME to a newer JDK."
    fi
}

has() {
    command -v "$1" >/dev/null 2>&1
}

choose_programs() {
    if has curl; then fetcher=curl
    elif has wget; then fetcher=wget
    else fail "curl or wget is needed to download the tool. Install one of them."
    fi

    if has sha256sum; then hasher=sha256sum
    elif has shasum; then hasher='shasum -a 256'
    else fail "sha256sum or shasum is needed to check the download. Install one of them."
    fi

    # Without unzip, the JDK's own jar program can do it: it lies beside java.
    if has unzip; then unpacker=unzip
    elif [ -x "${java_found%/*}/jar" ]; then unpacker=${java_found%/*}/jar
    else fail "unzip is needed to unpack the tool. Install it."
    fi
}

# Downloads one file of the release into the temporary folder. An error page (404, 500) is a failure, not a file.
download() {
    if [ "$fetcher" = curl ]; then
        reason=$(curl -fsSL --proto "$protocols" --proto-redir "$protocols" --connect-timeout 30 \
            -o "$temp/$1" "$address/$1" 2>&1) || download_failed "$1"
    else
        reason=
        wget -q -O "$temp/$1" "$address/$1" 2>/dev/null || download_failed "$1"
    fi
}

download_failed() {
    reason=$(printf '%s\n' "$reason" | sed 1q)
    fail "could not download $address/$1${reason:+ ($reason)}"
}

# The .sha256 file has one line, "<hash>  <file name>". Only the hashes are compared, by this script and not with
# "sha256sum -c", so that it goes the same with every program that can make one.
check_sum() {
    line=$(sed 1q "$temp/$zip_name.sha256" | tr -d '\r')
    expected=${line%% *}
    named=${line##* }
    actual=$($hasher <"$temp/$zip_name")
    actual=${actual%% *}
    if [ "${named#\*}" != "$zip_name" ] || [ "${#expected}" -ne 64 ]; then
        fail "the checksum file $address/$zip_name.sha256 is not one for $zip_name. Nothing was installed."
    fi
    if [ "$expected" != "$actual" ]; then
        fail "the checksum of $zip_name does not match: the download is damaged or not the real one. Nothing was installed."
    fi
}

# Unpacks into a folder inside the tool's own, so that putting the files in place is only a rename, and tries the tool.
unpack() {
    if [ ! -d "$tool_home" ]; then
        mkdir -p "$tool_home" 2>/dev/null || fail "cannot make the folder $tool_home."
        made_home=yes
    fi
    stage=$(mktemp -d "$tool_home/.aquila-new.XXXXXX" 2>/dev/null) || fail "cannot write in the folder $tool_home."
    if [ "$unpacker" = unzip ]; then
        unzip -oq "$temp/$zip_name" -d "$stage" >/dev/null 2>&1 || fail "could not unpack $zip_name into $tool_home."
    else
        (cd "$stage" && "$unpacker" -xf "$temp/$zip_name") >/dev/null 2>&1 ||
            fail "could not unpack $zip_name into $tool_home."
        chmod +x "$stage/aquila" # jar does not keep this mark
    fi
    installed_version=$("$stage/aquila" --version 2>/dev/null) ||
        fail "the downloaded tool does not start. Nothing was installed."
}

# Each rename replaces one file in one step, so no file is ever half written, and a tool that is running goes on. Ctrl-C
# does not stop it here. When a power cut or "kill -9" ends an upgrade between two renames, files of both versions are
# left side by side: running this again puts that right.
put_in_place() {
    trap '' HUP INT TERM
    made_home=
    for file in "$stage"/*; do
        mv -f "$file" "$tool_home/" 2>/dev/null || fail "could not write ${file##*/} in $tool_home. Run this again."
    done
}

link_tool() {
    link=$bin/aquila
    if { [ -e "$link" ] || [ -L "$link" ]; } && ! is_our_link; then
        say "The link $link was not made, because something else is there. Start the tool as $tool_home/aquila"
        return
    fi
    if ! { mkdir -p "$bin" && ln -sfn "$tool_home/aquila" "$link"; } 2>/dev/null; then
        say "The link $link was not made, because $bin cannot be written to. Start the tool as $tool_home/aquila"
        return
    fi
    say "Linked $link to it"
    case ":$PATH:" in
        *":$bin:"*) say "Create a site with: aquila new my-site" ;;
        *) say "$bin is not on your PATH yet. Add this line to your shell's profile and open a new terminal: export PATH=\"$bin:\$PATH\"" ;;
    esac
}

# A link that points at this tool, or at a copy of it in another folder.
is_our_link() {
    [ -L "$link" ] || return 1
    target=$(readlink "$link")
    case $target in /*) ;; *) target=$bin/$target ;; esac
    [ "$target" = "$tool_home/aquila" ] || [ -f "${target%/*}/aquila-cli.jar" ]
}

# No standard input for anything started here: it may be the rest of this script.
main </dev/null
