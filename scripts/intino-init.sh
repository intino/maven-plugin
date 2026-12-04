#!/usr/bin/env bash
# Creates initial Maven POMs only. Existing project files are preserved.
# Download: https://raw.githubusercontent.com/intino/maven-plugin/master/scripts/intino-init.sh
set -euo pipefail

if [[ "${1:-}" == "--help" || $# -gt 1 ]]; then
  echo "Uso: $0 [directorio-del-proyecto]"
  echo "Crea los POM iniciales; no importa, compila ni publica."
  echo "Por defecto consulta la última release del plugin en Artifactory Intino."
  echo "INTINO_PLUGIN_VERSION permite fijar una versión y omitir esa consulta."
  exit 0
fi
command -v mvn >/dev/null || { echo "Se necesita Maven (mvn) en PATH." >&2; exit 1; }
project_directory=$(cd "${1:-.}" && pwd)
plugin_version=${INTINO_PLUGIN_VERSION:-}
if [[ -z "$plugin_version" ]]; then
  command -v curl >/dev/null || { echo "Se necesita curl para consultar la última release; alternativamente defina INTINO_PLUGIN_VERSION." >&2; exit 1; }
  metadata_url='https://artifactory.intino.io/artifactory/release-libraries/io/intino/intino-maven-plugin/maven-metadata.xml'
  echo "Consultando última release de intino-maven-plugin en Artifactory..."
  if ! plugin_metadata=$(curl --fail --silent --show-error --location --connect-timeout 10 --max-time 30 "$metadata_url"); then
    echo "No se pudo consultar la última release. Compruebe la conexión o defina INTINO_PLUGIN_VERSION con una versión publicada o instalada localmente." >&2
    exit 1
  fi
  plugin_version=$(printf '%s' "$plugin_metadata" | tr -d '\r\n' | sed -n 's|.*<release>[[:space:]]*\([^<]*\)</release>.*|\1|p' | sed 's/^[[:space:]]*//;s/[[:space:]]*$//')
  if [[ -z "$plugin_version" || "$plugin_version" == *SNAPSHOT* ]]; then
    echo "Artifactory no anuncia una release válida. Defina INTINO_PLUGIN_VERSION para elegir una versión explícita." >&2
    exit 1
  fi
fi
if [[ ! "$plugin_version" =~ ^[a-zA-Z0-9._-]+$ ]]; then
  echo "Versión del plugin no válida: $plugin_version" >&2
  exit 1
fi
echo "Usando intino-maven-plugin:$plugin_version"

# An independent POM lets Maven load the plugin even when the project has no POM,
# or its declared modules do not have their POMs yet.
bootstrap_directory=$(mktemp -d "${TMPDIR:-/tmp}/intino-init.XXXXXX")
trap 'rm -f "$bootstrap_directory/pom.xml"; rmdir "$bootstrap_directory"' EXIT
cat > "$bootstrap_directory/pom.xml" <<EOF
<project xmlns="http://maven.apache.org/POM/4.0.0">
  <modelVersion>4.0.0</modelVersion>
  <groupId>io.intino.bootstrap</groupId>
  <artifactId>init</artifactId>
  <version>1.0.0</version>
  <packaging>pom</packaging>
  <pluginRepositories>
    <pluginRepository>
      <id>intino-maven</id>
      <url>https://artifactory.intino.io/artifactory/release-libraries</url>
    </pluginRepository>
  </pluginRepositories>
</project>
EOF
mvn -N -f "$bootstrap_directory/pom.xml" \
  "io.intino:intino-maven-plugin:$plugin_version:init" \
  "-Dintino.directory=$project_directory"
echo "POM iniciales preparados en $project_directory. No se ha ejecutado import ni compilación."
