# Tapumi POS — cashier app (Android tablet)

Docs: `../docs/ANDROID.md`. Build from the repo root with `make build-android`, `make test-android`, `make lint-android`, `make apk-size`.

- Debug builds call `http://10.0.2.2:8080` (emulator → laptop). A tablet on the LAN sets `pos.apiBaseUrl=http://<laptop-ip>:8080` in `android/local.properties`.
- The Kotlin API client is generated from `../api/openapi.yaml` on every build (`core/api`).
- Room schemas are exported to `core/db/schemas/`; commit them with every schema change.
