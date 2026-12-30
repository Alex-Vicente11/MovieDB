# MovieDB 🎬

Aplicación Android para explorar películas usando la API de [The Movie Database (TMDB)](https://www.themoviedb.org/). Desarrollada como proyecto de portfolio con enfoque en arquitectura limpia y buenas prácticas de la industria.

---

## Capturas de pantalla

| Películas populares | Detalle de película | Géneros |
|:---:|:---:|:---:|
| ![Popular Movies](screenshots/screenshot_popular.png) | ![Movie Detail](screenshots/screenshot_detail.png) | ![Genres](screenshots/screenshot_genres.png) |

| Favoritos | Videos y Trailers |
|:---:|:---:|
| ![Favorites](screenshots/screenshot_favorites.png) | ![Videos](screenshots/screenshot_videos.png) |

**Series de TV (Jetpack Compose)**

| Lista de series | Detalle de serie | Temporada y episodios |
|:---:|:---:|:---:|
| ![Series](screenshots/screenshot_series_list.png) | ![Detalle de serie](screenshots/screenshot_series_detail.png) | ![Temporada](screenshots/screenshot_series_season.png) |

---

## Stack tecnológico

| Categoría | Tecnología |
|---|---|
| Lenguaje | Kotlin |
| Arquitectura | Clean Architecture + MVVM |
| DI | Hilt |
| Red (REST) | Retrofit + OkHttp + Gson |
| Red (GraphQL) | Apollo Kotlin, sobre un proxy propio (Flask + Strawberry) |
| Persistencia | Room |
| Paginación | Paging 3 |
| Imágenes | Glide (pantallas XML) · Coil 3 (pantallas Compose) |
| Navegación | Navigation Component (Single Activity) + Safe Args |
| Async | Coroutines + StateFlow |
| UI | ViewBinding + Material Design 3 (XML) · Jetpack Compose + Material 3 (feature Series) |
| Logging | Timber |
| Crash/ANR reporting | Firebase Crashlytics |
| Detección de leaks | LeakCanary (solo `debug`) |
| Seguridad de red | Certificate Pinning (OkHttp) |

---

## Arquitectura

El proyecto sigue **Clean Architecture** organizada por features:

```
com.alexvicente.moviedb
├── core/                      # Código compartido entre features
│   ├── data/
│   │   ├── local/             # Room: DAOs, Entities, Database
│   │   ├── mapper/            # Entity → Domain mappers
│   │   └── network/           # Retrofit, Apollo, OkHttp, Interceptors
│   ├── di/                    # Módulos Hilt compartidos
│   ├── presentation/          # Tema (MovieDbTheme) y utilidades de Compose
│   ├── domain/model/          # Modelos de dominio
│   └── util/                  # Constants, Extensions, AppError, ReleaseTree
│
└── features/
    ├── favorites/             # Favoritos (100% local, sin API)
    ├── genres/                # Géneros + películas por género (Paging 3)
    ├── movie_details/         # Detalle de película
    ├── popular_movies/        # Películas populares (vía GraphQL/Apollo)
    ├── search/                # Búsqueda con debounce
    ├── tv_series/             # Series de TV: lista, detalle, reparto y temporadas (Jetpack Compose)
    └── videos/                # Videos/trailers de películas
```

Cada feature sigue la estructura:
```
feature/
├── data/          # DTOs, API, RepositoryImpl
├── di/            # Módulo Hilt del feature
├── domain/        # Modelos, Repository interface, UseCases
└── presentation/  # ViewModel, Fragment, Adapter, UiState
```

En `tv_series`, `presentation/ui/` contiene composables (Jetpack Compose) en lugar de adapters.

---

## Features

- **Películas populares** — primera página del listado, con caché offline (Room), consumida vía GraphQL/Apollo
- **Géneros** — lista de géneros con filtrado de películas por género (Paging 3)
- **Detalle de película** — información completa con rating, presupuesto, ingresos y géneros
- **Videos/Trailers** — reproducción de trailers vía app de YouTube o navegador web
- **Búsqueda** — búsqueda en tiempo real con debounce de 500ms
- **Favoritos** — agregar/eliminar favoritos almacenados localmente con Room
- **Series de TV (Jetpack Compose)** — listas paginadas (Populares y Mejor valoradas), detalle con reparto y temporadas, y detalle de temporada con episodios

---

## Configuración del proyecto

### Requisitos

- Android Studio Meerkat (2024.3.1 Patch 1) o superior, por `compileSdk 36`
- JDK 21 (JBR recomendado — configurar en **Settings → Build → Gradle → Gradle JDK**)
- API key de TMDB (Bearer Token de lectura)
- minSdk 24 / targetSdk 36

### Configuración de la API key

1. Crear una cuenta en [themoviedb.org](https://www.themoviedb.org/) y obtener un **Bearer Token** de lectura
2. En la raíz del proyecto, agregar al archivo `local.properties`:

```properties
TMDB_TOKEN=tu_bearer_token_aqui
```

3. Sincronizar Gradle — el token se inyecta automáticamente via `BuildConfig.TMDB_TOKEN`

> ⚠️ `local.properties` está en `.gitignore` y nunca debe subirse al repositorio.

### Clonar y ejecutar

```bash
git clone https://github.com/Alex-Vicente11/MovieDB.git
cd MovieDB
# Agregar TMDB_TOKEN a local.properties
# Abrir en Android Studio y ejecutar
```

---

## Tests

El proyecto cuenta con tres niveles de testing:

| Tipo | Herramientas | Cobertura |
|---|---|---|
| Unit tests | JUnit, MockK, Truth, Turbine, Paging Testing | 66 % de instrucciones |
| Unit tests con contexto Android | Robolectric | Incluido |
| Instrumentados | Espresso, Hilt Testing, MockK Android | Fragmentos principales |

### Ejecutar tests

```bash
# Unit tests
./gradlew testDebugUnitTest

# Reporte de cobertura JaCoCo
./gradlew jacocoTestReport
# Reporte en: app/build/reports/jacoco/html/index.html

# Tests instrumentados (requiere emulador o dispositivo)
./gradlew connectedAndroidTest
```

---

## Migración incremental a Jetpack Compose

La feature **Series de TV** está construida con Jetpack Compose dentro de una app cuyo resto sigue en XML. No es una reescritura: es una migración incremental, el escenario habitual en proyectos reales.

**Alcance:** lista paginada con dos categorías, detalle de serie (cabecera, sinopsis, reparto y temporadas) y detalle de temporada con episodios expandibles.

### Cómo conviven Compose y XML

- Cada pantalla Compose vive en un `Fragment` que aloja un `ComposeView` con `ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed`. El nav graph, Safe Args y la barra inferior no cambian.
- Los composables **no conocen el `NavController`**: reciben lambdas y es el Fragment quien navega.
- Misma arquitectura por capas que el resto de la app (`domain` / `data` / `presentation` / `di`) con Hilt. Lo único que cambia es la capa de UI.

### Decisiones de diseño

| Decisión | Por qué |
|---|---|
| Patrón `Route` (con estado) + `Screen` (sin estado) | La pantalla se previsualiza y se prueba sin ViewModel |
| La lista paginada usa `LoadState`; las cargas únicas, un `UiState` sellado | Paging ya modela su estado; envolverlo en un `UiState` lo duplicaría |
| El reparto tiene su propia llamada, estado y reintento (no `append_to_response`) | Si el reparto falla, el detalle de la serie sigue funcionando |
| El dominio no formatea ni conoce URLs de imágenes | Etiquetas y URLs viven en presentación |
| Los datos ausentes se normalizan en el mapper | La UI solo decide mostrarlos u ocultarlos; la calificación se decide por `vote_count` |
| Fechas con `SimpleDateFormat` estricto y en el idioma del contenido (`es-MX`) | `minSdk 24`: `java.time` existe desde la API 26; un parser permisivo aceptaría fechas imposibles |
| Coil usa su propio cliente HTTP | El `OkHttpClient` compartido está configurado para las APIs (cabeceras de TMDB, certificate pinning y log del cuerpo), no para descargar imágenes |
| `safeApiCall` en `core` | Un solo lugar para traducir excepciones a `Resource`, relanzando `CancellationException` |

### Hallazgos durante el desarrollo

| Hallazgo | Causa | Resolución |
|---|---|---|
| Cierre al paginar: `Key "…" was already used` | TMDB reordena las listas mientras se pagina y una serie aparece en dos páginas | Filtrar repetidos en el repositorio, con test de regresión |
| Fallo de compilación al agregar Coil 3.3.0 | Está compilado con Kotlin 2.2 y el proyecto usa 2.0.21 | Fijar una versión anterior de Coil hasta migrar Kotlin |
| Posible clave repetida en el reparto | Un actor puede aparecer dos veces con distinto papel | `key` por `credit_id` en lugar de por `id` |
| Los «Especiales» (temporada 0) se confundían con un argumento ausente | El `0` es válido; el centinela es `-1` | Centinela fuera del dominio válido, con test |
| `vote_average` llega como `0.0` sin votos | Sin votos no hay calificación | Mostrar la calificación solo si `vote_count > 0` |

### Pruebas

- **Unitarias:** `PagingSource` (con `TestPager`), repositorios, ViewModels (con `MainDispatcherRule` y fakes que registran las consultas), contrato con respuestas reales de TMDB guardadas como fixtures, y funciones puras de presentación.
- **Verificación manual:** `debug` y `benchmark` (R8 con Gson), y LeakCanary entre pantallas durante el desarrollo.
- **UI Compose (Robolectric):** estados, callbacks, restauración de estado, tamaños y font scale de las pantallas y componentes.

---

## Decisiones técnicas destacadas

**Caché offline en Populares** — Primero se muestra lo guardado en Room; la red solo se consulta cuando la caché está vacía o tiene más de 30 minutos. Se pide una sola página: Paging 3 se usa en Géneros y Series.

**Manejo de errores centralizado** — `AppError` + `ErrorMapper` + `Resource<T>` proveen un sistema unificado de manejo de errores en todas las capas, extendido para cubrir también los errores de GraphQL (ver sección de GraphQL/Apollo).

**Single Activity** — Toda la navegación ocurre dentro de `MainActivity` mediante Navigation Component.

**Favoritos sin API** — El módulo de favoritos es 100% local — Room es la única fuente de datos, sin Retrofit ni DTOs.

**Convivencia REST + GraphQL** — El proyecto consume datos tanto por Retrofit (REST, directo a TMDB) como por Apollo (GraphQL, vía proxy propio), decisión consciente para demostrar migración incremental sin reescribir toda la capa de red de una vez (ver sección siguiente).

---

## GraphQL / Apollo Kotlin

El feature de **películas populares** consume datos a través de un **proxy GraphQL propio** en vez de hablar directo con el REST de TMDB, mientras el resto de la app (detalle, videos, búsqueda) sigue usando Retrofit sin cambios — una migración **incremental y selectiva**, no un reemplazo total de la capa de red.

### Por qué un proxy

TMDB no ofrece una API GraphQL nativa. El proxy (Flask + [Strawberry](https://strawberry.rocks/)) actúa como capa de traducción: expone un schema GraphQL hacia Android, y por dentro sigue consumiendo el REST de TMDB como cualquier otro cliente — el mismo patrón de **BFF (Backend For Frontend)** que usan empresas con múltiples microservicios detrás de una sola API orientada al cliente.

```
Android (Apollo Kotlin) → Proxy Flask/Strawberry (Render) → TMDB REST API
```

- **Repo**: [`moviedb-graphql-proxy`](https://github.com/Alex-Vicente11/moviedb-graphql-proxy)
- **Desplegado en**: Render (free tier), `https://moviedb-graphql-proxy.onrender.com/graphql`

### Beneficios de infraestructura demostrados (no solo teóricos)

- **Selección de campos** — el cliente pide solo los 9 campos que usa su modelo `Movie`. El resto del schema, como `genres`, no viaja a la app.
- **Un solo round-trip para datos anidados** — el proxy resuelve los géneros dentro de la misma query (`popularMovies { genres { name } }`), sin una segunda llamada REST a `/genre/movie/list`. La app no los pide: no los muestra, y un fallo al obtenerlos anularía toda la lista.
- **Problema N+1 identificado y resuelto** — el resolver de géneros originalmente repetía la llamada a TMDB por cada película. Se resolvió con un cache en memoria con TTL de 1 hora, verificado empíricamente con logging temporal (1 sola llamada real en vez de 20 por página).

### Hallazgo técnico: incompatibilidad de spec entre Strawberry y Apollo Kotlin

La introspección HTTP estándar de GraphQL falló al descargar el schema: Strawberry incluye `DIRECTIVE_DEFINITION` como ubicación de directiva (parte de una extensión del spec de GraphQL aceptada recientemente), que **Apollo Kotlin no soporta en ninguna versión estable** (confirmado hasta la 4.2.0; solo existe en snapshots 5.x no productivos). Solución: generar el SDL del schema manualmente (`schema.as_str()` de Strawberry) y usarlo como archivo local en vez de depender de `downloadApolloSchema` vía introspección — evita la ruta del ecosistema que aún no está sincronizada, sin perder tipado fuerte ni generación de código.

### Manejo de errores GraphQL (distinto de status codes HTTP)

A diferencia de REST, una respuesta GraphQL casi siempre es `200 OK` — el éxito o fallo se reporta dentro del body, no en el código HTTP. Se implementó manejo diferenciado en 3 niveles, integrado al sistema de errores existente (`AppError`, `ErrorMapper`):

1. **Errores de red/transporte** (`ApolloNetworkException`) → `AppError.Network`
2. **Respuesta sin datos utilizables** (errores GraphQL con `data == null`, o una lista de películas vacía) → excepción custom `GraphQLDataException` → `AppError.GraphQL`. Se conserva la caché; si no hay, el usuario ve un mensaje propio y no el texto técnico del proxy
3. **Éxito parcial** (datos *y* errores en la misma respuesta — posible en GraphQL, no en REST) → se muestran los datos disponibles sin romper la pantalla, con log interno (`Timber.w`) del campo que falló. En release el log queda como breadcrumb de Crashlytics: solo se envía junto con un crash o una excepción registrada

### Certificate Pinning sobre ambos dominios

El `CertificatePinner` de OkHttp se comparte entre Retrofit y Apollo (mismo `OkHttpClient` inyectado), pinneando hoja + CA intermedia para `api.themoviedb.org` y `moviedb-graphql-proxy.onrender.com`. Pinnear la CA intermedia (no solo la hoja) tolera la rotación automática de certificados del proxy (gestionados por Render) sin romper la app en cada renovación. Verificado corrompiendo los pines a propósito y confirmando `SSLPeerUnverifiedException: Certificate pinning failure!` en Logcat, con el detalle completo de certificados esperados vs. recibidos.

### Testing del flujo GraphQL

A diferencia de Retrofit —donde `MockWebServer` simula respuestas HTTP crudas—, el repositorio de Apollo se testea mockeando directamente el contrato de `ApolloClient` con MockK: se simula lo que `.execute()` devuelve o lanza, sin pasar por una capa de transporte real. La construcción de respuestas falsas usa `ApolloResponse.Builder` para los casos de éxito y error GraphQL (`response.hasErrors() && data == null`), y excepciones reales de Apollo (`ApolloHttpException`, `ApolloNetworkException`) para los casos de error de red/HTTP — preservando toda la cobertura de caché offline-first (válido/expirado/vacío) que ya existía para el repositorio basado en Retrofit, sin cambios de comportamiento.

Esos tests se complementan con `PopularMoviesRepositoryIntegrationTest`, que usa el `ApolloClient` real contra `MockWebServer`: ahí es Apollo quien convierte el HTTP y el JSON en `data`, `errors` o `exception`, y no una respuesta armada en el test.

### Por qué no se migró todo a GraphQL

Fue una decisión deliberada de alcance, no una limitación técnica: extender el proxy para cubrir `movieDetail`, videos y búsqueda es perfectamente viable (el patrón ya está probado), pero no aporta aprendizaje adicional sobre lo ya demostrado con `popularMovies`. Mantener ambos clientes conviviendo también refleja un escenario real de migración incremental, más representativo de cómo ocurre en equipos de producción que una reescritura completa de una sola vez.

---

## CI/CD Pipeline

Este proyecto cuenta con un pipeline de integración continua implementado con **Jenkins** y **Docker**, siguiendo un enfoque de Infrastructure as Code, migrado a **Multibranch Pipeline** para descubrir automáticamente ramas y Pull Requests sin configuración manual por rama.

### Infraestructura

- **`ci/Dockerfile`**: define un agente Jenkins personalizado (basado en `jenkins/jenkins:lts`) con Android SDK, build-tools y platforms preinstalados, garantizando builds reproducibles sin configuración manual.
- **`Jenkinsfile`**: define el pipeline como código, con las siguientes etapas:
  1. **Checkout** — usa `checkout scm`, delegando en la configuración del Multibranch Pipeline para clonar la rama o Pull Request correcto en cada contexto (vía SSH, con Deploy Key de solo lectura)
  2. **Prepare SDK** — genera `local.properties` con la ruta del SDK y sin el token de TMDB, que ningún paso necesita
  3. **Lint** — análisis estático de código
  4. **Unit Tests** — ejecuta la suite completa de tests unitarios
  5. **Build APK** — compila el `.apk` de debug para comprobar que se empaqueta; no lo archiva (solo en `main` y en Pull Requests, ver detalle abajo)

### Multibranch Pipeline

El job escanea el repositorio completo y crea automáticamente un sub-job por cada rama que contenga un `Jenkinsfile`, además de detectar Pull Requests como jobs independientes.

- **Discover branches**: descubre ramas automáticamente, excluyendo aquellas que ya están cubiertas por un Pull Request abierto (evita builds duplicados)
- **Discover pull requests from origin**: descubre PRs y ejecuta el build sobre un **merge simulado** con la rama destino (estrategia *"Merging the pull request with the current target branch revision"*), validando cómo quedaría el código ya integrado, no solo la rama aislada
- **Checkout over SSH**: fuerza que el clonado use la Deploy Key SSH dedicada, separado de las credenciales usadas para el descubrimiento vía API de GitHub
- **Scan periódico**: re-escaneo cada 1 hora como respaldo del webhook
- **Orphaned Item Strategy**: sub-jobs de ramas eliminadas se descartan automáticamente tras 7 días

### Build condicional por contexto

El stage `Build APK` solo se ejecuta en `main` o cuando el build corresponde a un Pull Request (`changeRequest()`), evitando generar artefactos innecesarios en ramas de feature sueltas sin PR abierto:

```groovy
stage('Build APK') {
    when {
        anyOf {
            branch 'main'
            changeRequest()
        }
    }
    steps {
        sh './gradlew assembleDebug'
    }
}
```

Lint y Unit Tests corren siempre, en cualquier rama o PR, dando señal temprana de errores sin esperar a un merge.

### Automatización

El pipeline se dispara automáticamente en cada `push` a cualquier rama y en cada evento de Pull Request (`opened`, `synchronize`, etc.) mediante un **webhook de GitHub**, sin intervención manual.

### Branch Protection

La rama `main` está protegida mediante un **Ruleset** de GitHub:

- Requiere Pull Request antes de mergear (no se permite push directo a `main`)
- Requiere que el check `build` de GitHub Actions pase exitosamente; el de Jenkins (`continuous-integration/jenkins/pr-merge`) es informativo
- Requiere que la rama esté actualizada con `main` antes de mergear
- Bloquea force pushes y restringe la eliminación de la rama

Este flujo fue validado de punta a punta: se forzó intencionalmente el fallo de un test (`assertThat(movies).hasSize(5)` → `hasSize(4)`) para confirmar que GitHub bloquea el botón de merge mientras el check requerido esté en rojo, y que se desbloquea automáticamente al corregir el test y que el build vuelva a pasar.

### Seguridad

- Autenticación vía SSH con una **Deploy Key dedicada de solo lectura** (`git`), independiente de las credenciales personales del desarrollador y separada del token usado para el descubrimiento de ramas/PRs vía API
- Autenticación vía **Personal Access Token (fine-grained)** para el descubrimiento de ramas/PRs y el reporte de status checks a GitHub, con permisos mínimos necesarios (Contents: read, Pull requests: read, Commit statuses: read/write)
- Credenciales gestionadas mediante el sistema de Credentials de Jenkins (nunca expuestas en texto plano)

### Reproducibilidad

Se validó que el `.apk` generado por el pipeline es **binariamente idéntico** (0 bytes de diferencia por archivo) al generado localmente, confirmando la consistencia del entorno de build. Se comprobó cuando el pipeline todavía usaba el token de TMDB; desde que no lo usa, el valor de `BuildConfig.TMDB_TOKEN` es distinto.

---

## CI/CD con GitHub Actions

Como ejercicio comparativo, el mismo pipeline se replicó en **GitHub Actions**, usando el CI nativo de la plataforma en vez de un servidor propio.

### Estructura

A diferencia de Jenkins (un único `Jenkinsfile` con lógica condicional según el contexto), el pipeline de Actions se dividió en **dos workflows independientes**, cada uno con una única responsabilidad:

- **`.github/workflows/android-ci-pr.yml`** — trigger `pull_request` hacia `main`. Corre Checkout, Prepare SDK, Lint, Unit Tests y Build APK siempre (al estar acotado al contexto de PR, no necesita condicional). Es el check que protege `main`.
- **`.github/workflows/android-ci-branch.yml`** — trigger `push` a cualquier rama. Mismas etapas, pero `Build APK` condicionado a `github.ref == 'refs/heads/main'`, evitando generar artefactos en ramas de feature sueltas. Es informativo: su job se llama `branch-build`, y el Ruleset solo exige `build`.

Separar en dos archivos (en vez de un único workflow con ambos triggers, como se intentó inicialmente) resolvió además un problema real de builds duplicados: un mismo push a una rama con PR abierto disparaba el workflow dos veces (`push` y `pull_request`) por el mismo cambio.

### Equivalencias con Jenkins

| Jenkins | GitHub Actions | Nota |
|---|---|---|
| `agent any` + `ci/Dockerfile` | `runs-on: ubuntu-latest` | Actions ya trae Android SDK preinstalado; Jenkins requirió construir una imagen propia |
| `checkout scm` | `actions/checkout@v6` | Equivalente directo |
| `when { anyOf { branch 'main'; changeRequest() } }` | `if: github.ref == 'refs/heads/main'` (en el workflow de branch) | En Actions, el equivalente al contexto de PR ya está separado en su propio workflow, sin necesitar el condicional |
| Multibranch Pipeline + Behaviours (discovery de ramas/PRs) | No aplica — cualquier push o PR con el archivo en `.github/workflows/` dispara el workflow automáticamente | Actions no requiere configurar discovery |
| `junit` (en `post`) | `actions/upload-artifact@v7` | Jenkins muestra los resultados de los tests; Actions los publica como archivos |
| Webhook de GitHub configurado manualmente | Integración nativa | Sin webhooks que mantener ni scans manuales de respaldo |

### Branch Protection con Ruleset (Jenkins + Actions)

La rama `main` está protegida por el mismo Ruleset descrito en la sección de Jenkins, con ambos sistemas de CI reportando estado:

- **GitHub Actions — required.** El check requerido en el Ruleset se llama `build`, que corresponde al **nombre del job** dentro del YAML (`jobs: build:`), no al nombre visible compuesto que muestra la interfaz (`Android CI PR / build (pull_request)`). Este fue el hallazgo clave de un troubleshooting extenso: GitHub hace el matching contra el identificador del job, no contra el string completo mostrado en la UI. Por eso cada workflow usa un nombre de job distinto: `build` en `android-ci-pr.yml`, que es el que protege `main`, y `branch-build` en `android-ci-branch.yml`. Repetir el nombre haría requeridos a los dos, y GitHub lo desaconseja porque el resultado puede ser ambiguo.
- **Jenkins (`continuous-integration/jenkins/pr-merge`) — informativo.** Sigue corriendo y reportando en cada PR (vía Commit Status API), pero no bloquea el merge. Se mantiene como pipeline de referencia para practicar administración de infraestructura propia (agentes Docker, credenciales, Multibranch Discovery).

Este flujo fue validado de punta a punta con el mismo método que Jenkins: se rompió intencionalmente un test para confirmar que GitHub bloqueaba el merge mientras el check requerido estuviera en rojo, y se confirmó el desbloqueo automático al corregirlo.

### Seguridad

- **El CI no usa el token de TMDB**, ni en Actions ni en Jenkins: ningún paso lo necesita, porque los tests no salen a la red
- **El APK se compila, pero no se publica.** El repositorio es público y el token va embebido en `BuildConfig`: enmascarar un secret en los logs no lo protege si termina dentro de un artefacto descargable

### Panorama: ¿por qué elegir Jenkins o GitHub Actions?

La elección real en la industria depende menos del tamaño de la empresa y más de estos factores:

- **Dónde vive el código** — el CI nativo de la plataforma (Actions para GitHub, GitLab CI para GitLab) suele ganar por defecto si no hay una razón para pelear contra esa integración.
- **Quién es dueño de la infraestructura** — sectores regulados (banca, salud, gobierno) suelen requerir CI **self-hosted** por compliance, favoreciendo Jenkins u otras soluciones on-premise, independientemente del tamaño de la empresa.
- **Complejidad heredada del pipeline** — Jenkins y su ecosistema de plugins siguen siendo dominantes en organizaciones con pipelines viejos, heterogéneos o muy específicos de negocio.
- **Tamaño del equipo de plataforma** — equipos pequeños sin presupuesto para mantener infraestructura propia suelen preferir soluciones SaaS como Actions, sin servidores que administrar.

Otras herramientas equivalentes: GitLab CI/CD, CircleCI, Azure DevOps Pipelines, AWS CodePipeline/CodeBuild, TeamCity, Bamboo (CI); ArgoCD/Flux (CD vía GitOps, complementarias a un CI, no sustitutas).

---

## Seguridad de red

Además del Certificate Pinning documentado en la sección de GraphQL/Apollo (que cubre ambos dominios consumidos por la app), el manejo de secretos sigue esta postura:

- El token de TMDB para el flujo de **películas populares** nunca llega al cliente Android — vive únicamente en el `.env` del proxy desplegado en Render.
- Los flujos restantes (`movieDetail`, videos, búsqueda y Series) siguen consumiendo TMDB directo vía Retrofit, con el token en `BuildConfig.TMDB_TOKEN` — ver nota en Deuda técnica.
- `AuthInterceptor` envía ese token solo a `api.themoviedb.org`, nunca al proxy, y el log de OkHttp lo oculta con `redactHeader`.
- `EncryptedSharedPreferences` se evaluó para este proyecto, pero no aplica aquí: protege secretos guardados en runtime (p. ej. un JWT de sesión tras un login), no un valor que ya nace hardcodeado en el binario compilado como `BuildConfig`. Se reserva para otro proyecto con autenticación real de usuario.

---

## Observabilidad

El proyecto integra un stack de logging y monitoreo en producción: **Timber** para logging estructurado, y **Firebase Crashlytics** para reporte de crashes y ANR — ambos con comportamiento diferenciado por build type y verificados empíricamente, no solo compilados.

### Timber

- **Debug**: `Timber.DebugTree()` — auto-tagging por clase, logs completos en Logcat.
- **Release**: `ReleaseTree` (custom) — descarta todo por debajo de `WARN`; los niveles `WARN`/`ERROR` se reenvían a Crashlytics (`log()` como breadcrumb, `recordException()` para excepciones).
- **Regla de R8** (`proguard-rules.pro`): `Timber.v/d/i` se eliminan del bytecode en release vía `-assumenosideeffects`; `w`/`e` se preservan intencionalmente para que `ReleaseTree` pueda seguir reportándolos.

Verificado en el `.dex` del APK de release con marcadores únicos por nivel de log: `v`/`d`/`i` ausentes tras la regla, `w`/`e` presentes como control positivo.

### Firebase Crashlytics

- SDK integrado vía Firebase BoM, con recolección restringida a release (`setCrashlyticsCollectionEnabled(BuildConfig.ENABLE_CRASH_REPORTING)`, que solo es `true` en `release`) para no contaminar el dashboard con pruebas locales.
- **ANR monitoring** incluido automáticamente por el SDK, sin configuración adicional.

### Patrón de verificación: `DebugActions`

Para probar Crashlytics sin dejar código de prueba alcanzable en producción, se usó una interfaz (`DebugActions`, en `main`) con una implementación distinta por *source set*:

| Source set | Comportamiento |
|---|---|
| `debug` | Lanza un `RuntimeException` real y bloquea el hilo principal (10s) para simular un ANR — disparadores reutilizables desde un botón/long-press debug-only en `MovieDetailsFragment` |
| `release` | No-op |

Gradle nunca fusiona `debug` y `release` en el mismo build, así que el disparador de prueba **no puede compilarse** en producción — una garantía a nivel de compilación, no una condición en runtime. El binding entre la interfaz y la implementación activa se resuelve vía Hilt (`@Binds`), sin ramificar con `BuildConfig.DEBUG` en el código de producción.

Ambos flujos —crash y ANR— se verificaron de extremo a extremo: forzados manualmente (el ANR con `adb shell input` mientras el hilo estaba bloqueado, reproduciendo un timeout real de dispatch), y confirmados en Firebase Console con el stack trace completo hasta el listener exacto.

### Nota de testing: Robolectric y la Application real

Al integrar Crashlytics, los tests de Room con Robolectric (`MovieDaoTest`, `FavoritesDaoTest`) empezaron a fallar con `IllegalStateException` en `FirebaseApp` — Robolectric instancia la `Application` declarada en el manifest por defecto, y su `onCreate()` ahora llama a `FirebaseCrashlytics.getInstance()` antes de que `FirebaseApp` esté inicializado en el entorno simulado (a diferencia de un dispositivo real, donde un `ContentProvider` de Firebase se adelanta). Se resolvió con `@Config(application = Application::class)`, aislando estos tests —que solo necesitan un `Context` válido para Room— de cualquier dependencia de `Application` real.

### LeakCanary

- Dependencia **solo en `debug`** (`debugImplementation`): no llega a `benchmark` ni a `release` (comprobado con `:app:dependencies --configuration <variante>RuntimeClasspath`).
- Detectó un leak real: el adapter de `PopularMoviesFragment` retenía el `RecyclerView` de la vista destruida mientras se estaba en el detalle (H9, ver [Performance](#performance-y-profiling)). Con el arreglo ya no reporta retención.
- Uso y problemas conocidos en [`docs/profiling/03-guia-leakcanary.md`](docs/profiling/03-guia-leakcanary.md).

---

## Performance y profiling

Las optimizaciones siguen un método fijo: *primero medir, después optimizar*. Cada cambio va en su propio commit, con un test de regresión que **falla sin el arreglo** y con su medición antes/después. Los tiempos salen de un dispositivo físico (realme 7 5G, Android 12) con el build `benchmark` (R8, no debuggable); la memoria y los leaks se analizaron en `debug` con heap dumps y [LeakCanary](https://square.github.io/leakcanary/). Varios cambios son correcciones de memoria o de trabajo redundante y **no** mejoran tiempos: el informe lo dice así.

| ID | Hallazgo | Estado |
|---|---|---|
| H0 | El `RecyclerView` de Popular no reciclaba (20 `ViewHolder` de golpe) | ✅ Corregido. Demostrado en memoria, `Views` y `ViewHolder` creados; indicio (no prueba) de menos jank |
| — | Scroll: `shader_compile` de 37–65 ms en la `RenderThread`, ~22 s después de empezar el recorrido (T1 y T3) | ✅ Artefacto del protocolo (caché de shaders vacío): con caché lleno (T4) baja a 2.1 ms. n = 1 |
| — | Apertura del detalle: frames de ~60 ms esperando a la `RenderThread` (compilación de shaders) | ✅ Artefacto del protocolo (T4, n = 1). Con caché lleno queda un `doFrame` de 34.4 ms que espera a la `RenderThread` (capas, texturas y `VectorDrawable`; qué dibuja cada una sin verificar) |
| — | Volver a la lista: `RV OnLayout` con 5 `onCreateViewHolder` (~44 ms de un `doFrame` de 61.5 ms en T4) y una capa de pantalla completa (T2) | 🔎 Coste real del hilo principal, medido en T3, T4 y T5 (`doFrame` de 57–62 ms en los cuatro `BACK`); qué lo reduciría no se ha probado |
| H7 | `getPopularMovies()` se llamaba 2 veces al volver del detalle (guarda de `savedInstanceState` + `TextWatcher`) | ✅ Corregido. Demostrado con Logcat, tests de regresión y los traces T3 y T4 (ninguna consulta de populares tras el `BACK`). **Sin mejora de tiempos medida** |
| — | ~80 % de los frames con Buffer Stuffing, en antes y después | 🔎 Sin diagnosticar |
| — | Glide: caché de imágenes (lista y detalle) | ✅ Comportamiento esperado: 1 descarga por póster, memoria en el scroll, disco al reiniciar y en modo avión |
| — | Glide: `placeholder` vectorial + `withCrossFade()` en las imágenes del detalle | 🔎 Apoyada por T5 (n = 1): en la segunda apertura (`MEMORY_CACHE`) desaparecen la rasterización del placeholder y el cross-fade; no se pueden separar sin cambiar código |
| — | El póster del detalle no reutiliza ninguna descarga de la lista | 🔎 Causa sin investigar |
| H9 | La vista destruida de Popular seguía retenida mientras se estaba en el detalle (1 `RecyclerView`, 5 `MovieViewHolder` y 6 `Bitmap` de la lista) | ✅ Corregido (`661af70`). Demostrado con un test rojo/verde, LeakCanary y heap dumps (una captura de cada). Es un arreglo de memoria: **sin mejora de tiempos medida** |
| — | `FavoritesViewModel.observeIsFavorite` dejaba vivo un collector por llamada | ✅ Corregido (`c96331e`). Demostrado con un test rojo/verde (`expected 1 / but was 2`); efecto en la app sin medir |
| — | Crecimiento de ~12 MB del `Java Heap` durante el escenario A | ✅ No es retención de objetos Java (`Heap Alloc` +1.1 MB, n = 5; sin acumulación en los heap dumps). 🔎 Interpretación como *churn*: sin medir asignaciones; ~4.6 MB sin atribuir |
| — | LeakCanary en `debug` | ✅ Sin efecto apreciable en `PopularMoviesFragmentTest` (n = 2 por condición, dentro de la variación entre corridas) |
| B | Escenario B (Genres, Paging 3) | ⏳ Pendiente |

**Estado:** escenario A (Popular) analizado; escenario B (Genres, Paging 3) pendiente. Informe completo, con metodología, evidencia y limitaciones, en [`docs/profiling/PERFORMANCE.md`](docs/profiling/PERFORMANCE.md); protocolos de reproducción y glosario en [`docs/profiling/`](docs/profiling/).

---

## Deuda técnica conocida

- Cobertura de unit tests: 66 % de instrucciones y 48 % de ramas; ver [Testing.md](docs/testing/Testing.md).
- Tests instrumentados pendientes: `MovieDetailsFragment` y `VideosFragment`
- `fallbackToDestructiveMigration` activo — se eliminará cuando se implementen migraciones de Room
- `TMDB_TOKEN` queda embebido en el `.apk` compilado localmente (el del CI no lo lleva) para los flujos no migrados a GraphQL (`movieDetail`, videos, búsqueda y la feature Series) — limitación inherente de `BuildConfig`, aceptable en este contexto por tratarse de un token de solo lectura sobre una API pública. El flujo de **películas populares** ya resuelve esto vía el proxy GraphQL (ver sección GraphQL/Apollo); extender el proxy a los flujos restantes eliminaría el token del cliente por completo, pero se dejó fuera de alcance de este proyecto a propósito — fue una decisión consciente, no una limitación técnica sin solución conocida.
- Perfilado de rendimiento: falta el escenario B (Genres con Paging 3); ver [Performance](#performance-y-profiling)
- Tests de los `Route` con Hilt de las pantallas Compose de Series pendientes.
- El espacio bajo el `BottomNavigationView` en la lista de series es un valor provisional (80 dp); igualarlo al de las pantallas XML.
- Kotlin 2.0.21, AGP 8.6.0 y el BOM de Compose 2025.04.01 quedaron atrás: Coil está fijado en una versión anterior. Migrarlos en conjunto.
- `safeApiCall` solo se usa en la feature Series; otros repositorios mantienen su propio `try/catch`.

---

## Licencia

Este proyecto es de uso educativo y portfolio personal.