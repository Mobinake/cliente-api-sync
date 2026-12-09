# Cliente API Sync — MedVet

Cliente **Android nativo** (Kotlin + Jetpack Compose) para registrar **notas de atención de pacientes** en una clínica veterinaria. El proyecto es el tercero del laboratorio `apps-android` y su objetivo es ejercitar una arquitectura **offline-first** real: la app es útil sin red y sincroniza contra un backend **FastAPI** local cuando la conexión vuelve.

Qué hace la app hoy:

- **Login con token cifrado.** El servidor devuelve un token; la app lo cifra con una clave del **Android Keystore** (`AES/GCM/NoPadding`) y guarda el resultado en **Preferences DataStore**. El texto plano del token nunca se persiste.
- **Listado offline-first con Room.** **Room es la única fuente de verdad** para la UI: la lista se observa como `Flow` desde la base local y se refresca contra `GET /notas` con un *upsert* que **preserva las notas locales pendientes** (no las pisa con la versión del servidor).
- **Alta y edición offline con cola en WorkManager.** Crear o editar una nota escribe primero en Room con estado `PENDING` y encola un `SyncNotasWorker` único (restricción `NetworkType.CONNECTED`, backoff exponencial) que sube los pendientes en segundo plano.
- **Sesión reactiva.** Un `401` en cualquier petición autenticada limpia el token y devuelve al login sin intervención manual.

El dominio es deliberadamente mínimo: una nota tiene `paciente`, `contenido`, `fechaAtencion` y `estado` (`ABIERTA` / `CERRADA`). No hay historia clínica, turnos ni stock: es un cliente de sincronización, no un sistema de gestión veterinaria.

---

## Arquitectura

```mermaid
flowchart TD
    UI["UI Compose<br/>LoginScreen · NotasListScreen · NotaFormScreen"]
    VM["ViewModels<br/>Login · NotasList · NotaForm"]
    REPO["Repositorios<br/>AuthRepository · OfflineFirstNotasRepository (SSOT)"]
    ROOM[("Room<br/>cliente_api_sync.db · NotaDao")]
    HTTP["NotasApi<br/>Retrofit + OkHttp (BaseUrl · Auth)"]
    SES["SessionStore<br/>KeystoreTokenCipher + DataStore"]
    UNAUTH["UnauthorizedInterceptor<br/>401 → clearSession()"]
    SCHED["SyncScheduler"]
    WORKER["SyncNotasWorker<br/>WorkManager @HiltWorker"]
    SYNCER["NotasSyncer<br/>cola de pendientes"]
    SERVER["FastAPI local<br/>/auth · /notas"]

    UI --> VM
    VM --> REPO
    VM --> SES
    REPO --> ROOM
    REPO --> HTTP
    REPO --> SCHED
    SCHED --> WORKER
    WORKER --> SYNCER
    SYNCER --> ROOM
    SYNCER --> HTTP
    HTTP --> SERVER
    HTTP --> UNAUTH
    UNAUTH -->|"limpia token y usuario"| SES
    SES -->|"token cifrado"| HTTP
```

Notas del diagrama:

- **Room es el SSOT.** Ni la lista ni el formulario leen del servidor: leen de Room. `refresh()` solo actualiza Room.
- **Los interceptores OkHttp son la capa de sesión en red.** `BaseUrlInterceptor` reescribe el host de cada request con la URL configurada en DataStore (Retrofit se construye con un placeholder `http://localhost/`), `AuthInterceptor` agrega `Authorization: Bearer <token>` y `UnauthorizedInterceptor` detecta `401` sobre peticiones autenticadas y ejecuta `sessionStore.clearSession()`.
- **La cola de sync no depende de la UI.** `SyncNotasWorker` es un `@HiltWorker` que delega en `NotasSyncer`; el worker solo traduce `SyncOutcome` a `Result.success()` / `Result.retry()`.

---

## Stack técnico

Versiones tomadas de `gradle/libs.versions.toml`:

| Componente | Versión | Uso en el proyecto |
|---|---|---|
| Android Gradle Plugin (`agp`) | `9.5.3` | Build, `buildTypes`, KSP, R8 |
| Kotlin | `2.2.10` | Lenguaje y plugin de Compose |
| KSP | `2.3.7` | Procesamiento de Hilt y Room |
| Hilt (`hilt`) | `2.60.1` | Inyección de dependencias |
| AndroidX Hilt (`androidxHilt`) | `1.4.0` | `@HiltViewModel`, `@HiltWorker`, `hilt-work` |
| Room (`room`) | `2.8.5` | Base local `cliente_api_sync.db`, esquema versionado |
| WorkManager (`work`) | `2.11.0` | Cola de sincronización en segundo plano |
| Compose BOM (`composeBom`) | `2026.02.01` | Material 3, UI, tooling y tests de Compose |
| Lifecycle (`lifecycle`) | `2.11.1` | `ViewModel` y `collectAsStateWithLifecycle` |
| Navigation Compose (`navigationCompose`) | `2.10.2` | Navegación entre login, lista y formulario |
| DataStore Preferences (`datastorePreferences`) | `1.3.0` | Token cifrado, usuario y URL base |
| Retrofit (`retrofit`) | `3.0.0` | Cliente HTTP tipado |
| OkHttp (`okhttp`) | `5.3.2` | Transporte e interceptores (BOM + MockWebServer en tests) |
| kotlinx.serialization (`kotlinxSerialization`) | `1.9.0` | DTOs JSON y converter de Retrofit |
| kotlinx-coroutines-test (`kotlinxCoroutinesTest`) | `1.11.0` | Tests de `Flow`/`suspend` |
| Turbine (`turbine`) | `1.2.1` | Aserciones sobre `Flow` en tests |

Configuración del módulo `app`: `namespace`/`applicationId` `com.tufdora.clienteapisync`, `minSdk 28`, `targetSdk 37`, `compileSdk 37`, Java 17.

---

## Estructura del repositorio

```text
cliente-api-sync/
├── app/                              # Módulo Android
│   ├── build.gradle.kts              # Build types, firma, R8
│   ├── schemas/                      # Esquema exportado de Room
│   └── src/
│       ├── main/
│       │   ├── java/com/tufdora/clienteapisync/
│       │   │   ├── data/auth/        # AuthRepository (login/logout)
│       │   │   ├── data/local/       # NotaEntity, NotaDao, NotasDatabase
│       │   │   ├── data/network/     # NotasApi, DTOs, interceptores, safeApiCall
│       │   │   ├── data/notas/       # OfflineFirstNotasRepository (SSOT)
│       │   │   ├── data/session/     # SessionStore, KeystoreTokenCipher, DataStore
│       │   │   ├── data/sync/        # NotasSyncer, SyncNotasWorker, SyncScheduler
│       │   │   ├── di/               # Módulos Hilt (red, base, sesión, sync)
│       │   │   └── ui/               # AppRoot, pantallas y ViewModels
│       │   ├── keepRules/rules.keep  # Reglas R8 del proyecto
│       │   └── res/                  # Recursos de la variante base
│       ├── debug/res/xml/            # HTTP claro permitido (solo debug)
│       ├── release/res/xml/          # HTTPS estricto (producción)
│       ├── lanRelease/res/xml/       # HTTP claro para probar R8 contra el server local
│       ├── test/                     # 61 tests JVM
│       └── androidTest/              # Test instrumentado del cifrado de Keystore
├── gradle/libs.versions.toml         # Catálogo de versiones
├── keystore.properties.example       # Plantilla de firma (sin secretos)
└── server/                           # Backend FastAPI + SQLite
```

---

## Servidor FastAPI (`server/`)

API mínima en **FastAPI + SQLite** (`sqlite3` de la stdlib) con autenticación por token opaco, pensada solo para desarrollo y pruebas locales.

### Puesta en marcha

```bash
cd server
python3 -m venv .venv
.venv/bin/pip install -r requirements-dev.txt
.venv/bin/uvicorn app.main:app --host 0.0.0.0 --port 8000
```

- `requirements.txt` declara rangos de versión para `fastapi` y `uvicorn`; `requirements-dev.txt` agrega `pytest` y `httpx` (necesario para los tests con `TestClient`).
- Verificación rápida: `curl http://127.0.0.1:8000/health`.
- **Usuario seed:** `demo` / `demo1234` (se crea solo al inicializar la base).
- **Base local:** `server/data/notas.db`, configurable con `NOTAS_DB_PATH`.
- **TTL del token:** `86400` segundos por defecto, configurable con `TOKEN_TTL_SECONDS`.
- Endpoints: `GET /health`, `POST /auth/login`, `GET /auth/me`, `POST /auth/logout`, `GET /notas`, `POST /notas`, `PATCH /notas/{id}`.

### Administración por CLI

```bash
cd server
.venv/bin/python -m app.cli seed-notas --username demo
.venv/bin/python -m app.cli revoke-tokens
.venv/bin/python -m app.cli create-user <usuario> <contraseña>
```

- `seed-notas --username demo` inserta 3 notas veterinarias de ejemplo con UUIDs fijos. Es idempotente (`INSERT OR IGNORE`): repetirlo no duplica ni sobrescribe.
- `revoke-tokens` marca todos los tokens activos como revocados e informa cuántos cambió. Es la forma de forzar la expiración de sesión sin esperar el TTL.
- `create-user <usuario> <contraseña>` inserta un usuario nuevo con contraseña hasheada. `seed-notas` aborta con un mensaje claro si el usuario indicado no existe, así que conviene crearlo antes.

### Tests del servidor

```bash
cd server
.venv/bin/pytest -q
```

---

## Conectar la app al servidor

La URL se ingresa en la pantalla de login y se valida/normaliza con `BaseUrlNormalizer` (exige esquema `http`/`https`, rechaza query y fragment, agrega `/` final). Cada build type trae un valor por defecto para `DEFAULT_BASE_URL`.

| Escenario | URL a ingresar | Requisito |
|---|---|---|
| Emulador Android | `http://10.0.2.2:8000/` | `10.0.2.2` es el alias del host desde el emulador |
| Teléfono físico por USB | `http://127.0.0.1:8000/` | Ejecutar antes `adb reverse tcp:8000 tcp:8000` |
| Teléfono físico por Wi-Fi (LAN) | `http://<IP-LOCAL-PC>:8000/` | Teléfono y PC en la misma red; el server escucha en `0.0.0.0` |

`adb reverse` redirige el puerto del dispositivo al de la PC, así que la app puede hablar con `127.0.0.1` aunque el servidor esté en otra máquina:

```bash
adb reverse tcp:8000 tcp:8000
```

HTTP claro solo está permitido en `debug` y `lanRelease` (cada variante trae su `network_security_config.xml`). La variante `release` exige HTTPS.

---

## Firma del build de release

La firma se lee de `keystore.properties` en la raíz del proyecto Android, que **no se versiona**. La plantilla sí:

```bash
cp keystore.properties.example keystore.properties
```

Generar un keystore local de prueba (no usar el de producción):

```bash
keytool -genkeypair -v \
  -keystore release.jks \
  -alias clienteapisync \
  -keyalg RSA -keysize 2048 -validity 10000
```

Y completar `keystore.properties`:

```properties
storeFile=/ruta/absoluta/a/release.jks
storePassword=<contraseña-del-store>
keyAlias=clienteapisync
keyPassword=<contraseña-de-la-clave>
```

`storeFile` acepta ruta absoluta (como en la plantilla) o relativa a la raíz del proyecto Android. `keystore.properties`, `*.jks` y `*.keystore` están en `.gitignore`: **nunca** se commitean.

Si `keystore.properties` no existe, `app/build.gradle.kts` no crea la `signingConfig` de release. Consecuencias:

- `debug` y los tests JVM (`testDebugUnitTest`) compilan y corren igual.
- `assembleRelease` / `assembleLanRelease` **fallan de forma explícita**: la tarea `checkReleaseSigning` corta el build con un mensaje que pide copiar `keystore.properties.example` y completar las credenciales. No se genera un APK sin firmar.

---

## Comandos Gradle

Todas las tareas usan el JBR que trae Android Studio:

```bash
export JAVA_HOME=/home/tufdora/Descargas/android-studio/jbr

./gradlew :app:assembleDebug                 # APK debug instalable
./gradlew :app:testDebugUnitTest             # 61 tests JVM
./gradlew :app:compileDebugAndroidTestKotlin # compila el test instrumentado
./gradlew :app:assembleRelease               # APK release firmado + R8
./gradlew :app:assembleLanRelease            # APK para probar R8 contra el server local
```

Verificación completa de CI local:

```bash
JAVA_HOME=/home/tufdora/Descargas/android-studio/jbr \
  ./gradlew :app:assembleDebug :app:testDebugUnitTest :app:compileDebugAndroidTestKotlin
```

### `release` vs `lanRelease`

| | `release` | `lanRelease` |
|---|---|---|
| Origen | Build type base | `initWith(release)` + `matchingFallbacks += "release"` |
| R8 | `isMinifyEnabled = true` + `isShrinkResources = true` con `app/src/main/keepRules/rules.keep` | Idéntico a `release` |
| Tráfico HTTP | HTTPS estricto (`cleartextTrafficPermitted="false"`) | HTTP claro permitido hacia el servidor local |
| `DEFAULT_BASE_URL` | `https://api.example.com/` (placeholder de producción) | `http://10.0.2.2:8000/` |
| `applicationId` | `com.tufdora.clienteapisync` | `com.tufdora.clienteapisync.lanrelease` |
| `versionName` | `1.0` | `1.0-lanrelease` |

`lanRelease` existe para ejecutar el mismo código minificado de producción contra FastAPI en HTTP, sin necesidad de TLS. Al tener `applicationId` distinto, se instala junto a `debug` sin colisión.

---

## Alta y edición offline

Crear o editar una nota escribe primero en Room con `syncStatus = PENDING` y encola un `SyncNotasWorker` único (`notas_sync`, restricción `NetworkType.CONNECTED`, backoff exponencial):

- Sin `remoteUpdatedAt` la nota se crea con `POST /notas` (el id es el UUID local, así que reintentar no duplica).
- Con `remoteUpdatedAt` se actualiza con `PATCH /notas/{id}`.
- Un `401` corta el lote y limpia la sesión; un error permanente (`400`, `403`, `404`, `409`, `422`) marca la nota como `FAILED` con el mensaje del servidor y sigue con el resto; un error transitorio (`IOException`, `408`, `429`, `5xx`) devuelve `retry` y deja la nota en `PENDING`.

El sync se dispara al completar el login, al abrir la lista con notas pendientes y al guardar, editar o reintentar una nota.

---

## Tests

**61 tests JVM en 9 suites**, todos con JUnit 4 + `kotlinx-coroutines-test` + Turbine y sin emulador:

| Suite | Tests | Qué cubre |
|---|---|---|
| `data/network/BaseUrlNormalizerTest` | 3 | Normalización y validación de URLs base |
| `data/network/NetworkInterceptorsTest` | 4 | `BaseUrlInterceptor`, `AuthInterceptor` y limpieza de sesión ante `401` |
| `data/network/SafeApiCallTest` | 4 | Mapeo de excepciones HTTP/IO a `NetworkResult` |
| `data/notas/OfflineFirstNotasRepositoryTest` | 14 | SSOT: upsert que preserva pendientes, alta/edición offline, `FAILED` y `retryFailedNota` |
| `data/sync/NotasSyncerTest` | 11 | `POST`/`PATCH`, corte por `401`, errores permanentes vs transitorios |
| `ui/AppViewModelTest` | 1 | Gate de autenticación |
| `ui/login/LoginViewModelTest` | 5 | Validación de URL base, login y errores |
| `ui/notaform/NotaFormViewModelTest` | 9 | Validación del formulario y guardado |
| `ui/notas/NotasListViewModelTest` | 10 | Estado de lista, refresh, verificación de sesión y logout |

```bash
JAVA_HOME=/home/tufdora/Descargas/android-studio/jbr ./gradlew :app:testDebugUnitTest
```

El test instrumentado `data/session/KeystoreTokenCipherInstrumentedTest` valida el cifrado real contra el Android Keystore y requiere emulador o dispositivo. Se compila (no se ejecuta) con `:app:compileDebugAndroidTestKotlin`.

---

## Checklist de verificación integral

### 1. Offline-first (modo avión)

1. Levantar el servidor y ejecutar `seed-notas --username demo`.
2. Login en la app con `demo` / `demo1234`; la lista debe mostrar 3 notas.
3. Activar modo avión en el dispositivo.
4. Crear una nota y editar otra: aparecen al instante con el badge **«Pendiente de subir»**.
5. Desactivar modo avión: WorkManager sube ambas y pasan a **«Sincronizado»** sin tocar nada.

### 2. Expiración de sesión (401)

1. Con la app logueada, ejecutar en la PC:
   ```bash
   cd server && .venv/bin/python -m app.cli revoke-tokens
   ```
2. En la app, tocar el ícono **«Verificar sesión»** del listado.
3. El servidor responde `401`; `UnauthorizedInterceptor` limpia token y usuario, y la app vuelve al login.

### 3. R8 en `lanRelease`

1. Generar el keystore y crear `keystore.properties`.
2. `./gradlew :app:assembleLanRelease` e instalar el APK en emulador o dispositivo.
3. Login con `demo` / `demo1234` contra `http://10.0.2.2:8000/`.
4. Listar notas, crear una nota nueva y esperar la sincronización.
5. Confirmar que no hay crashes ni excepciones de serialización, Retrofit, Hilt o WorkManager en `adb logcat`.

---

## Roadmap

- **Bloque 1 — completado:** servidor FastAPI (`/health`, `/auth/*`, `/notas`), token cifrado con Android Keystore + DataStore, interceptores OkHttp, `LoginScreen` y gate de autenticación.
- **Bloque 2 — completado:** Room como SSOT (`NotaEntity` con UUID, `syncStatus` y `remoteUpdatedAt`), refresh con upsert que preserva pendientes, pull-to-refresh, banner de sync y `seed-notas`.
- **Bloque 3 — completado:** alta/edición offline con `NotasSyncer` + `SyncNotasWorker` (`@HiltWorker`, `NetworkType.CONNECTED`, backoff exponencial), formulario validado y reintento de notas fallidas.
- **Bloque 4 — completado:** firma `release` externa vía `keystore.properties`, R8 y `shrinkResources` con `rules.keep`, variante `lanRelease` con HTTP claro y este README.
