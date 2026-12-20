# GastosApp

Aplicación Android personal de gestión de gastos, ingresos y ahorros pensada para el uso cotidiano en Argentina.  
**Offline-first**: tus datos financieros viven 100% en tu dispositivo, sin servidores externos de tracking ni llamadas de red en segundo plano. El permiso de Internet se usa únicamente cuando tocás **Enviar feedback**.

## Características del MVP (v0.1)

- **Compartir comprobantes (`ACTION_SEND`):** Compartí imágenes o PDFs desde Mercado Pago, Brubank o tu galería y se abre un Bottom Sheet translúcido pre-rellenado para guardar en 1 toque.
- **Parsers locales para Argentina:**
  - **Mercado Pago:** monto, fecha/hora, origen/destino por CUIT/CUIL + CVU/CBU, `N.° de operación` y `Código de identificación` (cortando el texto antes del banner promocional inferior).
  - **Brubank:** monto con coma decimal, fecha/hora debajo del destinatario (ignorando la hora de la barra de estado), `Número de transacción`, CBU, CUIT/CUIL, moneda (`ARS`/`USD`) y lectura directa de PDF nativos cuando están disponibles.
- **Clasificación automática por CUIT:** Configurando tu CUIT/CUIL en *Ajustes*, distingue gastos, ingresos y transferencias internas entre tus propias cuentas.
- **Autoaprendizaje y normalización sin IA:**
  - Sugiere categoría según el CUIT/CBU historial del destinatario.
  - Unifica variantes y errores de tipeo en español para conceptos/etiquetas (ej. `milanesa` / `milanesas` / `milanesita`).
- **Carga manual rápida:** Botón `+` con foco directo al teclado numérico, categorías y conceptos recientes.
- **Ahorros unificados:** Cuentas en ARS y USD con vista separada o consolidada usando cotización manual offline.
- **Análisis y proyección mensual:** Balance mensual, desglose por categoría/concepto y proyección de cierre de mes (gastos fijos + variables ponderando los últimos 2 meses).
- **Backup JSON:** Exportación e importación local vía Storage Access Framework (SAF).
- **Feedback automático a GitHub Issues:** Desde el botón **Feedback** disponible en todas las pantallas (y en la gestión de reportes pendientes en *Ajustes → Feedback y reportes*), podés enviar bugs o ideas que crean un Issue en GitHub automáticamente; si estás sin conexión, el reporte se guarda localmente para reintentar más tarde.

## Privacidad y Seguridad

- No solicita ni almacena credenciales bancarias ni envía datos financieros (movimientos, CUIT o ahorros).
- `AndroidManifest.xml` habilita únicamente `android.permission.INTERNET` para el envío explícito de feedback y bloquea `android.permission.ACCESS_NETWORK_STATE` con `tools:node="remove"`.
- El pipeline de CI/Release verifica con `aapt2 dump permissions` que el APK final contenga únicamente los permisos esperados.

## Arquitectura

```text
app/src/main/java/com/gastosapp/
├── parser/   # Kotlin puro (MercadoPagoParser, BrubankParser, MoneyParser, SpanishDateParser, CuitNormalizer)
├── domain/   # Kotlin puro (FlowClassifier, ConceptNormalizer, MonthlyProjectionCalculator, SavingsConverter)
├── data/     # Room (SQLite), DataStore, ReceiptTextExtractor (PDFBox + ML Kit on-device), BackupManager
└── ui/       # Jetpack Compose Material 3 (MainActivity + ShareReceiptActivity + pantallas)
```

## Cómo compilar localmente

Requisitos: JDK 21 y Android SDK (API 35).

```bash
./gradlew testDebugUnitTest
./gradlew assembleDebug
```

Para compilar un release firmado localmente, creá `keystore.properties` en la raíz (ignorado por git) y ejecutá:

```bash
./gradlew assembleRelease
```

## Instalar y actualizar con Obtainium

1. Abrí **Obtainium** en tu celular Android.
2. Tocá **Agregar app** y pegá la URL del repositorio:
   `https://github.com/frangcisneros/gastos-app`
3. Obtainium detectará automáticamente los releases (`gastos-app-v*.apk`) firmados siempre con el mismo keystore para actualizar encima sin perder tus datos.

## Firma del APK en GitHub Actions (Keystore)

Para que Obtainium pueda actualizar de una versión a otra sin desinstalar la app ni borrar tu base de datos local, todos los releases deben firmarse con la **misma clave privada** guardada en GitHub Secrets:

- `SIGNING_KEY_BASE64`: contenido del `.jks` codificado en base64.
- `SIGNING_KEY_ALIAS`: alias de la clave dentro del keystore.
- `SIGNING_STORE_PASSWORD`: contraseña del keystore.
- `SIGNING_KEY_PASSWORD`: contraseña de la clave.

## Feedback automático → GitHub Issues

La app envía reportes vía HTTP POST a un proxy gratuito en Cloudflare Workers (`feedback-worker/`), que valida el payload y crea el Issue en `frangcisneros/gastos-app` sin incluir ningún token de GitHub dentro del APK. Consultá [feedback-worker/README.md](feedback-worker/README.md) para desplegarlo.

Secrets opcionales en GitHub Actions para compilar releases con feedback habilitado:

- `FEEDBACK_ENDPOINT`: URL pública del Worker (ej. `https://gastos-app-feedback.<tu-subdominio>.workers.dev/feedback`).
- `FEEDBACK_TOKEN`: token compartido opcional (`APP_FEEDBACK_TOKEN` en el Worker).
