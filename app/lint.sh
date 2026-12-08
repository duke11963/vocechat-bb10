#!/bin/sh
# API-compatibility lint for the API 18 build.
# Run app/build.sh first so build/classes exists.
set -eu

ROOT="$(cd "$(dirname "$0")" && pwd)"
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Library/Android/sdk}}"
LINT="$SDK/cmdline-tools/latest/bin/lint"

if [ ! -x "$LINT" ]; then
    echo "lint not found: $LINT" >&2
    echo "Install cmdline-tools, or skip this check." >&2
    exit 1
fi

TMP="$(mktemp /tmp/vocc-lint.XXXXXX)"
trap 'rm -f "$TMP"' EXIT

cat > "$TMP" <<EOF
<?xml version="1.0" encoding="UTF-8"?>
<project>
    <sdk dir="$SDK"/>
    <root dir="$ROOT"/>
    <module name="vocc" android="true" library="false"
            minSdkVersion="18" targetSdkVersion="18">
        <src dir="src"/>
        <resource dir="res"/>
        <classes dir="build/classes"/>
        <manifest file="AndroidManifest.xml"/>
    </module>
</project>
EOF

"$LINT" --project "$TMP" --check NewApi
