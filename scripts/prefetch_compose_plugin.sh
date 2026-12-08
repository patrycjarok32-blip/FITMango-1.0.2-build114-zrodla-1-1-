#!/usr/bin/env bash
# Materialize the exact Kotlin Compose Gradle plugin from Maven Central; no version override.
set -euo pipefail
root=${1:?Usage: prefetch_compose_plugin.sh path-to-local-maven-repo}
release=2.2.10
module=compose-compiler-gradle-plugin
coordinate="org/jetbrains/kotlin/$module/$release"
base="$module-$release"
destination="$root/$coordinate"
mkdir -p "$destination"
temp=$(mktemp -d)
trap 'rm -rf "$temp"' EXIT
fetch() {
    local ext=$1 digest=$2 source candidate="$temp/$base.$1"
    for source in \
        https://maven-central.storage-download.googleapis.com/maven2 \
        https://repo.maven.apache.org/maven2 \
        https://maven-central-eu.storage-download.googleapis.com/maven2 \
        https://repo1.maven.org/maven2; do
        if curl -fsSL --connect-timeout 10 --max-time 45 \
            "$source/$coordinate/$base.$ext" -o "$candidate" &&
            printf '%s  %s\n' "$digest" "$candidate" | sha256sum -c; then
            return 0
        fi
    done
    echo "Unable to download the pinned Kotlin Compose plugin ($ext)" >&2
    return 1
}
# These hashes are identical on Maven Central and its Google mirror.
fetch pom 7fa6452d1be734cbcd6e2a1bbed0a16e2dfe213784056236f8dd1388cc91d7d7
fetch module f7c7c352ece1b07d87e172bdb6e955cf58d8204759600c1c31cf740486acf68c
fetch jar 736d595884c87f3fb88df50c0d6fdfd0b651f5117aefacaeabeb19c4f3b15b1a
# Published API/runtime variants use the exact same jar, as pinned in the module metadata.
for variant in gradle80 gradle81 gradle82 gradle85 gradle86 gradle88 gradle811 gradle813; do
    cp "$temp/$base.jar" "$temp/$base-$variant.jar"
done
cp "$temp/"* "$destination/"
