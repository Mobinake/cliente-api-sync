# Cliente API Sync

Proyecto 3 del laboratorio Android Nativo (`apps-android`): cliente **Android nativo** en Kotlin + Jetpack Compose con arquitectura **Offline-First**, conectado a un backend **FastAPI** local de prueba bajo el dominio **MedVet (notas de atención de pacientes)**.

> **Estado actual:** Bloque 1 — servidor FastAPI, autenticación por token cifrado con Android Keystore y cliente HTTP Retrofit/OkHttp.

---

## Estructura del repositorio

- `app/`: aplicación Android (`com.tufdora.clienteapisync`) con Jetpack Compose, Hilt + KSP, Preferences DataStore, Android Keystore (`AES/GCM/NoPadding`) y Retrofit 3 + OkHttp 5 + `kotlinx.serialization`.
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
```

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

## Roadmap de bloques

- **Bloque 1 (actual):** Servidor FastAPI (`/health`, `/auth/*`, `/notas`), almacenamiento seguro de token con Android Keystore + DataStore, interceptores OkHttp (`BaseUrl`, `Auth`, `Unauthorized`), `LoginScreen` y gate de autenticación.
- **Bloque 2:** Room como *Single Source of Truth* (`NotaEntity` con UUID, `syncStatus` y `remoteUpdatedAt`), refresh con *upsert* que preserva pendientes locales, `PullToRefreshBox` y estados de red.
- **Bloque 3:** Alta/edición offline con cola de sincronización y `SyncWorker` (`WorkManager` + `@HiltWorker`, restricción `NetworkType.CONNECTED`, backoff exponencial) sobre un `NotasSyncer` testeable.
- **Bloque 4:** Firma `release`, R8/ProGuard activo, variante `lanRelease` para pruebas de R8 contra el servidor local y documentación final.
