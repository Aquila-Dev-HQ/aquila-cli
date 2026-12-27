#!/usr/bin/env bash
# For work against unreleased versions: installs the Aquila platform and the pages module into ~/.m2 and then builds
# this tool. Run it again after a change to either. The sites the tool creates use those builds only if
# src/main/resources/catalogue.properties names their versions; released versions come from Maven Central.
# Both are expected next to this repository; AQUILA_CMS_DIR and AQUILA_PAGE_DIR override where.
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
cms="${AQUILA_CMS_DIR:-$here/../aquila-cms}"
page="${AQUILA_PAGE_DIR:-$here/../aquila-page}"

echo "== aquila-cms (the platform), in $cms"
(cd "$cms" && mvn -q clean install)
echo "== aquila-page, in $page"
(cd "$page" && mvn -q clean install)
echo "== aquila-cli"
(cd "$here" && mvn -q clean install)
