#!/usr/bin/env bash
# Offline checks: replace curl and Maven so no project is migrated or downloaded.
set -euo pipefail
script_directory=$(cd "$(dirname "$0")" && pwd)
test_directory=$(mktemp -d "${TMPDIR:-/tmp}/intino-init-test.XXXXXX")
trap 'rm -f "$test_directory/bin/curl" "$test_directory/bin/mvn" "$test_directory/maven.log" "$test_directory/curl.log" "$test_directory/output.log"; rmdir "$test_directory/bin" "$test_directory/project with spaces" "$test_directory"' EXIT
mkdir "$test_directory/bin" "$test_directory/project with spaces"
cat > "$test_directory/bin/curl" <<'EOF'
#!/usr/bin/env bash
echo called >> "$INTINO_TEST_CURL_LOG"
case "$INTINO_TEST_METADATA_MODE" in
  release) printf '<metadata>\n<versioning>\n<latest>9.0-SNAPSHOT</latest><release> 2.4.0 </release>\n</versioning></metadata>' ;;
  missing) printf '<metadata><versioning><latest>9.0-SNAPSHOT</latest></versioning></metadata>' ;;
  error) exit 22 ;;
esac
EOF
cat > "$test_directory/bin/mvn" <<'EOF'
#!/usr/bin/env bash
printf '%s\n' "$@" > "$INTINO_TEST_MAVEN_LOG"
EOF
chmod +x "$test_directory/bin/curl" "$test_directory/bin/mvn"
export PATH="$test_directory/bin:$PATH"
export INTINO_TEST_CURL_LOG="$test_directory/curl.log"
export INTINO_TEST_MAVEN_LOG="$test_directory/maven.log"
unset INTINO_PLUGIN_VERSION

INTINO_TEST_METADATA_MODE=release bash "$script_directory/intino-init.sh" "$test_directory/project with spaces" > "$test_directory/output.log"
grep -q '^io.intino:intino-maven-plugin:2.4.0:init$' "$INTINO_TEST_MAVEN_LOG"
grep -q 'Usando intino-maven-plugin:2.4.0' "$test_directory/output.log"

rm "$INTINO_TEST_CURL_LOG"
INTINO_PLUGIN_VERSION=3.0-SNAPSHOT INTINO_TEST_METADATA_MODE=error bash "$script_directory/intino-init.sh" "$test_directory/project with spaces" > "$test_directory/output.log"
grep -q '^io.intino:intino-maven-plugin:3.0-SNAPSHOT:init$' "$INTINO_TEST_MAVEN_LOG"
test ! -f "$INTINO_TEST_CURL_LOG"

rm "$INTINO_TEST_MAVEN_LOG"
if INTINO_TEST_METADATA_MODE=missing bash "$script_directory/intino-init.sh" "$test_directory/project with spaces" > "$test_directory/output.log" 2>&1; then
  echo 'Expected failure without a release' >&2; exit 1
fi
test ! -f "$INTINO_TEST_MAVEN_LOG"
if INTINO_TEST_METADATA_MODE=error bash "$script_directory/intino-init.sh" "$test_directory/project with spaces" > "$test_directory/output.log" 2>&1; then
  echo 'Expected failure on a metadata download error' >&2; exit 1
fi
test ! -f "$INTINO_TEST_MAVEN_LOG"
echo 'OK: latest release, explicit version, missing release and network failure'
