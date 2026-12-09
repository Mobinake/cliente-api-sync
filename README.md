# Cliente API Sync

Proyecto 3 del laboratorio Android Nativo (`apps-android`): cliente **Android nativo** en Kotlin + Jetpack Compose con arquitectura **Offline-First**, conectado a un backend **FastAPI** local de prueba bajo el dominio **MedVet (notas de atención de pacientes)**.

> **Estado actual:** Bloques 1, 2 y 3 — servidor FastAPI, autenticación por token cifrado con Android Keystore, cliente HTTP Retrofit/OkHttp, **Room como Single Source of Truth** con listado offline-first y **alta/edición offline con cola de sincronización en WorkManager**.

---

## Estructura del repositorio

- `app/`: aplicación Android (`com.tufdora.clienteapisync`) con Jetpack Compose, Hilt + KSP, Preferences DataStore, Android Keystore (`AES/GCM/NoPadding`), Retrofit 3 + OkHttp 5 + `kotlinx.serialization`, **Room 2.8.5** (base `cliente_api_sync.db`, esquema versionado en `app/schemas/`) y **WorkManager 2.11** con `@HiltWorker` para la cola de sincronización.
- `server/`: API REST mínima en **FastAPI + SQLite (`sqlite3`)** para desarrollo y pruebas locales.

---

## Levantar el servidor FastAPI (`server/`)

```bash
cd server
python3 -m venv .venv
.venv/bin/pip install -r requirements-dev.txt
.venv/bin/uvicorn app.main:app --host 0.0.0.0 --port 8000
```

- **Usuario seed (solo desarrollo):** `demo` / `demo1234`
- **Base SQLite local:** `server/data/notas.db` (configurable con `NOTAS_DB_PATH`)
- **Expiración de tokens:** `86400` segundos por defecto (configurable con `TOKEN_TTL_SECONDS`)

### Administración por CLI

```bash
cd server
.venv/bin/python -m app.cli revoke-tokens
.venv/bin/python -m app.cli create-user vet2 clave5678
.venv/bin/python -m app.cli seed-notas --username demo
```

`seed-notas` inserta 3 notas veterinarias de ejemplo con UUIDs fijos para el usuario indicado (por defecto `demo`) y es idempotente: al repetirlo no duplica ni sobrescribe nada.

### Tests del servidor

```bash
cd server
.venv/bin/pytest -q
```

---

## Conectar la app Android al servidor

- **Emulador Android:** usar `http://10.0.2.2:8000/` (valor por defecto en `debug`).
- **Teléfono físico por USB (`adb reverse`):**
  ```bash
  adb reverse tcp:8000 tcp:8000
  ```
  Luego ingresar `http://127.0.0.1:8000/` en la pantalla de login.
- **Teléfono físico por Wi-Fi (LAN):** ingresar `http://<IP-LOCAL-PC>:8000/`.
  *(La variante `debug` habilita tráfico HTTP claro vía `app/src/debug/res/xml/network_security_config.xml`; `release` exige HTTPS).*

---

## Comandos Gradle (Android)

```bash
JAVA_HOME=/home/tufdora/Descargas/android-studio/jbr ./gradlew :app:assembleDebug :app:testDebugUnitTest :app:compileDebugAndroidTestKotlin
```

---

## Alta y edición offline

Cualquier nota creada o editada se guarda primero en Room con estado `PENDING` y se encola un `SyncNotasWorker` único (`notas_sync`, restricción `NetworkType.CONNECTED`, backoff exponencial) que la sube al servidor apenas haya red:

- Sin `remoteUpdatedAt` la nota se crea con `POST /notas` (el id es el UUID local, así que reintentar no duplica).
- Con `remoteUpdatedAt` se actualiza con `PATCH /notas/{id}`.
- Un `401` corta el lote y limpia la sesión; un error permanente (`400`, `403`, `404`, `409`, `422`) marca la nota como `FAILED` con el mensaje del servidor y sigue con el resto; un error transitorio (`IOException`, `408`, `429`, `5xx`) devuelve `retry` y deja la nota en `PENDING`.

El sync se dispara al completar el login, al abrir la lista con notas pendientes y al guardar, editar o reintentar una nota.

### Prueba en modo avión

1. Login con `demo` / `demo1234` (con el servidor levantado) y `seed-notas` ejecutado.
2. Activar modo avión en el dispositivo.
3. Crear una nota y editar otra: aparecen al instante con el badge `Pendiente de subir`.
4. Desactivar modo avión: `WorkManager` sube ambas y pasan a `Sincronizado` sin intervención manual.

---

## Roadmap de bloques

- **Bloque 1 (completado):** Servidor FastAPI (`/health`, `/auth/*`, `/notas`), almacenamiento seguro de token con Android Keystore + DataStore, interceptores OkHttp (`BaseUrl`, `Auth`, `Unauthorized`), `LoginScreen` y gate de autenticación.
- **Bloque 2 (completado):** Room como *Single Source of Truth* (`NotaEntity` con UUID, `syncStatus` y `remoteUpdatedAt`), refresh con *upsert* que preserva pendientes locales, `PullToRefreshBox`, banner de sincronización y `seed-notas` en el servidor.
- **Bloque 3 (completado):** Alta/edición offline con cola de sincronización y `SyncNotasWorker` (`WorkManager` + `@HiltWorker`, restricción `NetworkType.CONNECTED`, backoff exponencial) sobre un `NotasSyncer` testeable, con formulario validado y reintento de notas fallidas.
- **Bloque 4:** Firma `release`, R8/ProGuard activo, variante `lanRelease` para pruebas de R8 contra el servidor local y documentación final.
