# Reglas de trabajo — GastosApp

## Flujo de verificación
- **Testing:** No usar tests unitarios aislados para la UI ni testear en celular físico/emulador. La suite principal de verificación es la **UI E2E veloz en JVM** (Robolectric + Compose UI Test + Room in-memory) en `app/src/test/java/com/gastosapp/ui/e2e/`:
  - Suite completa E2E: `bash tools/release/gate.sh jvm -c '.*'`
  - Casos mapeados al diff actual: `bash tools/release/gate.sh jvm`
  - E2E + APK debug: `bash tools/release/gate.sh fast`
