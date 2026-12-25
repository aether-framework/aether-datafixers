#!/usr/bin/env bash
# Builds the bundle that a release would send to Maven Central and checks which modules are in it. Nothing is published:
# the upload goes to a closed port of this machine and fails, after the bundle has been written.
#
# usage: scripts/check-release-bundle.sh [further Maven arguments]
set -euo pipefail
cd "$(dirname "$0")/.."

expected="aether-datafixers
aether-datafixers-api
aether-datafixers-bom
aether-datafixers-cli
aether-datafixers-codec
aether-datafixers-core
aether-datafixers-schema-tools
aether-datafixers-spring-boot-starter
aether-datafixers-testkit"

nowhere="http://127.0.0.1:9"
bundle="target/central-publishing/central-bundle.zip"
settings="$(mktemp)"
trap 'rm -f "$settings"' EXIT
# The plugin asks for a login before it writes the bundle. This one is valid nowhere.
cat > "$settings" <<'XML'
<settings><servers><server><id>central</id><username>none</username><password>none</password></server></servers></settings>
XML

rm -f "$bundle"
mvn -B -s "$settings" deploy -Prelease -DskipTests -Dmaven.install.skip=true -Dgpg.skip=true \
    -DcentralBaseUrl="$nowhere" -DcentralSnapshotsUrl="$nowhere" "$@" || true

if [ ! -f "$bundle" ]; then
    echo "No bundle at $bundle. See the Maven output above. A SNAPSHOT version has no bundle." >&2
    exit 1
fi

# de/splatgames/aether/datafixers/<module>/<version>/<file>
actual="$(unzip -Z1 "$bundle" | awk -F/ 'NF == 7 { print $5 }' | sort -u)"
if [ "$actual" != "$expected" ]; then
    echo "The bundle does not hold the expected modules (< expected, > in the bundle):" >&2
    diff <(echo "$expected") <(echo "$actual") >&2 || true
    exit 1
fi
echo "The bundle holds exactly the nine published modules."
