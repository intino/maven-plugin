# intino-maven-plugin

Plugin Maven que sustituye las operaciones del plugin de Intino:

| Goal | Fase por defecto | Función |
| --- | --- | --- |
| `intino:import` | — (migración explícita) | Migra Legio a `pom.xml` y `package.json` y extrae los `WebArtifact`. Después la configuración se mantiene directamente en Maven y npm. |
| `intino:export` | `generate-sources` | Genera los accessors en `${project.build.directory}/intino/accessors` y ejecuta Maven `package` para construir sus JAR. |
| `intino:compile` | `compile` | Ejecuta el ciclo Maven hasta `compile`: Konos y la compilación Java. |
| `intino:compile-ui` | — (manual) | Ejecuta Konos en modo `OnlyElements`: genera únicamente los clientes hermanos declarados por `Service ... as UI`. |
| `intino:package` | `package` | Ejecuta el ciclo Maven hasta `package`: compila Java, genera la UI y crea el JAR. |
| `intino:release` | `deploy` | Ejecuta el ciclo Maven completo hasta `deploy` y publica el proyecto Maven actual. |
| `intino:release-ui` | — (manual) | Empaqueta y publica únicamente los clientes UI en el repositorio configurado en el servidor. |
| `intino:release-accessors` | — (manual) | Genera, empaqueta y publica los accessors en el repositorio Maven configurado en el servidor. |
| `intino:validate` | — (manual) | Comprueba el módulo servidor, sus modelos y los clientes UI declarados antes de compilar. |
| `intino:init` | — (manual) | Crea un POM agregador para módulos servidores Maven ya existentes. |

`import` es una operación manual de migración, sin fase por defecto. Ejecútela una vez y después lance la compilación en otro comando: Maven ya ha leído los POM antes de ejecutar cualquier goal. Las compilaciones posteriores no regeneran los POM ni los `package.json`.

## Varios módulos servidores

### Inicializar y migrar el proyecto con un script

Desde la raíz de su proyecto puede descargar el script de GitHub y ejecutarlo sin clonar este repositorio:

```bash
curl -fL https://raw.githubusercontent.com/intino/maven-plugin/master/scripts/intino-init.sh -o intino-init.sh && bash intino-init.sh
```

El comando descarga `intino-init.sh` en el directorio actual y prepara el proyecto para trabajar con Maven. No necesita declarar el plugin ni ejecutar `import` después: el script crea los POM iniciales y, en una segunda ejecución de Maven, importa los módulos pendientes con sus dependencias y sus clientes UI. Para indicar otra carpeta, use `bash intino-init.sh /ruta/a/mi-proyecto`. También puede ejecutar el script desde una copia local del repositorio:

```bash
bash /ruta/a/intino-maven-plugin/scripts/intino-init.sh /ruta/a/mi-proyecto
```

También puede copiar `scripts/intino-init.sh` al proyecto y ejecutarlo allí con `bash intino-init.sh`. Si falta el POM raíz, detecta los módulos servidores hijos; si existe, usa su lista `<modules>`. Los clientes con `WebImports` no se incluyen como módulos Maven: se importan desde sus servidores, según los `Service ... as UI`. Los servidores sin cliente también se migran.

La inicialización conserva los POM existentes. La importación sustituye los POM provisionales de los módulos pendientes por su configuración migrada desde Legio y genera los `package.json` clientes y sus WebArtifacts. Los módulos con `<intino.migrated>true</intino.migrated>` se omiten, conservando las modificaciones hechas en Maven y npm. El script usa `intino:import -Dintino.skipMigrated=true`; no fuerza ninguna reimportación.

Si una importación falla, Maven indica el módulo que ha fallado y el script termina con error. Corrija la causa y vuelva a ejecutar el mismo comando: se omiten los módulos completados y se reintentan los pendientes. Un servidor se marca como migrado solo después de importar también sus clientes. Los archivos de un módulo pendiente pueden haber quedado parcialmente generados y se regenerarán al reintentarlo. Se conservan los `.legio` como referencia.

Cuando termina correctamente, puede ejecutar desde la raíz:

```bash
mvn compile
# o bien
mvn package
```

Para crear únicamente los POM iniciales, sin importar dependencias ni clientes, use:

```bash
bash intino-init.sh --pom-only
# También admite un directorio de destino:
bash intino-init.sh --pom-only /ruta/a/mi-proyecto
```

Después, ejecute de nuevo el script sin `--pom-only` para completar la migración. El script no compila ni publica el proyecto en ninguno de los dos modos.

El script configura automáticamente el repositorio de plugins mediante un POM temporal y usa `intino:init` para leer la versión de Konos de cada `artifact.legio`. Por defecto consulta `maven-metadata.xml` de Artifactory Intino y utiliza la versión anunciada en `<release>`; muestra en consola la versión elegida y no selecciona snapshots automáticamente. Requiere Bash, Maven, Java y curl para esa consulta.

Puede fijar una versión con `INTINO_PLUGIN_VERSION=1.0.12 bash intino-init.sh`. Con esa variable no consulta los metadatos ni requiere curl, lo que permite usar una versión instalada localmente. La versión seleccionada debe incluir el goal `init` y, para el modo completo, la opción `intino.skipMigrated` de `import` (disponible desde 1.0.5). Si la consulta falla o no anuncia una release válida, el script termina con un mensaje y no genera POM: no recurre silenciosamente a una versión fija. La consulta tiene un límite de 30 segundos. La versión elegida se usa para los goals de inicialización e importación; no actualiza el plugin de los módulos ya migrados.

### Configuración manual alternativa

`import` utiliza por defecto `legio2maven` 1.2.6 y `legio2packagejson` 1.3.5, también cuando el módulo ya tenía un POM sin configuración del plugin. No es necesario añadir esas versiones para iniciar la migración. Puede cambiarlas mediante la configuración del plugin (`legio2mavenVersion` y `legio2packagejsonVersion`) o las propiedades `-Dintino.legio2mavenVersion=...` y `-Dintino.legio2packagejsonVersion=...`.

El proyecto puede incluir módulos Maven que no usen Konos. `init` e `import` no exigen un `Dsl(name="Konos", ...)` en esos módulos: si tienen Legio, se migran sus dependencias sin configurar una versión del builder; los módulos sin `artifact.legio` se omiten en la importación. La generación y exportación de accessors se omiten si el plugin no tiene `intinoBuilderVersion` configurado. No es necesario añadir Konos para compilar un módulo Java normal. Si se declara el DSL Konos durante la migración, su versión sigue siendo obligatoria.

`intino:import` no es agregador: se ejecuta una vez por cada módulo Maven servidor. Solo procesa el `artifact.legio` situado en el directorio de ese módulo y los clientes hermanos declarados por sus `Service ... as UI`; nunca recorre los módulos hijos del POM raíz.

Los proyectos con `packaging=pom` se omiten en `intino:import`, sin exigir versiones de Konos ni de los conversores en el agregador. Puede ejecutar `mvn intino:import` desde la raíz para importar los servidores del proyecto con varios módulos; la raíz se omite automáticamente.

Cree este `pom.xml` en la raíz del proyecto, junto a `project.legio`, y adapte las coordenadas y los nombres de los módulos. Declare solo los servidores en `<modules>`; los clientes se localizan como directorios hermanos de cada servidor. Un servidor sin parte cliente también puede incluirse.

```xml
<project xmlns="http://maven.apache.org/POM/4.0.0">
  <modelVersion>4.0.0</modelVersion>
  <groupId>com.monentia.cardio</groupId>
  <artifactId>marco-referencia</artifactId>
  <version>1.0.0</version>
  <packaging>pom</packaging>
  <modules>
    <module>inventario</module>
    <module>facturacion</module>
  </modules>
  <pluginRepositories>
    <pluginRepository>
      <id>intino-maven</id>
      <url>https://artifactory.intino.io/artifactory/release-libraries</url>
    </pluginRepository>
      
  </pluginRepositories>
  <build>
    <plugins>
      <plugin>
        <groupId>io.intino</groupId>
        <artifactId>intino-maven-plugin</artifactId>
        <version>1.0.12</version>
        <inherited>false</inherited>
      </plugin>
    </plugins>
  </build>
</project>
```

La declaración del plugin en la raíz permite usar el prefijo `intino` desde ese directorio. `pluginRepositories` indica dónde descargarlo. Las declaraciones de los módulos servidores se generan por separado; no añada ejecuciones de generación al POM agregador.

Configure el plugin en cada POM servidor —o en un padre, dentro de `pluginManagement`, para compartir la versión y la configuración—. Para procesarlos todos desde la raíz, use el ciclo Maven normal:

```bash
mvn clean package
```

Para elegir uno o varios módulos, use el selector nativo de Maven:

```bash
# Solo inventario
mvn -pl :inventario intino:compile

# Varios módulos
mvn -pl :inventario,:facturacion intino:package

# Un módulo y sus dependencias Maven previas
mvn -pl :inventario -am intino:package
```

Tras crear o cambiar los POM durante una migración, ejecute `mvn -pl :inventario,:facturacion intino:import` una vez para regenerarlos y después recargue el proyecto con varios módulos en IntelliJ.

Si los POM de los módulos ya existen y falta únicamente el agregador en la raíz, puede crearlo sin POM previo mediante la coordenada completa del plugin:

```bash
mvn io.intino:intino-maven-plugin:1.0.12:init
```

Si no existe POM raíz, detecta los servidores hijos con `artifact.legio` y crea el agregador y los POM iniciales que falten. Si ya existe un POM raíz con `<modules>`, lee esa lista y conserva el agregador y todos los POM existentes. Excluye los artefactos cliente con `WebImports`.

Cada POM inicial incluye `repositories`, `pluginRepositories` y la versión del plugin que ejecuta `init`. Las coordenadas del módulo (`groupId`, `artifactId` y `version`) se leen de su declaración `Artifact(groupId="...", version="...") nombre` o de la forma posicional `Artifact("groupId", "version") nombre`, no del POM raíz ni del nombre de su carpeta. La versión del builder se obtiene del `Dsl(name="Konos", version="...")` del mismo `artifact.legio`, si lo declara. Si falta un dato requerido, informa del error indicando la ruta del `artifact.legio`, sin inventarlo. Las versiones iniciales de los conversores se pueden ajustar con `-Dintino.legio2mavenVersion=...` y `-Dintino.legio2packagejsonVersion=...`.

La migración reconoce tanto `Dsl(name="Konos", version="14.2.2")` como `Dsl("konos", "14.2.2")`, sin distinguir mayúsculas en el nombre del DSL. Ambas formas se convierten en `intinoBuilderVersion` en el POM. También se incluyen en `moduleParameters` los nombres de los parámetros con valor por defecto, como `Parameter("dsl-artifact-id-pattern", "builder")`, para generar sus métodos de configuración. El nombre de las clases `Box` y `Configuration` depende del `artifactId`: si lo cambia después de migrar, adapte también las referencias del código Java.

Si el POM raíz declara módulos cuyos POM aún no existen, inicialice sin recorrer los módulos del proyecto y después mígrelos:

```bash
mvn -N intino:init
mvn -pl :inventario,:facturacion intino:import
```

`-N` (`--non-recursive`) hace que Maven cargue únicamente el proyecto raíz. Es necesario en esta primera inicialización porque, sin él, Maven intentaría cargar los POM de los módulos antes de ejecutar `init` y fallaría si todavía no existen. `init` lee la lista `<modules>` por su cuenta y crea los POM que faltan.

Una vez creados esos POM, deje de usar `-N` para importar, compilar o empaquetar los módulos: de lo contrario Maven ejecutaría únicamente el proyecto raíz. Use `-pl` para seleccionar servidores o el ciclo Maven sin selectores para procesar todo el proyecto con varios módulos:

```bash
mvn -pl :inventario,:facturacion intino:import
mvn -pl :inventario intino:compile
mvn package
```

Si aparece `No plugin found for prefix 'intino'`, compruebe que el POM raíz contiene tanto la declaración del plugin como `pluginRepositories`, tal y como muestra el ejemplo. También puede invocar `mvn -N io.intino:intino-maven-plugin:1.0.12:init` para evitar la búsqueda por prefijo; esta alternativa sigue necesitando que el plugin esté instalado localmente o disponible en un repositorio de plugins configurado.

Los POM iniciales sirven para ejecutar `import`; las coordenadas y la configuración definitivas se generan desde Legio en la importación. Para usar `init` sin ningún POM, el plugin debe estar instalado localmente o disponible mediante un repositorio de plugins configurado en `settings.xml`.

## Uso

Maven resuelve los plugins en `pluginRepositories`, que es distinto de `repositories`. Declare el repositorio de plugins de Intino antes de usar el prefijo `intino`; si no se declara, `mvn intino:...` no puede encontrar el plugin aunque `release-libraries` esté en `repositories`. El POM generado por `intino:import` añade este repositorio automáticamente, pero el POM temporal de la primera migración debe declararlo para poder resolver el plugin por primera vez.

```xml
<pluginRepositories>
  <pluginRepository>
    <id>intino-maven</id>
    <url>https://artifactory.intino.io/artifactory/release-libraries</url>
  </pluginRepository>
</pluginRepositories>
```

Los convertidores y Konos se resuelven en los repositorios que declare el POM consumidor (por ejemplo, `release-libraries`). Las versiones se dejan explícitas para no acoplar el plugin a una versión de Intino.

Después de migrar, `pom.xml` es la fuente de verdad. Cambie la versión de Konos en `<intinoBuilderVersion>` del plugin, las dependencias en Maven y las dependencias cliente en `package.json`. Los cambios posteriores en Legio no se aplican automáticamente.

```xml
<plugin>
  <groupId>io.intino</groupId>
  <artifactId>intino-maven-plugin</artifactId>
  <version>1.0.12</version>
  <configuration>
    <legio2mavenVersion>1.2.6</legio2mavenVersion>
    <legio2packagejsonVersion>1.3.5</legio2packagejsonVersion>
    <intinoBuilderVersion>14.3.5</intinoBuilderVersion>
    <!-- Recomendado si ya hay una configuración Konos conocida -->
    <argumentsFile>${project.basedir}/konos.args</argumentsFile>
  </configuration>
  <executions>
    <execution><goals><goal>export</goal><goal>generate</goal></goals></execution>
    <execution><id>intino-package-ui</id><phase>prepare-package</phase><goals><goal>package-ui</goal></goals></execution>
  </executions>
</plugin>
```

## Primera migración de un proyecto Legio

Maven necesita un `pom.xml` para poder ejecutar un plugin. Si el proyecto todavía solo tiene `artifact.legio`, cree temporalmente este `pom.xml` en el directorio del módulo servidor:

```xml
<project xmlns="http://maven.apache.org/POM/4.0.0">
  <modelVersion>4.0.0</modelVersion>
  <groupId>migration</groupId>
  <artifactId>bootstrap</artifactId>
  <version>1.0.0</version>
  <repositories>
    <repository>
      <id>intino-maven</id>
      <url>https://artifactory.intino.io/artifactory/release-libraries</url>
    </repository>
  </repositories>
  <pluginRepositories>
    <pluginRepository>
      <id>intino-maven</id>
      <url>https://artifactory.intino.io/artifactory/release-libraries</url>
    </pluginRepository>
  </pluginRepositories>
  <build><plugins><plugin>
    <groupId>io.intino</groupId>
    <artifactId>intino-maven-plugin</artifactId>
    <version>1.0.12</version>
    <configuration>
      <legio2mavenVersion>1.2.6</legio2mavenVersion>
      <legio2packagejsonVersion>1.3.5</legio2packagejsonVersion>
      <intinoBuilderVersion>14.2.2</intinoBuilderVersion>
    </configuration>
  </plugin></plugins></build>
</project>
```

Instale antes el plugin localmente (`cd intino-maven-plugin && mvn install`) o publique una versión en su repositorio Maven. Después ejecute `mvn intino:import`. El conversor reemplaza el POM temporal por el POM migrado, conserva los `.legio` como referencia y mantiene la versión del plugin usada para migrar. Revise los cambios en Git y continúe con `mvn compile` o `mvn package`. A partir de ahí edite directamente `pom.xml` y `package.json`.

El POM migrado contiene `<intino.migrated>true</intino.migrated>`, que se guarda después de completar la importación del servidor y sus clientes. Una nueva importación manual de ese módulo se rechaza para proteger sus ediciones. Para importar únicamente los módulos pendientes use `mvn intino:import -Dintino.skipMigrated=true`, como hace el script de inicialización. Solo si desea regenerarlo intencionadamente desde Legio use `mvn intino:import -Dintino.forceImport=true`, tras guardar sus cambios en Git: esta operación vuelve a generar los archivos y puede sobrescribir sus personalizaciones. La opción de forzar tiene prioridad sobre la de omitir.

Durante la migración se crea una clase Java ejecutable por cada `RunConfiguration` de Legio: `local` genera `MainTestLocal`, y `local-mysql`, `MainTestLocalMysql`. Se guardan en el directorio de tests configurado en Maven (por defecto `test`), dentro del paquete del `mainClass` del JAR. Cada lanzador llama a ese `Main` con los `Argument("clave", "valor")` convertidos en argumentos `clave=valor`; las líneas comentadas se ignoran. Si se pasan argumentos al lanzador, sustituyen a los valores predeterminados. Si el módulo no declara `archive/manifest/mainClass` en `maven-jar-plugin` (por ejemplo, una librería con un `RunConfiguration local` residual), se omiten los lanzadores con un aviso y la importación continúa sin exigir una clase principal ni inventarla.

Estas clases tienen un método `main`, no son tests JUnit que arranquen el servidor durante `mvn test`. Puede ejecutarlas desde IntelliJ. Las `vmOptions` quedan indicadas en un comentario y deben configurarse en las opciones de la JVM del IDE. Los lanzadores existentes se conservan; después de migrar edítelos directamente. Los valores de los argumentos quedan escritos en el código generado: revise especialmente los secretos antes de versionarlo.

### Adaptar proyectos ya migrados con versiones anteriores

No vuelva a importar un proyecto que ya tenga cambios Maven propios. Quite `<goal>import</goal>` de las ejecuciones del plugin y elimine las ejecuciones que queden vacías. Mantenga `export`, `generate` y `package-ui` como en el ejemplo. Si había configurado `<useLegioSettings>true</useLegioSettings>`, cámbielo a `false` o elimínelo: ahora el valor predeterminado es `false`. Añada `<intino.migrated>true</intino.migrated>` a las propiedades del POM y recargue el proyecto en IntelliJ.

Como protección adicional, el plugin omite las invocaciones de `import` procedentes del ciclo de vida de Maven, incluso si un POM antiguo aún conserva esa ejecución. No modifica automáticamente esos POM existentes.

## Personalizaciones Maven

Después de migrar, edite directamente `pom.xml` para añadir exclusiones, restricciones de versiones, propiedades, perfiles o configuración de plugins. No hace falta ningún fichero adicional ni volver a ejecutar `import`: sus cambios se aplicarán en la siguiente compilación Maven. Si tenía personalizaciones en un fichero separado de versiones anteriores del plugin, trasládelas al POM antes de dejar de mantener ese fichero. No hay sincronización hacia Legio.

## Distribución

### Distribuir los accessors

Desde el módulo servidor, genere, empaquete y publique sus accessors con:

```bash
mvn intino:release-accessors
```

Desde la raíz de un proyecto con varios módulos:

```bash
mvn -pl :inventario intino:release-accessors
```

El goal invoca Konos en modo `Export` y ejecuta Maven `deploy` en cada POM de accessor generado. Ese ciclo compila, prueba, empaqueta, instala localmente y publica cada accessor. Los proyectos y sus JAR se conservan bajo `${project.build.directory}/intino/accessors` (o el `accessorsDirectory` configurado). No publica ni compila el servidor ni construye los clientes web. Los POM agregadores se omiten.

Configure `distributionManagement` en el POM servidor. El goal copia esa configuración a los POM de los accessors y usa las credenciales de `settings.xml` que correspondan a sus identificadores. Las versiones `-SNAPSHOT` usan `snapshotRepository` si existe; las demás usan `repository`. Se reutilizan los repositorios de dependencias y plugins, los archivos de settings personalizados y el repositorio local, igual que en `export`. Puede elegir Maven con `-Dintino.mavenExecutable=/ruta/a/mvn`.

`intino.skipAccessorPackage` solo afecta a `export`: `release-accessors` siempre ejecuta el ciclo necesario para publicar. Si falla un accessor, el goal termina con error; las publicaciones anteriores no se revierten. Si no se generan accessors no se publica ningún artefacto. Los POM antiguos que permanezcan en el directorio de accessors también se procesan; para partir de un destino limpio ejecute `mvn clean intino:release-accessors`.

En IntelliJ aparece en **Maven > Plugins > intino > release-accessors** después de recargar el proyecto Maven.

### Distribuir las partes cliente

Desde el módulo servidor puede empaquetar y distribuir todos sus clientes UI sin indicar rutas:

```bash
mvn intino:release-ui
```

Desde la raíz de un proyecto con varios módulos, seleccione el servidor:

```bash
mvn -pl :inventario intino:release-ui
```

El goal detecta los `Service ... as UI`, ejecuta el build npm solo si es necesario, genera los JAR principal y `-sources` y sus POM, y los publica mediante Maven. Usa el `distributionManagement` del servidor y las credenciales de `settings.xml`; conserva los archivos de settings personalizados (`-s`, `-gs`) y el repositorio local de la sesión. Las versiones `-SNAPSHOT` usan el repositorio de snapshots según las reglas de Maven. No compila Java ni publica el artefacto servidor. En el POM agregador se omite automáticamente. Si varios clientes se publican y falla uno posterior, las publicaciones anteriores no se revierten.

Requiere `mvn` en PATH; puede configurar otro ejecutable con `-Dintino.mavenExecutable=/ruta/a/mvn`. El goal también aparece en **Maven > Plugins > intino > release-ui** en IntelliJ tras recargar el proyecto.

Al empaquetar un servidor, `intino:package-ui` también prepara cada cliente declarado como `Service ... as UI` como artefacto Maven independiente. Sus coordenadas se leen exclusivamente de `package.json`: `maven.groupId`, `maven.artifactId` (o `name` si se omite) y `version`. No necesita `artifact.legio` para empaquetar, instalar o distribuir el cliente.

```json
{
  "name": "site-elements",
  "version": "1.0.8",
  "maven": {
    "groupId": "io.quassar",
    "artifactId": "site-elements"
  }
}
```

Durante la primera migración, `intino:import` copia a este formato las coordenadas del Legio. Para clientes anteriores que aún no tengan `maven.groupId`, ejecute `mvn intino:resolve-web-artifacts` desde el servidor mientras exista el `artifact.legio` cliente: el plugin migra las coordenadas y los WebArtifacts pendientes sin reimportar el POM, sobrescribir coordenadas Maven existentes ni cambiar la versión de `package.json`. Después de esa migración, el build normal puede ejecutarse sin los `.legio`. A partir de ahí, cambie la versión directamente en `version`. Si usa un nombre npm con ámbito (por ejemplo `@quassar/site-elements`), declare `maven.artifactId` sin `/`. Si falta una coordenada o es inválida, el empaquetado informa del error sin consultar Legio ni inventar valores. El mismo conjunto de coordenadas se utiliza en el POM, los nombres de los JAR y los metadatos `META-INF/maven`.

En `${project.build.directory}/intino/clients/<cliente>/` se genera un `pom.xml` y, dentro de `target/`, `<artifactId>-<version>.jar` y `<artifactId>-<version>-sources.jar`. Ambos JAR contienen únicamente `src/`, `gen/`, `res/`, `package.json` y los metadatos `META-INF/MANIFEST.MF` y `META-INF/maven/...`. No se genera Javadoc.

El POM cliente copia el `distributionManagement` del servidor. Para instalar o publicar el cliente por separado, utilice la ruta del POM que imprime el empaquetado:

```bash
mvn -f /ruta/al/build/intino/clients/inventario-elements/pom.xml install
mvn -f /ruta/al/build/intino/clients/inventario-elements/pom.xml deploy
```

Maven empaqueta y publica el JAR principal, el `-sources.jar` y el POM con las coordenadas del cliente. Las credenciales se configuran en `settings.xml` para el identificador del repositorio de distribución. El empaquetado del servidor prepara estos artefactos locales; `intino:release-ui` realiza su empaquetado y publicación en un único comando. Los comandos con `-f` siguen disponibles como alternativa manual.

### Publicar el propio plugin

El plugin usa el mecanismo estándar `distributionManagement` de Maven, por lo que puede publicarse en cualquier Artifactory o repositorio Maven compatible. Configure en el `pom.xml` el repositorio de releases y, si procede, el de snapshots; el identificador (`id`) debe coincidir con una entrada de `~/.m2/settings.xml` que contenga las credenciales.

El POM de este proyecto incluye Artifactory Intino como configuración inicial (`release-libraries` y `snapshot-libraries` bajo el servidor `intino-maven`), pero se puede sustituir por el Artifactory que corresponda. Desde el directorio del plugin, ejecute:

```bash
mvn intino:release
```

Para reconstruir desde cero antes de publicar, use `mvn clean intino:release`. El goal ejecuta las fases Maven hasta `deploy` para el proyecto Maven desde el que se invoca. Al usarlo en `intino-maven-plugin` publica el plugin; al usarlo en un módulo Intino migrado, publica ese módulo.

En los proyectos migrados, el goal interno `intino:package-ui` queda asociado a `prepare-package`. Antes del build prepara las dependencias con `npm install --include=dev --no-audit` (o `pnpm install --prod=false` cuando se configura ese ejecutable), restaura después los WebArtifacts Maven y ejecuta la auditoría UI. La instalación se omite si existe Webpack y coincide la huella de `package.json`, los lockfiles y la configuración del gestor, guardada dentro de `node_modules`; un directorio con solo WebArtifacts no se considera una instalación completa. Cambiar el código de la aplicación no reinstala sus dependencias. Esta preparación también se realiza si se reutiliza el bundle web, y un fallo de instalación detiene el empaquetado. No hace falta ejecutar `import` ni instalar Webpack globalmente. Antes de crear el JAR calcula una huella SHA-256 de las entradas relevantes de cada `Service ... as UI` (`src`, `gen`, `res`, `package.json`, `webpack.config.js` y WebArtifacts, excluyendo `node_modules`, `.git`, `target` y `out`) y solo ejecuta `npm run build` cuando esa huella cambia. Después copia el directorio resultante completo bajo `www` en el directorio de clases del servidor. Por ejemplo, un `output.path` acabado en `www/inventario-elements` se incorpora como `www/inventario-elements/...` al JAR. Puede adaptar el comando con `-Dintino.npmExecutable=pnpm` o `-Dintino.buildScript=build:production`; use `-Dintino.forceUiBuild=true` para forzar la regeneración.

El importador revisa el módulo Maven y busca `Service Nombre as UI` o `Service Nombre is UI` en sus `.konos` y `.tara`. Cada nombre se convierte a kebab-case para encontrar el cliente hermano: por ejemplo, `InventarioElements` resuelve `${project.basedir}/../inventario-elements`. `legioDirectory` permite añadir un cliente fuera de esa convención. Reconoce `WebImports` como módulo cliente y extrae cada línea de la forma `WebArtifact("group", "artifact", "version") nombre` en `node_modules/nombre`. Los artefactos se resuelven usando los repositorios Maven declarados por el consumidor. Los `.legio` nunca se eliminan.

`WebArtifact` no se publica en npm: el plugin resuelve el JAR Maven y lo extrae directamente en `node_modules/<alias>` del cliente, sin crear una dependencia `file:` ni copiarlo en `.intino`. Durante la migración guarda sus coordenadas en el campo `intinoWebArtifacts` de `package.json`:

```json
{
  "intinoWebArtifacts": {
    "alexandria-ui-elements": {
      "groupId": "io.intino.alexandria",
      "artifactId": "ui-framework-elements",
      "version": "7.4.25"
    }
  }
}
```

Después de migrar, cambie la versión en ese campo y ejecute `mvn intino:resolve-web-artifacts` desde el servidor. El empaquetado UI también resuelve esas entradas antes del build npm. Las coordenadas se conservan aunque se limpie el directorio de build. npm puede eliminar paquetes instalados externamente; tras `npm install` o `npm ci`, use el goal de resolución para restaurarlos. No declare esas mismas entradas en `dependencies` como dependencias npm o `file:`. Para proyectos anteriores, traslade las coordenadas al campo nuevo y retire las referencias `file:.intino/web-artifacts/...`. Los directorios antiguos en `.intino` se conservan, pero dejan de ser el destino de instalación.

La importación y el goal de resolución preparan un `postinstall` en el cliente que ejecuta Maven desde el servidor hermano. Así `npm install`, `npm ci` y `pnpm install` restauran los WebArtifacts al terminar la instalación, con los repositorios y credenciales Maven. Un `postinstall` existente se conserva y se encadena antes de la resolución. Se requiere Java y `mvn` en PATH (o la variable `INTINO_MAVEN_EXECUTABLE` con la ruta del ejecutable). El script se guarda en `res/intino/resolve-web-artifacts.cjs`; `intinoServer` indica la ruta relativa al servidor en `package.json`.

En proyectos ya migrados, ejecute una vez `mvn intino:resolve-web-artifacts` desde el servidor para preparar este hook sin volver a importar el proyecto. Si se desactivan los scripts mediante `--ignore-scripts`, la resolución no se ejecuta en npm/pnpm: use el goal Maven explícitamente. En migraciones nuevas también queda ligado a `initialize`, por lo que `mvn install` lo ejecuta automáticamente. Para habilitar esa alternativa en un POM existente añada una ejecución del goal `resolve-web-artifacts` en la fase `initialize`.

El origen se configura como cualquier repositorio Maven del proyecto:

El resolvedor también convierte automáticamente las referencias antiguas `file:.intino/web-artifacts/...` a `intinoWebArtifacts`, usando los metadatos Maven del paquete local o las coordenadas del Legio como ayuda de migración. Conserva la versión seleccionada en la referencia de `package.json`. Esta conversión no reimporta el POM. Si no puede determinar las coordenadas, informa del error para que se declaren explícitamente.

Si un `package.json` antiguo o generado no tiene el campo `intinoWebArtifacts`, el resolvedor y el empaquetado recuperan las declaraciones `WebArtifact` del `artifact.legio` cliente y las guardan antes del build npm. No es necesario que existan referencias `file:`. Cuando el campo ya existe, incluso vacío, se respeta como configuración del cliente y no se vuelven a añadir dependencias desde Legio. Las dependencias declaradas explícitamente en npm también se conservan.

```xml
<repositories>
  <repository>
    <id>intino-release-libraries</id>
    <url>https://artifactory.intino.io/artifactory/release-libraries</url>
  </repository>
</repositories>
```

Para un Artifactory privado, use ese mismo `id` en `~/.m2/settings.xml` dentro de `<servers>` con sus credenciales. El plugin usa los repositorios y credenciales de Maven al resolver cada coordenada `groupId:artifactId:version`.

Konos no acepta un directorio como argumento: acepta un fichero de argumentos. Si no se proporciona `argumentsFile`, el plugin crea `target/intino/export.args` o `target/intino/build.args` con los directorios Maven convencionales. Aporte un fichero propio cuando el DSL requiera propiedades específicas (`dsl`, `level`, dependencias, etc.).

Por defecto, el código generado del servidor se escribe en `gen` (`generatedSourcesDirectory`). Los proyectos de accessors exportados se generan por separado en `${project.build.directory}/intino/accessors`, respetando el directorio de build del POM, incluso cuando está bajo `out`. Puede cambiar su destino con `<accessorsDirectory>` en la configuración del plugin. No añada ese directorio como fuente Java del servidor: cada accessor es un proyecto independiente con su propio POM. Si configura un `argumentsFile`, se pasa sin modificaciones y deberá ajustar su `outputpath` para mantener esta separación. Los directorios de accessors antiguos que ya existan en `gen` no se eliminan automáticamente.

Después de generar los accessors, `intino:export` ejecuta automáticamente `mvn package` en cada POM situado directamente bajo ese destino. Los JAR quedan normalmente en `<accessorsDirectory>/<tipo>#<nombre>-accessor/target/<artifactId>-<version>.jar`; si el POM del accessor configura otro directorio de build, Maven usa ese directorio. El log indica qué accessor se está empaquetando. Esto también ocurre al compilar el servidor cuando `export` está asociado a `generate-sources`.

El empaquetado reutiliza los archivos de settings de la sesión (`-s`, `-gs`), su repositorio local y su modo offline. Los repositorios de dependencias y plugins del servidor se incorporan a los POM de los accessors sin reemplazar los que ya declaren con el mismo identificador. Se requiere Maven en PATH; puede elegir otro ejecutable con `-Dintino.mavenExecutable=/ruta/a/mvn`. No instala ni publica los accessors en Artifactory: genera los JAR locales. Un fallo de empaquetado hace fallar `export`. Para generar solo las fuentes como antes, use `mvn intino:export -Dintino.skipAccessorPackage=true`.

Con un `argumentsFile` personalizado, el empaquetado toma su `outputpath`, que debe ser una ruta absoluta. Si Konos no produce proyectos de accessors, el goal termina sin ejecutar Maven adicional. Los proyectos antiguos que permanezcan bajo ese destino también se empaquetan; puede usar `mvn clean` para empezar desde un directorio de build limpio.

Durante `import`, el plugin conserva el valor de `Builder(generationPackage="...")` y las declaraciones `Parameter("...")` del `.legio`. Konos genera en el paquete del artefacto más ese sufijo: por ejemplo, `com.example.catalogo` y `generationPackage="box"` producen `com.example.catalogo.box`. Si no existe ese ajuste, el sufijo por defecto es `konos`. Se pueden sobrescribir con `generationPackage` y `moduleParameters` (lista separada por `;`).

El plugin localiza la raíz del proyecto Intino subiendo desde el módulo hasta encontrar `.intino` o `project.legio`; pasa `<raíz>/.intino` a Konos mediante `intino.project.path`, de modo que la caché queda por módulo en `.intino/Konos/<artifactId>` y nunca deja un directorio `konos` dentro del módulo. El importador toma el output del proyecto configurado por IntelliJ (`.idea/misc.xml`) o, si no existe, `<raíz>/out`, y genera el POM con `out/build/<módulo>`, `out/production/<módulo>` y `out/test/<módulo>`. Estas rutas se escriben relativas al directorio de cada POM, para conservar el mismo layout al mover el proyecto a otro equipo o al servidor de CI. Las clases compiladas se escriben en ese `outputDirectory`; no se fuerza `target/classes`.

## Generación incremental de Konos

La generación es incremental por defecto (`incremental=true`). Cada módulo guarda una caché independiente para `generate` (`Build`), `compile-ui` (`OnlyElements`) y `export` (`Export`) en `${project.build.directory}/intino/generation/`. Cuando las entradas y salidas coinciden, el plugin muestra `se omite la generación (sin cambios)` y no invoca Konos.

La huella SHA-256 incluye el contenido de los modelos y fuentes del módulo, recursos, argumentos de Konos, configuración Maven, JAR del builder y artefactos de las dependencias de compilación. Para la generación UI también incluye las fuentes, recursos, `package.json` y Webpack de los clientes detectados. No depende únicamente de fechas: reescribir un archivo con contenido idéntico no invalida la caché. Los directorios de dependencias y salidas como `node_modules`, `target`, `out` y `.intino` se excluyen al recorrer fuentes.

Se regenera cuando cambia una entrada, se añade o elimina un modelo, cambia una dependencia o el builder, falta una salida esperada o se altera el código generado. La primera ejecución y una caché corrupta también provocan generación. El estado se guarda solo tras una ejecución correcta; si el builder falla no se reutiliza el estado anterior. En `export`, los cambios posteriores del POM del accessor para configurar repositorios y el contenido de su `target` no invalidan la generación; borrar ese POM sí la invalida.

La decisión es por módulo y operación: si cambia un modelo se envía el contexto completo al builder para respetar dependencias entre definiciones. No se eliminan modelos del contexto de compilación basándose solo en su huella. Cuando Konos reescribe un `.java` con contenido idéntico, se conserva su fecha de modificación previa; si el contenido cambia, conserva la fecha nueva. Maven decide qué clases Java debe recompilar, incluyendo sus dependientes: no se evita una recompilación que su compilador considere necesaria.

Para forzar la generación de todas las operaciones Konos de una ejecución:

```bash
mvn intino:compile -Dintino.forceGeneration=true
mvn intino:compile-ui -Dintino.forceGeneration=true
mvn intino:export -Dintino.forceGeneration=true
```

Para desactivar la caché de generación de forma permanente, configure en el plugin:

```xml
<configuration>
  <incremental>false</incremental>
</configuration>
```

También puede usar `-Dintino.incremental=false`. `mvn clean` borra la caché cuando está dentro del directorio de build. La opción de generación completa no borra los fuentes editables del usuario. Si el builder consulta entradas externas no declaradas en el POM, los argumentos o los directorios supervisados, use `forceGeneration` o desactive la caché.

Omitir Konos no omite las demás tareas: `export` sigue ejecutando el empaquetado Maven de los accessors y `release-accessors` sigue distribuyéndolos; Maven sigue compilando Java cuando corresponde. La auditoría UI continúa según `auditUi`. El build Webpack mantiene su propia comprobación incremental y se puede forzar por separado con `-Dintino.forceUiBuild=true`.

## Auditoría de dependencias cliente

`fsevents` es exclusivo de macOS. El importador y la preparación de dependencias del cliente lo trasladan de `dependencies` o `devDependencies` a `optionalDependencies`, conservando su versión (o la versión opcional ya configurada). Así no bloquea la instalación en Linux o Windows con `EBADPLATFORM`. npm/pnpm actualizan sus lockfiles al instalar. Si instala directamente con `npm ci` antes de usar el plugin, confirme primero el `package.json` corregido y su lockfile actualizado en el repositorio.

La generación de Konos (`generate` y `compile-ui`) y el empaquetado UI (`package-ui`, incluido desde `package` o `release-ui`) muestran por defecto la salida de `npm audit` para los clientes declarados como `Service ... as UI`. También se audita al reutilizar un build web existente. Si ejecuta varios de esos goals en el mismo ciclo, puede aparecer un informe en cada etapa.

Para omitir la auditoría y su informe en una ejecución:

```bash
mvn intino:compile-ui -Dintino.auditUi=false
mvn intino:package -Dintino.auditUi=false
```

O configúrelo en el plugin del POM:

```xml
<configuration>
  <auditUi>false</auditUi>
</configuration>
```

`auditUi` vale `true` por defecto. El ejecutable se comparte con el build web: `-Dintino.npmExecutable=pnpm` utiliza `pnpm audit`. La salida se muestra directamente en la consola Maven/IntelliJ. La auditoría no instala dependencias ni ejecuta `audit fix`. Los hallazgos, un ejecutable ausente o errores del servicio se notifican y no detienen la generación; el tiempo máximo de espera es 120 segundos por cliente. Una cancelación del proceso Maven sí interrumpe la operación.

El informe depende del gestor, su lockfile, la configuración del registro y el acceso al servicio de auditoría. Si falta un lockfile o no hay conexión, puede no obtenerse un informe completo. Los WebArtifacts instalados desde Maven no quedan auditados por el mero hecho de estar en `node_modules`: el informe corresponde a las dependencias que conoce el gestor npm/pnpm.

## IntelliJ IDEA

Para que **Build** o **Rebuild** ejecute también los goals de este plugin, configure IntelliJ para delegar la compilación en Maven:

1. Abra `Settings` → `Build, Execution, Deployment` → `Build Tools` → `Maven` → `Runner`.
2. Active **Delegate IDE build/run actions to Maven**.
3. Recargue el proyecto Maven después de cambiar el `pom.xml`.

Con esa opción activa, al reconstruir el módulo IntelliJ invoca Maven. La fase `compile` ejecuta `intino:export` e `intino:generate` antes de compilar Java. No ejecuta la migración ni regenera el POM.

Los goals directos aparecen en la ventana **Maven**, dentro de **Plugins > intino**: `import`, `export`, `compile`, `compile-ui`, `package`, `release`, `validate`, `init` y `resolve-web-artifacts`. Si el módulo se creó después de abrir IntelliJ, haga clic derecho sobre su `pom.xml` y elija **Add as Maven Project**; después use **Reload All Maven Projects**. Entonces podrá lanzar `intino:compile`, `intino:compile-ui`, `intino:package`, `intino:validate` o `intino:release` con doble clic desde esa vista.

Antes de una compilación, ejecute `mvn intino:validate` para detectar un directorio `src`, cliente UI, `package.json` o `webpack.config.js` ausente. La validación no exige `artifact.legio` al servidor migrado. También aparece como goal directo en IntelliJ.

Para actualizar únicamente el código generado de los paquetes web, ejecute `mvn intino:compile-ui`. Invoca Konos con `compilation.mode=OnlyElements`, sin compilar Java ni ejecutar npm. Konos resuelve cada `Service InventarioElements as UI` en el directorio hermano `../inventario-elements`.

`generationPackage` admite un paquete completo, como `io.quassar.site.box`; si contiene puntos se usa directamente. Un nombre simple, como `box`, sigue siendo un sufijo del paquete del modelo UI.

`useLegioSettings` vale `false` por defecto: Konos usa `intinoBuilderVersion`, `generationPackage` y `moduleParameters` del POM, sin recuperar configuración antigua de `konos.properties`. El valor `true` queda como opción explícita de compatibilidad para builds antiguos. Konos reconoce también `.mvn` como raíz del proyecto. El parámetro opcional `archetype` acepta coordenadas Maven como `io.quassar:site-archetype:2.0.0`.

### Desarrollo del cliente web

Tras generar la UI con `intino:generate` o `intino:compile-ui`, `npm run dev`
y `npm run build` (también con `pnpm`) escriben directamente en
`${project.build.outputDirectory}/www/<cliente>`, el directorio que sirve Java.
Basta recargar la página para ver los cambios del cliente; no requiere reiniciar
Java ni ejecutar `package-ui`. Los cambios de Java o de los modelos Konos siguen
requiriendo su compilación habitual.

El plugin añade un bloque portable a `webpack.config.js` después de generarlo y
al ejecutar `package-ui`. Usa el directorio de salida del POM y rutas relativas,
conserva los scripts existentes y aplica la misma salida a desarrollo y producción.
`package-ui` lee esa ruta después de configurar Webpack y empaqueta el cliente
sin volver a copiar archivos sobre sí mismos.
