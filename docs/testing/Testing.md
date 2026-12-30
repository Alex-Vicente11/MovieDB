# Estrategia de testing

Guía de qué se prueba en cada nivel, cómo ejecutarlo y qué convenciones sigue el proyecto.
Los comandos están escritos para PowerShell (Windows); en Linux/macOS usa `./gradlew`.

## Qué se prueba y dónde

| Nivel | Carpeta | Herramientas | Qué cubre |
|---|---|---|---|
| Unitarios | `src/test` | JUnit4, MockK, Truth, Turbine, coroutines-test, `TestPager` | `PagingSource`, repositorios, ViewModels (con `MainDispatcherRule`), contrato con respuestas reales de TMDB (fixtures), funciones puras de presentación, lógica de modelos de dominio y mappers (formatos, fechas, conversiones DTO ↔ entidad ↔ dominio), `ErrorMapper`, `safeApiCall`, `saveToCache` y `ReleaseTree` |
| Integración de red | `src/test` | MockWebServer, OkHttp, Retrofit y Apollo reales | Lo que se envía a TMDB y al proxy de GraphQL (ruta, query, cabeceras, cuerpo), el paso del JSON al DTO y los fallos de red hasta el error que ve el usuario. Clases `*IntegrationTest` y `AuthInterceptorTest` |
| Integración de persistencia | `src/test` (Robolectric) | Room real en memoria; en los repositorios, también MockWebServer con Retrofit y Apollo reales | Consultas de los DAOs, el reemplazo atómico de Populares y lo que un repositorio lee de lo que guardó antes. Clases `*DaoTest` y `*RepositoryPersistenceTest` |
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

# Conteo de tests unitarios (629 el 30-dic-2026)
$t=0; Get-ChildItem app\build\test-results\testDebugUnitTest\*.xml | % { $t += [int]([xml](Get-Content $_.FullName -Raw -Encoding UTF8)).testsuite.tests }; $t

# Una sola clase
.\gradlew testDebugUnitTest --tests "*TvEpisodeItemTest*"

# Comprobar que compilan las dos variantes de tests (útil tras tocar testShared)
.\gradlew :app:compileDebugUnitTestKotlin :app:compileDebugAndroidTestKotlin

# Instrumentados (requieren emulador o dispositivo con las animaciones desactivadas)
.\gradlew connectedDebugAndroidTest

# Una clase instrumentada
.\gradlew connectedDebugAndroidTest "-Pandroid.testInstrumentationRunnerArguments.class=com.alexvicente.moviedb.navigation.TvSeriesNavigationTest"

# Cobertura de los unitarios (HTML en app/build/reports/jacoco/html), siempre después de clean
.\gradlew clean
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
- **Defecto → corrección en dos pasos:** primero un test `// Caracterización:` en su propio commit y después el
  arreglo, también en su propio commit (`fix(...)`), que invierte esos tests. Al aplicar el arreglo con los tests
  sin tocar deben fallar exactamente los de caracterización: así se comprueba que detectan el cambio. Un defecto ya
  corregido no va a Pendiente (por ejemplo, la validación de `SearchMoviesUseCase` sobre la query recortada, o la
  cancelación de la carga anterior en `MovieDetailsViewModel` y `VideosViewModel`).
- **Código que el test no puede llamar:** si el método es `protected` o la clase es final (`ReleaseTree.isLoggable`),
  se prueba por la API pública (aquí, `Timber.w` y `Timber.e`). Las llamadas estáticas externas se simulan con
  `mockkStatic` y se liberan con `unmockkStatic` en `@After`.
- **Simular el fallo por la vía real:** con Apollo 4 los errores llegan en `ApolloResponse.exception` y no lanzados
  desde `execute()`. Un test que solo hace que `execute()` lance pasa aunque se borre el manejo de
  `response.exception`: se prueban las dos vías.
- **Clases del SDK de Android en JVM:** las de `android.jar` (por ejemplo, `SQLiteException`) lanzan `Stub!` en un
  test JVM plano. Ese test usa Robolectric con la misma `@Config` que los de Compose.
- **JSON guardado en Room:** se escribe y se lee con un DTO propio de la capa de datos, con `@SerializedName` en cada
  campo (`CachedGenre` para `genres_json`), nunca con el modelo de dominio: sin la anotación, R8 renombra las claves y
  cada compilación guarda un formato distinto. Los campos son nullable y se validan tras parsear, porque Gson no
  respeta la nulabilidad de Kotlin; si falta alguno se lanza `JsonParseException` y la caché cuenta como ausente. Un
  test fija el JSON literal. El `Gson` del mapper usa un `setFieldNamingStrategy` que lanza: Gson solo lo consulta en los
  campos sin `@SerializedName`, así que olvidar una anotación hace fallar los tests JVM. No lo quites: ningún test falla
  si desaparece.

## Tests de ViewModel

- **Dispatcher:** `@get:Rule val mainDispatcherRule = MainDispatcherRule()` reemplaza `Dispatchers.Main` por un
  `StandardTestDispatcher`. Lo que lanza el ViewModel (incluido el `init`) no corre hasta `advanceUntilIdle()`, y
  `runTest` toma el scheduler de ese dispatcher.
- **Use cases reales, repositorio falso:** los use cases son clases finas y se instancian reales, así también se
  prueba su validación (id inválido, query corta). Los fakes se crean en cada `setUp`: no hace falta `reset()`.
- **Ver todas las transiciones de un `StateFlow`:** colectar con Turbine antes de provocarlas. Si se hace
  `advanceUntilIdle()` antes de observar, solo se ve el estado final. Igual con un `SharedFlow` sin replay
  (`errorEvent`): se colecta antes de provocar el error.
- **Flows que no terminan (Room):** `FakeFavoritesRepository` usa un `StateFlow` y `isFavoriteRepo(id)` se deriva de
  la lista. `FakeMovieDetailsRepository` y `FakeVideosRepository` crean un `MutableSharedFlow` por id, sin replay:
  hay que dejar que el ViewModel colecte (`advanceUntilIdle()`) antes de emitir. Para comprobar que se cancela un
  collector: `flowFor(id).subscriptionCount.value` y `activeIsFavoriteCollectors`.
- **Paging:** `FakeMoviesByGenreRepository` entrega `PagingData.from(lista, sourceLoadStates = ...)` en reposo; sin
  load states, `asSnapshot()` espera a que termine el refresh. `cachedIn(viewModelScope)` arranca de forma
  perezosa: el repositorio no se consulta hasta que alguien colecta `movies`, así que se colecta (`asSnapshot()` o
  Turbine) antes de cambiar de género o de comprobar que no se pidió nada.
- **Reintento:** que `retry()` pase a `Loading` de inmediato se comprueba por el estado, sin `advanceUntilIdle()`, y no
  contando llamadas: `loadJob` cancela la primera carga antes de que arranque, así que el conteo sale igual aunque falte.
- **Precondiciones:** un test no se apoya en lo que protege otro (por ejemplo, afirmar el género inicial dentro del
  test de `onGenreSelected`): si esa línea se rompe, caen dos tests por el mismo motivo.
- **Use cases:** `GetMovieDetailsUseCaseTest` y `GetMovieVideosUseCaseTest` prueban el contrato propio del use
  case: un id `<= 0` emite `ERROR_INVALID_ID` sin tocar el repositorio, el id llega intacto, `Loading` y `Error`
  pasan sin cambios y, en Videos, el filtro y el orden. No usan `MainDispatcherRule`. Los fakes registran el id
  al invocar el use case, no al colectar; para emitir se colecta con Turbine y se comprueba `subscriptionCount`
  antes (flujo sin replay). Los datos de los tests de orden hacen que solo un criterio explique el resultado.

## Tests de integración de red

- **Configuración real, otro host:** `MockRestServerRule` y `MockGraphQlServerRule` (en `testutil.rules`) parten del
  cliente, el Retrofit y el `ApolloClient` que crea `NetworkModule` y solo cambian el host con `newBuilder()`. Un
  Retrofit armado en el test pasaría aunque el de producción estuviera mal configurado.
- **Nunca el token real:** las reglas usan `AuthInterceptor("token-de-prueba")` y no `provideAuthInterceptor()`. El log
  ya oculta la cabecera `Authorization`, pero una aserción que falla imprime el valor recibido, y los XML de resultados
  se publican como artefacto del CI.
- **Lo que la regla reemplaza se prueba aparte:** la URL base de TMDB, la del proxy y los timeouts de 30 segundos
  (`NetworkModuleIntegrationTest` y `GraphQlRequestIntegrationTest`). El test de la URL del proxy corta la petición en
  un interceptor: ningún test sale a la red.
- **Peticiones:** rutas y nombres de parámetros van como literales, porque son el contrato con TMDB, y la query se
  compara completa.
- **Respuestas:** con un campo mal nombrado Gson no falla, deja `null`, `0` o `false`. Se comprueban todos los campos,
  salvo los que ya cubre un test de contrato, y ninguno usa esos valores, tampoco los booleanos.
- **Errores:** los de REST se prueban con `GenresRepositoryImpl`, el más simple de los repositorios REST que piden datos
  una sola vez: Géneros, Búsqueda, Detalle, Videos y los tres de Series, que pasan por `safeApiCall`. Todos usan el mismo
  Retrofit y el mismo `ErrorMapper`. Quedan fuera las listas de Paging, que no pasan por `ErrorMapper`, y Populares, que
  usa Apollo: sus errores están en `PopularMoviesRepositoryIntegrationTest`. `ErrorMapperTest` prueba cada rama; aquí se
  comprueba que la red produce esas excepciones.
- **Tiempos:** los timeouts se acortan con `client.newBuilder()`, nunca se esperan los reales. Con Turbine se pasa
  `timeout = 15.seconds`: los 3 segundos por defecto son pocos para una conexión real en un CI lento.
- **Servidor caído:** se simula con `server.shutdown()` antes de la llamada.
- **Logs:** cuando el log es la única señal de un fallo, se planta un `Timber.Tree` que recoge solo `WARN` y se retira en
  `@After`. Así el test falla también si el nivel baja a uno que `ReleaseTree` descarta.
- **El token solo va a TMDB:** `AuthInterceptor` añade sus cabeceras únicamente a `api.themoviedb.org`. El proxy usa su
  propio token y no lee el de la app. `MockRestServerRule` pasa al interceptor el host de MockWebServer; con el host por
  defecto, las peticiones de `MockGraphQlServerRule` salen sin token, como en producción.
- **El log de OkHttp:** en la JVM, `HttpLoggingInterceptor` escribe en el `Logger` de Java `okhttp3.OkHttpClient`; se lee
  con un `Handler`. El test comprueba que la cabecera aparece tapada, no solo que falta el token: con un log vacío
  también faltaría.
- **Sin cubrir:** el certificate pinning, porque MockWebServer responde por HTTP en `localhost`.

## Tests de integración de persistencia

- **Base de datos:** `InMemoryDatabaseRule` (en `testutil.rules`) crea el `AppDatabase` real en memoria y lo cierra al
  terminar. Necesita Robolectric, con la misma `@Config` que los tests de Compose. Los `*DaoTest` son anteriores a la regla
  y crean su base en `setUp`.
- **Solo lo que un DAO simulado no puede demostrar:** los `*RepositoryPersistenceTest` comprueban que lo guardado en una
  visita es lo que lee la siguiente, qué queda en la tabla y que los `Flow` observados cambian. Las ramas de cada repositorio
  siguen en su `*RepositoryImplTest`, con mocks.
- **Una respuesta de más en cola:** si la segunda visita no debe pedir la red, se deja en `MockWebServer` otra respuesta
  distinta. Si el repositorio la pide, el test falla al instante con ese dato y no por un timeout.
- **Contar las peticiones:** con la caché vencida se comprueba `server.requestCount`. Sin esa cuenta, el test pasaría aunque
  la caché no venciera nunca. Por eso el fallo de red se simula con un 500 y no con el servidor apagado.
- **Fallo a mitad de una transacción:** un *trigger* `BEFORE INSERT` con `RAISE(ABORT, ...)` hace fallar el insert cuando el
  borrado ya se ejecutó. Se comprueba el mensaje de la excepción, no su clase.
- **Filas que ningún DAO devuelve:** se leen con `db.query(...)`. No se añade a producción una consulta solo para un test.
- **Orden:** `getVideosByMovieId` no lleva `ORDER BY`, así que SQLite no lo garantiza y ningún test lo comprueba.
- **Los `Flow` de Room no terminan:** se cierran con `cancelAndIgnoreRemainingEvents()`. Un "No value produced" al agregar o
  quitar un favorito significa que Room dejó de avisar.
- **Sin cubrir:** las migraciones (`exportSchema = false` y sin `room-testing`) y la base en disco que crea `DatabaseModule`.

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

## Tests de Fragments (instrumentados)

- **Mensajes y teclado:** en Populares, con `targetSdk 36` la pantalla no se encoge al abrir el teclado (visto en Android 16)
  y un mensaje centrado queda tapado mientras se busca. El error y "Sin resultados" van arriba, y su test comprueba que
  terminan en la mitad superior de la pantalla. No se prueba con el teclado abierto porque depende de la configuración del
  emulador.
- **El CI solo los compila.** Si una rama cambia un Fragment, su clase instrumentada se ejecuta a mano antes de fusionar.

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
- Si una mutación rompe más tests de los previstos, revisa si un test depende de la precondición de otro y
  desacóplalo (así se encontró que `whenGenreIsSelected_currentGenreIdUpdates` asumía el género inicial).
- Un defecto conocido se corrige en dos commits: primero un test de caracterización que pasa con el código
  actual y documenta el comportamiento, y después el `fix`, que invierte esos tests. Antes de escribir el
  arreglo se aplica como mutación: deben fallar justo los tests de caracterización y ninguno más (así se hizo
  con `CancellationException` y con la caché ilegible).
- Con un `mockk` estricto (sin `relaxed`), una llamada sin stub lanza `MockKException`: el test falla si el
  repositorio usa el método, el id o el idioma equivocados. Los repositorios se prueban así.
- Una `CancellationException` dentro de un `flow` con `flowOn` llega a Turbine como `Event.Error` con la
  excepción original: se comprueba con `awaitError()` sin argumentos (el miembro de Turbine; con una lambda se
  usa la extensión del proyecto para `Resource`). En una función `suspend` se usa `runCatching`.
- Un mutante que sobrevive tampoco es siempre equivalente: puede cambiar algo que un test JVM no ve, como lo que hace R8.
  Antes de dejarlo para una prueba manual, busca cómo hacerlo fallar en JVM. Escribir `genres_json` con
  `gson.toJson(genres)` pasaba todos los tests; desde que el `Gson` del mapper exige `@SerializedName`, fallan 9.
- Los tests JVM no comprueban que R8 conserve las anotaciones. Al tocar el formato de `genres_json`: se instala
  con `installBenchmark`, se vacía la app con `adb shell pm clear com.alexvicente.moviedb` antes de abrirla, se abre un
  detalle, se activa el modo avión, se cierra con `adb shell am force-stop com.alexvicente.moviedb` y se vuelve a abrir
  el mismo detalle. Los géneros deben verse. Sin vaciarla, una caché anterior puede ocultar un fallo al guardar;
  `pm clear` borra también los favoritos.
- Varias mutaciones se pueden ejecutar juntas si cada una afecta a un test distinto (una ruta por endpoint, un campo por
  DTO). Se predicen los nombres de los tests que fallan, no solo cuántos: si no coinciden, se repiten por separado.
- Equivalentes encontrados hasta ahora (sobreviven a propósito):
  - `GenresViewModel.onGenreSelected`: el `if (_selectedGenreId.value != genreId)` es redundante, porque un
    `StateFlow` ignora un valor igual al actual.
  - `VideosViewModel`: los criterios `isOfficialTrailer()` y `official` del `sortedWith` no cambian el orden: un
    trailer oficial ya gana por los demás criterios, y `GetMovieVideosUseCase` ordena antes por `official` (el sort
    es estable).

## Cobertura

Línea base (22-nov-2026, rama `test/pyramid-foundation`, solo unit tests de `debug`, sin código generado ni
DI/GraphQL/debug): **53 % de instrucciones** (10.884 de 23.619 sin cubrir) y **40 % de ramas** (1.194 de 1.990
sin cubrir).

Medición del 29-nov-2026 (rama `test/pyramid-unit-logic`, 449 tests): **59 % de instrucciones** (9.510 de
23.625 sin cubrir) y **45 % de ramas** (1.082 de 1.990 sin cubrir). Son 1.380 instrucciones y 112 ramas más
cubiertas que en la línea base. El denominador creció 6 instrucciones por el código de producción nuevo
(`getFormattedPopularity()` y los `Locale.US`). JaCoCo trunca los porcentajes: 14.115 / 23.625 = 59,7 % se
muestra como 59 %.

Medición del 5-dic-2026 (rama `test/pyramid-unit-viewmodels`, 492 tests): **62 % de instrucciones** (8.907 de
23.672 sin cubrir) y **46 % de ramas** (1.061 de 1.998 sin cubrir). Son 650 instrucciones y 29 ramas más cubiertas
que el 29-nov (14.765 y 937 cubiertas; entonces 14.115 y 908) y 2.030 instrucciones y 141 ramas más que la línea
base. El denominador creció 47 instrucciones y 8 ramas por el código de producción nuevo de la rama (`retry()`, la
cancelación de la carga anterior, la validación sobre la query recortada y el cableado del botón de
`GenresFragment`). JaCoCo trunca: 937 / 1.998 = 46,9 % se muestra como 46 %.

Medición del 11-dic-2026 (rama `test/pyramid-unit-viewmodels-followup`, 509 tests): **62 % de instrucciones**
(8.907 de 23.672 sin cubrir) y **46 % de ramas** (1.061 de 1.998 sin cubrir), las mismas cifras que el 5-dic. La
rama solo cambió comentarios de producción y los 17 tests nuevos (use cases de Detalle y Videos, y una
caracterización de Populares) no mueven el reporte. Su aporte es de verificación: cada test se vio fallar con
una mutación dirigida a su propósito. El 100 % de JaCoCo en `GetMovieVideosUseCase` no incluía el cuerpo de
`map`; su verificación es por mutación.

Medición del 18-dic-2026 (rama `test/pyramid-unit-repositories`, 540 tests): **64 % de instrucciones** (8.465
de 23.705 sin cubrir) y **47 % de ramas** (1.057 de 2.002 sin cubrir). Son 475 instrucciones y 8 ramas más
cubiertas que el 11-dic (15.240 y 945 cubiertas; entonces 14.765 y 937). De esas instrucciones, 405 son los
repositorios de Favoritos, Videos y Géneros, que pasan del 0 % al 100 %; el resto no se desglosó. El
denominador creció 33 instrucciones y 4 ramas por el código de producción nuevo de la rama (el `catch` que
relanza `CancellationException` en cuatro repositorios y la lectura segura de la caché de
`MovieDetailsRepositoryImpl`). JaCoCo trunca: 15.240 / 23.705 = 64,3 % se muestra como 64 %, y 945 / 2.002 =
47,2 % como 47 %.

Medición del 23-dic-2026 (rama `refactor/cleanup-dead-code`, 540 tests): **64 % de instrucciones** (8.337 de
23.577 sin cubrir) y **47 % de ramas** (1.037 de 1.982 sin cubrir). Lo cubierto no cambia (15.240 y 945): la rama
borró 128 instrucciones y 20 ramas de código muerto que ningún test ejecutaba (`Converters`, `Genre.toDomain()` de
`ApolloMovieMapper` y `PopularMoviesApi`). No es una mejora de los tests: solo baja el denominador. JaCoCo trunca:
15.240 / 23.577 = 64,6 % se muestra como 64 %, y 945 / 1.982 = 47,7 % como 47 %.

Medición del 24-dic-2026 (rama `fix/genres-json-cache`, 546 tests): **64 % de instrucciones** (8.337 de 23.744 sin
cubrir) y **47 % de ramas** (1.037 de 1.990 sin cubrir). Lo que queda sin cubrir no cambia: las 167 instrucciones y 8
ramas nuevas de producción (`CachedGenre` y su validación) están cubiertas (15.407 y 953; antes 15.240 y 945). JaCoCo
trunca: 15.407 / 23.744 = 64,9 % se muestra como 64 %, y 953 / 1.990 = 47,9 % como 47 %.

Medición del 24-dic-2026 (rama `refactor/genres-json-guard`, 546 tests): **64 % de instrucciones** (8.345 de 23.755
sin cubrir) y **47 % de ramas** (1.037 de 1.990 sin cubrir). Son 11 instrucciones nuevas y 8 quedan sin cubrir: el
bloque que lanza si falta un `@SerializedName` (ver Restos). JaCoCo trunca: 15.410 / 23.755 = 64,9 % se muestra como
64 %.

Medición del 26-dic-2026 (rama `test/pyramid-integration-network`, 584 tests): **65 % de instrucciones** (8.117 de
23.755 sin cubrir) y **48 % de ramas** (1.033 de 1.990 sin cubrir). Son 228 instrucciones y 4 ramas más cubiertas que el
24-dic (15.638 y 957; antes 15.410 y 953), y 135 de esas instrucciones son de `core.data.network`, que estaba al 0 %. El
denominador no cambia: la rama solo añade tests. JaCoCo trunca: 15.638 / 23.755 = 65,8 % se muestra como 65 %.

Medición del 27-dic-2026 (rama `fix/popular-empty-response`, 587 tests): **65 % de instrucciones** (8.115 de 23.785
sin cubrir) y **48 % de ramas** (1.032 de 1.992 sin cubrir). Son 32 instrucciones y 3 ramas más cubiertas que el 26-dic
(15.670 y 960; antes 15.638 y 957). El denominador crece 30 instrucciones y 2 ramas por el código de producción nuevo, y
lo que queda sin cubrir baja en 2 y 1 porque desapareció la alternativa inalcanzable de `ErrorMapper`. JaCoCo trunca:
15.670 / 23.785 = 65,9 % se muestra como 65 %.

Medición del 27-dic-2026 (rama `fix/repository-error-handling`, 595 tests): **65 % de instrucciones** (8.115 de
23.866 sin cubrir) y **48 % de ramas** (1.032 de 1.992 sin cubrir). Lo que queda sin cubrir no cambia: las 81
instrucciones nuevas de producción (`saveToCache` y el `catch` que relanza la cancelación en la búsqueda) están cubiertas
(15.751; antes 15.670). JaCoCo trunca: 15.751 / 23.866 = 65,99 % se muestra como 65 %.

Medición del 27-dic-2026 (rama `fix/network-hardening`, 599 tests): **66 % de instrucciones** (8.118 de 23.899 sin
cubrir) y **48 % de ramas** (1.032 de 1.994 sin cubrir). Son 33 instrucciones y 2 ramas nuevas de producción (el filtro
por host y `redactHeader`), y solo 3 instrucciones quedan sin cubrir: `provideAuthInterceptor()` creció al usar un
parámetro por defecto (ver Restos). JaCoCo trunca: 15.781 / 23.899 = 66,03 % se muestra como 66 %.

Medición del 27-dic-2026 (rama `fix/popular-query`, 600 tests): las mismas cifras. La rama cambia el esquema y la
consulta de Apollo, y el reporte excluye las clases que genera.

Medición del 28-dic-2026 (rama `feat/popular-retry`, 606 tests): **65 % de instrucciones** (8.128 de 23.901 sin cubrir)
y **48 % de ramas** (1.032 de 1.994 sin cubrir). El porcentaje baja sin perder tests: `MainViewModel` sigue al 100 % (198
instrucciones y 14 ramas) y tiene 8 instrucciones menos, porque Populares y la búsqueda comparten ahora `load()`; el botón de
`PopularMoviesFragment` añade 10 sin cubrir, que solo ejecutan los tests instrumentados. JaCoCo trunca: 15.773 / 23.901 =
65,99 % se muestra como 65 %.

Medición del 29-dic-2026 (rama `fix/spanish-ui-texts`, 607 tests): **66 % de instrucciones** (8.128 de 23.943 sin
cubrir) y **48 % de ramas** (1.030 de 1.994 sin cubrir). Las 42 instrucciones nuevas están cubiertas, y desaparecen las 2
ramas inalcanzables de la sinopsis en `MovieMapper` al cambiar `?.trim() ?:` por `orEmpty().trim().ifBlank { }`. JaCoCo
trunca: 15.815 / 23.943 = 66,05 % se muestra como 66 %.

Última medición (30-dic-2026, rama `test/pyramid-integration-persistence`, 629 tests): las mismas cifras, **66 % de
instrucciones** (8.128 de 23.943 sin cubrir) y **48 % de ramas** (1.030 de 1.994 sin cubrir). Los 25 tests nuevos recorren código
que los mocks ya ejecutaban y las clases que genera Room están excluidas: su aporte se demuestra con 33 mutaciones, todas
detectadas. `refactor/unused-dao-methods` (604 tests) tampoco movió el reporte, porque los métodos que borró eran abstractos.

Las mediciones de esta sección excluyen Apollo (`graphql`), los módulos de Hilt (`di`, `*_GeneratedInjector`) y
`core/debug`, así que **no son comparables con mediciones previas a la línea base** (el denominador es otro).
Las futuras se comparan contra esta línea base.

CI (workflow de PR) ejecuta `jacocoTestReport` y publica el reporte como artefacto `jacoco-report`.

Cómo leer el reporte:

- **Mide siempre después de `.\gradlew clean`.** El 29-dic-2026, sin `clean`, el reporte dio 24.097 instrucciones y 2.044
  ramas en vez de 23.943 y 1.994, con las mismas 267 clases. Toda la diferencia estaba en cuatro archivos Compose de Series
  (`TvSeriesScreen`, `TvSeriesDetailsScreen`, `TvSeasonScreen` y `CastSection`), que la rama no tocaba: la compilación
  incremental les había dado otro bytecode. El CI compila desde cero y da la cifra correcta.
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
- **Capas de ViewModel y use case (rama `test/pyramid-unit-viewmodels`):** los use cases de `search`, `genres`,
  `favorites`, `videos`, `movie_details` y `popular_movies` salen al 100 % (sin el cuerpo de `map`, ver la
  medición del 11-dic). `popular_movies.presentation.main`
  100 % y 100 % de ramas, `movie_details.presentation.details` 95 % y 100 %, `videos.presentation.videos` 98 % y
  100 %. En `favorites.presentation` (48 % y 75 %) y `genres.presentation` (21 % y 34 %) el porcentaje del paquete
  lo arrastran `FavoritesFragment` y `GenresFragment` (0 %): `FavoritesViewModel` está al 100 % de instrucciones y
  ramas, y de `GenresViewModel` solo queda sin cubrir la rama `Resource.Loading` de `loadGenres` (y la rama parcial
  de `Resource.Error` que se deriva de ella, ver Restos).
- **Capas de lógica pura:** `core.domain.model`, `movie_details.domain.model` y `favorites.domain.model` están al
  100 % de instrucciones y ramas. Casi completas: `core.data.local.mapper` 98 % y 100 %, `core.data.mapper` 99 % y
  90 % (medido en `fix/spanish-ui-texts`; 83 % antes), `videos.domain.model` 97 % y 85 %, `core.data.util` 90 % y 100 % (medido en
  `fix/repository-error-handling`; 89 % y 98 % en `test/pyramid-integration-network`). `core.util` queda en 40 %: lo que
  falta son `loadUrl` y los helpers de `View`, que dependen de Android.
- **Capas de repositorio (rama `test/pyramid-unit-repositories`):** `favorites.data.repository`,
  `genres.data.repository`, `videos.data.repository` y `movie_details.data.repository` al 100 % de instrucciones
  (y al 100 % de ramas en `videos` y `movie_details`, que son las que tienen ramas); `popular_movies.data.repository`
  99 % y 87 % (medido en `fix/popular-empty-response`; 97 % y 77 % antes de los tests de integración de red y 99 % y
  86 % después) y `tv_series.data.repository` 96 % y 50 %.
  `favorites`, `genres` y `videos` subieron del 0 %. Un 100 % de JaCoCo no demuestra que el código se ejecute: estos
  repositorios se verifican con mutaciones.
- **Capa de red (rama `test/pyramid-integration-network`):** `core.data.network` 93 % y 50 %
  (medido en `fix/network-hardening`; 95 % y 50 % al cerrar esta rama). Baja porque `provideAuthInterceptor()`, sin cubrir
  a propósito, ocupa 3 instrucciones más. `core.data.network.interceptor` y todos los paquetes `data.remote.api` están al
  100 % de instrucciones.
- **Restos que no son huecos** (revisados clase por clase en el reporte):
  - `SafeApiCall.kt` sale al 0 % porque la función es `inline`: el compilador copia su cuerpo en quien la llama y
    el original nunca se ejecuta, aunque su comportamiento esté probado.
  - Las ramas parciales de `AppError` y `Resource` están en los métodos que Kotlin genera para las `data class` y
    en los argumentos por defecto.
  - En `Video` queda sin cubrir la llave de cierre de `ThumbnailQuality` (un método generado del `enum`), y los
    `when` sobre `String` salen con ramas parciales aunque los tests recorren los 5 tipos y el `else`.
  - En `MovieMapper`, `releaseDate?.trim() ?: ""` siempre deja una rama sin cubrir, porque `trim()` nunca devuelve `null`.
  - En `MovieEntityMapper`, el lambda de `setFieldNamingStrategy` solo se ejecuta si falta un `@SerializedName`: ningún
    test en verde pasa por él. Se verifica por mutación.
  - En `ReleaseTree`, la guardia `if (!isLoggable(...)) return` de `log()` es redundante: Timber ya filtra antes.
  - En las `data class` de estado (`GenresUiState.Error`/`Success`, `MovieDetailsUiState.Error`/`Success`,
    `VideosUiState.Error`) quedan al 76 % los métodos que Kotlin genera (`copy`, `equals`...), y los lambdas de
    coroutines de los ViewModels (`...new Function2() {...}`) quedan entre 84 % y 88 %: son clases generadas.
  - En `GenresViewModel.loadGenres`, la rama `Resource.Loading` deja el estado en `Loading`, que ya es el inicial:
    no tiene test porque ningún test podría distinguirla (por el mismo motivo, la comprobación de `Resource.Error`
    queda con una rama parcial).
  - En `PopularMoviesRepositoryImpl`, el respaldo `?: "Error GraphQL desconocido"` es inalcanzable: `hasErrors()`
    implica al menos un error y en Apollo 4.2.0 `Error.message` no es nulo. El `?:` se queda porque hace falta para
    compilar.
  - En la misma clase, `isCacheValid && cachedMovies.isNotEmpty()` queda con una rama parcial: una caché vigente sin
    películas es un caso defensivo. La fecha es un `MAX` sobre las mismas filas populares, así que solo se da si la
    tabla cambia entre las dos lecturas.
  - En `NetworkModule` quedan sin cubrir `provideAuthInterceptor()`, que lleva el token real (ver Tests de integración de
    red), y `Level.NONE`, que solo se elige fuera de `debug`: los unit tests corren siempre con `debug`.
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
- **Código sin usos en producción:** a `List<PopularMovie>.toDomain()` de `ApolloMovieMapper` solo lo llaman dos tests
  (el repositorio usa `map`). Quitarlo cambia esos tests.
- **Decisiones sobre comportamientos fijados** (marcados con `// Caracterización:` en los tests):
  `Favorite.getPosterUrl()` devuelve `"N/A"` mientras `Movie` y `MovieDetails` devuelven `""`; un `posterPath`
  vacío (`""` en vez de `null`) produce la URL base sin archivo; Apollo no recorta `posterPath`
  ni `backdropPath` y REST sí; `SocketTimeoutException` se muestra como "Sin conexión", igual
  que una respuesta 200 con HTML (el portal de una red Wi-Fi, un proxy); con una lista de géneros
  vacía, `GenresViewModel` emite `Success(emptyList())` y no selecciona ningún género; `onGenreSelected()` fija el
  género aunque la carga haya fallado y no haya selección previa; `observeIsFavorite()` no reinicia
  `isFavoriteState` al cambiar de película, así que conserva el valor de la anterior hasta la primera emisión (con
  Room esa ventana es real: un `toggleFavorite()` dentro de ella decidiría con el valor equivocado);
  `MainViewModel.getPopularMovies()` con una lista vacía emite `Success(vacío)` y no `Empty` (hoy solo la
  búsqueda emite `Empty`; el repositorio ya no entrega listas vacías, así que solo ocurre en el test).
- **Lógica pura sin cubrir:** `TvSeriesMapper` (76 % de ramas).
- **Errores GraphQL en Crashlytics:** `PopularMoviesRepositoryImpl` los registra con `Timber.w`, y `ReleaseTree` los pasa
  a `log()`, que solo se envía junto con un crash o una excepción registrada. Un fallo del proxy sin crash no aparece en el
  panel. Una respuesta sin películas y sin errores tampoco se registra: con caché no deja rastro.
- **Detalle sin caché ni red:** queda un esqueleto vacío y el error solo aparece en un Toast. Se revisa en la rama de UI.
- **`VideosRepositoryImpl` sin TTL:** la caché de videos nunca se refresca (se caracteriza con un test). Un TTL de
  30 minutos como el de Detalle es una decisión de producto; el campo `cachedAt` ya existe.
- **Fallo al leer la caché:** ninguno de los cuatro repositorios protege la lectura de Room. En Populares, Detalle y Videos
  está fuera del `try`; en Favoritos el `Flow` no lleva `catch`. La excepción llega al colector y no se intenta la red
  (caracterizado con 6 tests, uno por lectura). Ningún ViewModel usa `catch`, así que la app se cerraría (sin verificar). Se
  corrige en `fix/cache-read-failure`; falta decidir qué muestra Favoritos, que no tiene otra fuente. Guardar ya no tiene este
  problema: pasa por `saveToCache`.
- **Lista vacía en `VideosRepositoryImpl`:** si la API no devuelve videos se emite `Success` vacío. Como no se guarda
  ninguna fila, la caché sigue vacía y cada visita vuelve a consultar la red (caracterizado con mocks y con Room real).
- **`PagingConfig` de `MoviesByGenreRepositoryImpl`:** `asSnapshot` no distingue sus valores. Con
  `prefetchDistance = 6`, `pageSize = 1` o `enablePlaceholders = true` los tests siguen en verde; solo
  `prefetchDistance = 0` sin placeholders falla, porque Paging rechaza esa combinación.
- **Fuera de esta capa:** los Fragments y adapters XML (0 % en unit tests; los cubren los instrumentados).
- **Indicador de carga de Populares:** sigue centrado, así que el teclado debería taparlo durante una búsqueda (sin comprobar).
  Se revisa en la rama de UI, junto con los insets.
- **`GenresFragment`:** el botón "Reintentar" recarga los géneros si fallaron (`GenresViewModel.retry()`) y, si no,
  reintenta las películas. Solo está verificado a mano; falta un test instrumentado.