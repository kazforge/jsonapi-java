#!/bin/sh
set -eu
cd "$(dirname "$0")/.."

metadata=gradle/verification-metadata.xml
check_for_alternate_checksums() {
    if grep -n '<also-trust ' "$metadata"; then
        echo 'Unexpected alternate verification checksum; investigate before accepting it.' >&2
        exit 1
    fi
}
check_for_alternate_checksums

backup=$(mktemp)
cp "$metadata" "$backup"
trap 'status=$?; if [ "$status" -ne 0 ]; then cp "$backup" "$metadata"; fi; rm -f "$backup"' EXIT
trap 'exit 1' HUP INT TERM

version=$(sed -n 's|^distributionUrl=https\\://services.gradle.org/distributions/gradle-\([0-9][0-9.]*\)-bin\.zip$|\1|p' gradle/wrapper/gradle-wrapper.properties)
if [ -z "$version" ]; then
    echo 'Expected an official Gradle binary release URL in gradle-wrapper.properties.' >&2
    exit 1
fi

# The IDE resolves this ZIP outside the project classpaths. Pin the publisher's digest.
origin="https://services.gradle.org/distributions/gradle-$version-src.zip.sha256"
checksum=$(curl -fsSL "$origin")
if ! printf '%s\n' "$checksum" | grep -Eq '^[0-9a-f]{64}$'; then
    echo "Invalid Gradle release checksum from $origin" >&2
    exit 1
fi
component="<component group=\"gradle\" name=\"gradle\" version=\"$version\">"
if grep -Fq "$component" "$metadata"; then
    if ! awk -v component="$component" -v artifact="<artifact name=\"gradle-$version-src.zip\">" \
        -v digest="<sha256 value=\"$checksum\"" '
        index($0, component) { in_component = 1 }
        in_component && index($0, artifact) { in_artifact = 1 }
        in_artifact && index($0, digest) { found = 1 }
        /<\/artifact>/ { in_artifact = 0 }
        /<\/component>/ { in_component = 0 }
        END { exit !found }
    ' "$metadata"; then
        echo "Existing Gradle $version source pin differs from $origin; investigate the mismatch." >&2
        exit 1
    fi
else
    awk -v component="$component" -v version="$version" -v checksum="$checksum" -v origin="$origin" '
        /<\/components>/ {
            print "      " component
            print "         <artifact name=\"gradle-" version "-src.zip\">"
            print "            <sha256 value=\"" checksum "\" origin=\"" origin "\"/>"
            print "         </artifact>"
            print "      </component>"
        }
        { print }
    ' "$backup" > "$metadata"
fi

./gradlew --refresh-dependencies --write-verification-metadata sha256 \
    --init-script gradle/ide-artifacts.init.gradle clean spotlessCheck build cyclonedxBom
check_for_alternate_checksums
./gradlew --write-verification-metadata sha256 --init-script gradle/ide-artifacts.init.gradle \
    :jsonapi-java-jackson3:test -PjacksonTestVersion=current
check_for_alternate_checksums
