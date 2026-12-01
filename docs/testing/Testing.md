# Estrategia de testing

Guía de qué se prueba en cada nivel, cómo ejecutarlo y qué convenciones sigue el proyecto.
Los comandos están escritos para PowerShell (Windows); en Linux/macOS usa `./gradlew`.

## Qué se prueba y dónde

| Nivel | Carpeta | Herramientas | Qué cubre |
|---|---|---|---|
| Unitarios | `src/test` | JUnit4, MockK, Truth, Turbine, coroutines-test, `TestPager` | `PagingSource`, repositorios, ViewModels (con `MainDispatcherRule`), contrato con respuestas reales de TMDB (fixtures), funciones puras de presentación, lógica de modelos de dominio y mappers (formatos, fechas, conversiones DTO ↔ entidad ↔ dominio), `ErrorMapper`, `safeApiCall` y `ReleaseTree` |
| UI Compose | `src/test` (Robolectric) | `createAndroidComposeRule<ComponentActivity>()` | Pantallas y componentes de la feature Series: estados, callbacks, estado expandible, restauración de estado, tamaños y font scale |
| Contrato de navegación | `src/test` (Robolectric) | Safe Args | Las claves `ARG_*` de los ViewModels coinciden con los `android:name` de `nav_graph.xml` |
| Instrumentados | `src/androidTest` | Espresso, Hilt (`@HiltAndroidTest`, `@BindValue`), `createEmptyComposeRule()` | Fragments XML, navegación con `MainActivity` real y recorrido E2E de Series |

Archivos de UI Compose de Series: `TvSeriesDetailsScreenTest`, `TvSeriesScreenTest`, `TvSeasonScreenTest`,
`TvEpisodeItemTest`, `TvSeriesStateRestorationTest`, `TvSeriesConfigurationTest`.
Navegación: `NavGraphArgsContractTest` (JVM), `NavigationTest` y `TvSeriesNavigationTest` (instrumentados).

## Cómo ejecutarlos

```powershell
# Todos los unitarios y de UI Compose (JVM, sin emulador)
.\gradlew testDebugUnitTest

# Conteo de tests unitarios (449 el 29-nov-2026)
$t=0; Get-ChildItem app\build\test-results\testDebugUnitTest\*.xml | % { $t += [int]([xml](Get-Content $_.FullName -Raw -Encoding UTF8)).testsuite.tests }; $t

# Una sola clase
.\gradlew testDebugUnitTest --tests "*TvEpisodeItemTest*"

# Comprobar que compilan las dos variantes de tests (útil tras tocar testShared)
.\gradlew :app:compileDebugUnitTestKotlin :app:compileDebugAndroidTestKotlin

# Instrumentados (requieren emulador o dispositivo con las animaciones desactivadas)
.\gradlew connectedDebugAndroidTest

# Una clase instrumentada
.\gradlew connectedDebugAndroidTest "-Pandroid.testInstrumentationRunnerArguments.class=com.alexvicente.moviedb.navigation.TvSeriesNavigationTest"

# Cobertura de los unitarios (HTML en app/build/reports/jacoco/html)
.\gradlew jacocoTestReport
```

> **No uses `./gradlew test`.** Ejecuta los unit tests de todas las variantes, y los tests de UI Compose solo
> funcionan en `debug`, el único tipo de build que incluye `ui-test-manifest`. Usa `testDebugUnitTest`.

## Dónde va cada archivo de apoyo

| Lo usa… | Carpeta |
|---|---|
| Unitarios e instrumentados | `src/testShared/java` (fábricas, fakes de datos fijos) |
| Solo unitarios | `src/test/java` |
| Solo instrumentados | `src/androidTest/java` |

Los helpers viven bajo el package `com.alexvicente.moviedb.testutil`, agrupados por subpackage:

- `src/testShared/java`: `extensions`, `factories` y `canned`.
- `src/test/java`: `Fixtures`, `fakes` y `rules`.
- `src/androidTest/java`: `CustomTestRunner`, `espresso` (`WaitForView`, `RecyclerViewActions`) y `hilt`
  (`launchFragmentInHiltContainer`).
- `src/debug/java`: `HiltTestActivity` (package `testutil.hilt`). Vive en `debug` porque se declara en el
  manifest de debug.

`testShared` se compila dentro de `test` y de `androidTest`. Por eso **un nombre de clase no puede repetirse**
entre `testShared` y `src/test` (daría `Redeclaration`), y un archivo de `testShared` solo puede depender de
librerías presentes en ambos classpaths.

## Convenciones

- **Fakes antes que mocks.** Un `mockk(relaxed = true)` sobre un método que devuelve una clase sellada
  (`Resource`) devuelve un mock que no coincide con ninguna rama del `when` y rompe lejos del origen.
- **Nombres de fakes:** `Fake*` (en `src/test`) son los que cada test configura con `result`/`requested`;
  `Canned*` (en `testShared`, package `testutil.canned`) devuelven datos fijos y registran los argumentos
  recibidos. El package distingue unos de otros; no hace falta recordar la diferencia.
- **Fábricas** (`MovieFactory`, `MovieDetailsFactory`, `VideoFactory`, `TvSeriesFactory`, `TvSeasonFactory`, `FavoriteFactory`): un parámetro con valor por defecto por campo,
  ids únicos en las listas (las listas Compose usan `key = { it.id }`).
- **Textos en los tests:** se leen de `R.string` con `composeRule.activity.getString(...)`, no se escriben literales.
- **Estilo:** nombres `whenX_thenY` y comentarios Given/When/Then.
- **Formatos con `Locale`:** el código de producción usa `String.format(Locale.US, ...)`, así que el separador
  decimal es siempre `.`. Los tests fijan `Locale.setDefault(Locale.GERMANY)` (que usa coma) y lo restauran en
  `@After`: es estado global de la JVM y, sin restaurarlo, deja el `Locale` cambiado a los demás tests.
- **Caracterización:** un test que fija un comportamiento que puede ser un defecto (por ejemplo,
  `Favorite.getPosterUrl()` sin póster devuelve `"N/A"`) lleva el comentario `// Caracterización:` y el caso se
  anota en Pendiente. Cuando se decida cambiarlo, ese es el test que se actualiza.
- **Código que el test no puede llamar:** si el método es `protected` o la clase es final (`ReleaseTree.isLoggable`),
  se prueba por la API pública (aquí, `Timber.w` y `Timber.e`). Las llamadas estáticas externas se simulan con
  `mockkStatic` y se liberan con `unmockkStatic` en `@After`.
- **Simular el fallo por la vía real:** con Apollo 4 los errores llegan en `ApolloResponse.exception` y no lanzados
  desde `execute()`. Un test que solo hace que `execute()` lance pasa aunque se borre el manejo de
  `response.exception`: se prueban las dos vías.
- **Clases del SDK de Android en JVM:** las de `android.jar` (por ejemplo, `SQLiteException`) lanzan `Stub!` en un
  test JVM plano. Ese test usa Robolectric con la misma `@Config` que los de Compose.

## Tests de UI Compose

- **Configuración de Robolectric:** `@Config(sdk = [34], application = Application::class)`.
  `sdk = 34` porque Robolectric 4.14.1 llega a la API 35 y el proyecto compila con 36.
  `application = Application::class` evita `MovieDbApplication`, cuyo `onCreate` llama a
  `FirebaseCrashlytics.getInstance()` y lanza `IllegalStateException` bajo Robolectric.
- **Pantalla alta** (`qualifiers = "w360dp-h1600dp"`): el `LazyColumn` compone todos los ítems, y
  `assertDoesNotExist()` es fiable.
- **`@GraphicsMode(NATIVE)`** cuando el test depende de medir texto (`hasVisualOverflow`, font scale).
  Con el modo LEGACY el texto no se mide de verdad. Es más lento: no se aplica a todas las clases.
- **Paging en pantallas:** `PagingData.from(lista, sourceLoadStates = ...)`. Sin `sourceLoadStates`,
  `LazyPagingItems` se queda en `refresh = Loading` y la lista nunca aparece.
- **`assertDoesNotExist()` siempre con su control positivo:** pasa tanto si el elemento está bien oculto como
  si el test nunca pudo encontrarlo.
- **Restauración de estado:** todo `rememberSaveable` se prueba con `StateRestorationTester` (recreación) y,
  en listas, saliendo y volviendo a entrar a la composición por scroll.
- **Tamaños y font scale:** `DeviceConfigurationOverride` (`ForcedSize`, `FontScale`). Son guardas de
  comportamiento; los solapamientos y recortes visuales requieren screenshot tests.

## Tests de navegación (instrumentados)

- `HiltAndroidRule` con `order = 0` y `createEmptyComposeRule()` con `order = 1`; la `Activity` se lanza a
  mano en `setUp`, después de configurar los repositorios.
- La espera de transiciones se hace con `waitUntil` sobre el texto esperado, no con `Thread.sleep`.
- Cada salto de navegación debe poder probarse sin depender del anterior: un helper que navega directo
  al destino evita que un fallo temprano tumbe todos los tests con un timeout.

## Verificación en rojo

Un test que nunca se ha visto fallar no demuestra nada. Antes de dar por bueno un test:

1. Ejecútalo en verde.
2. Rompe a propósito la línea de producción que protege.
3. Comprueba que falla con el mensaje esperado.
4. Revierte la mutación (`git diff app/src/main` debe quedar vacío antes de cada commit).

Notas de la práctica:

- Un mutante que no compila no cuenta como prueba: se sustituye por otro equivalente que sí compile.
- Si el texto mutado aparece varias veces, el reemplazo cambia todas las apariciones. Antes de ejecutar, cuenta
  cuántos tests deben fallar: si fallan menos, hay una aparición sin protección (así se descubrió que
  `Video.toEntity` no tenía test de `cachedAt`).
- Un mutante que sobrevive puede ser equivalente (no cambia nada observable). Se revisa y se descarta con una
  nota; no se fuerza un test.

## Cobertura

Línea base (22-nov-2026, rama `test/pyramid-foundation`, solo unit tests de `debug`, sin código generado ni
DI/GraphQL/debug): **53 % de instrucciones** (10.884 de 23.619 sin cubrir) y **40 % de ramas** (1.194 de 1.990
sin cubrir).

Última medición (29-nov-2026, rama `test/pyramid-unit-logic`, 449 tests): **59 % de instrucciones** (9.510 de
23.625 sin cubrir) y **45 % de ramas** (1.082 de 1.990 sin cubrir). Son 1.380 instrucciones y 112 ramas más
cubiertas que en la línea base. El denominador creció 6 instrucciones por el código de producción nuevo
(`getFormattedPopularity()` y los `Locale.US`). JaCoCo trunca los porcentajes: 14.115 / 23.625 = 59,7 % se
muestra como 59 %.

Esta medición excluye Apollo (`graphql`), los módulos de Hilt (`di`, `*_GeneratedInjector`) y
`core/debug`, así que **no es comparable con mediciones anteriores** (el denominador es otro).
Las futuras se comparan contra esta línea base.

CI (workflow de PR) ejecuta `jacocoTestReport` y publica el reporte como artefacto `jacoco-report`.

Cómo leer el reporte:

- **Por defecto solo incluye unit tests.** Si existe `app/build/outputs/code_coverage/**/coverage.ec`
  (lo genera `connectedDebugAndroidTest`), el reporte también suma lo que ejecutó esa corrida. Esa carpeta
  se sobrescribe en cada ejecución: el resultado depende de qué clases instrumentadas corrieron la última
  vez. Para la línea base, borra `app\build\outputs\code_coverage` antes de medir. Para una medición
  combinada, corre `connectedDebugAndroidTest` sin filtro de clase. En CI no existen estos datos, así que
  el número de CI es solo de unit tests.
- **El código generado queda fuera del total:** Apollo, módulos de Hilt, Room, Safe Args y ViewBinding.
  La lista está en `exclusiones` de `jacocoTestReport`.
- **En Compose, el porcentaje de ramas no es una meta útil.** Incluye código que genera el compilador
  (comprobaciones `$changed` y `$default`) y las funciones `@Preview`. Se revisan las líneas sin cubrir de
  cada clase, no el porcentaje del paquete.
- **Capas de lógica de Series ya altas:** `tv_series.presentation` 96 %, `data.repository` 96 %,
  `data.paging` 98 % y `domain.usecase` 100 %.
- **Capas de lógica pura:** `core.domain.model`, `core.data.local.mapper`, `movie_details.domain.model` y
  `favorites.domain.model` están al 100 % de instrucciones y ramas. Casi completas: `core.data.mapper` 95 % y
  83 %, `videos.domain.model` 97 % y 85 %, `core.data.util` 89 % y 98 %. `core.util` queda en 40 %: lo que falta
  son `loadUrl` y los helpers de `View`, que dependen de Android.
- **Restos que no son huecos** (revisados clase por clase en el reporte):
  - `SafeApiCall.kt` sale al 0 % porque la función es `inline`: el compilador copia su cuerpo en quien la llama y
    el original nunca se ejecuta, aunque su comportamiento esté probado.
  - Las ramas parciales de `AppError` y `Resource` están en los métodos que Kotlin genera para las `data class` y
    en los argumentos por defecto.
  - En `Video` queda sin cubrir la llave de cierre de `ThumbnailQuality` (un método generado del `enum`), y los
    `when` sobre `String` salen con ramas parciales aunque los tests recorren los 5 tipos y el `else`.
  - En `MovieMapper`, `x?.trim() ?: valor` siempre deja una rama sin cubrir, porque `trim()` nunca devuelve `null`.
  - En `ErrorMapper`, `throwable.message ?: ERROR_UNKNOWN` no llega nunca a la alternativa: `GraphQLDataException`
    exige un mensaje.
  - En `ReleaseTree`, la guardia `if (!isLoggable(...)) return` de `log()` es redundante: Timber ya filtra antes.
- **Si cambias las exclusiones,** borra `app\build\reports\jacoco` antes de regenerar: el reporte no limpia
  las carpetas de paquetes que dejaron de incluirse.

## Pendiente

- **Screenshot tests:** a la espera de subir AGP (hoy 8.6.0). El plugin actual de pruebas de capturas
  requiere AGP 9.5 o superior; la versión legacy está deprecada.
- **`MovieDetailsModule` en `NavigationTest`:** no se desinstala, así que el detalle de una película usa el
  repositorio real (red). Falta un fake de `MovieDetailsRepository` para que esos tests sean herméticos.
- **BOM de Compose:** el catálogo declara `2025.04.01` (Compose 1.8.0), pero Gradle resuelve Compose 1.10.0
  en `androidTest`. Revisar quién arrastra esa versión al migrar Kotlin, AGP y el BOM.
- **Tests de `Route` con Hilt** para las pantallas Compose de Series.
- **Código muerto detectado:** `Converters.kt` (registrado con `@TypeConverters` en `AppDatabase`, pero ninguna
  entidad lo usa y el código que genera Room no lo referencia) y `PopularMoviesQuery.Genre.toDomain()` en
  `ApolloMovieMapper` (sin usos). Se borran en una rama de limpieza, porque tocan `src/main`.
- **Decisiones sobre comportamientos fijados** (marcados con `// Caracterización:` en los tests):
  `Favorite.getPosterUrl()` devuelve `"N/A"` mientras `Movie` y `MovieDetails` devuelven `""`; un `posterPath`
  vacío (posible con Apollo, donde es `String!`) produce la URL base sin archivo; Apollo no recorta `posterPath`
  ni `backdropPath` y REST sí; `SocketTimeoutException` se muestra como "Sin conexión".
- **Lógica pura sin cubrir:** `TvSeriesMapper` (76 % de ramas).
- **`PopularMoviesRepositoryImpl` y Apollo:** Apollo 4 entrega los errores de red y HTTP en `response.exception`, y
  esa vía ya está probada (tres tests; si se borra `response.exception?.let { throw it }` fallan los tres). El
  paquete queda en 97 % y 77 % de ramas. Siguen sin probarse una respuesta con errores y datos a la vez, y una
  respuesta sin datos ni errores, que se trataría como lista vacía: se emitiría `Success` vacío y se llamaría a
  `replacePopularMovies` con una lista vacía.
- **Fuera de esta capa:** repositorios, use cases y ViewModels de genres, videos, movie_details y favorites
  (lógica con estado), y `AuthInterceptor` y `NetworkModule` (integración).