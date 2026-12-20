# Worker de Feedback → GitHub Issues (`gastos-app-feedback`)

Proxy serverless gratuito en **Cloudflare Workers** (plan Free: 100.000 requests/día) sin dependencias externas ni servidores propios. Recibe el JSON desde **GastosApp** y crea el Issue en `frangcisneros/gastos-app` al instante, sin exponer tu token de GitHub dentro del APK.

## 1. Crear un Fine-Grained Personal Access Token en GitHub

1. Entrá a GitHub → **Settings** → **Developer settings** → **Personal access tokens** → **Fine-grained tokens** → **Generate new token**.
2. En **Repository access**, elegí **Only select repositories** → `frangcisneros/gastos-app`.
3. En **Permissions → Repository permissions**, asigná únicamente:
   - **Issues:** `Read and write`
   - (El resto déjalo en *No access*).
4. Copiá el token generado.

## 2. Desplegar el Worker gratis en Cloudflare

Desde la carpeta `feedback-worker/`:

```bash
npx wrangler login
npx wrangler deploy
npx wrangler secret put GITHUB_TOKEN
```

Opcional (recomendado para evitar spam externo al endpoint público):

```bash
npx wrangler secret put APP_FEEDBACK_TOKEN
```

Guardá la URL publicada por Wrangler (ej. `https://gastos-app-feedback.<tu-subdominio>.workers.dev/feedback`).

## 3. Configurar la app Android y GitHub Actions

### En compilaciones locales (`local.properties` en la raíz del repo, ignorado por git)

```properties
feedbackEndpoint=https://gastos-app-feedback.<tu-subdominio>.workers.dev/feedback
feedbackToken=<el mismo valor de APP_FEEDBACK_TOKEN, si lo configuraste>
```

### En GitHub Releases (`.github/workflows/release.yml`)

En el repo **Settings → Secrets and variables → Actions**, agregá:

- `FEEDBACK_ENDPOINT`: URL de tu Worker (`.../feedback`)
- `FEEDBACK_TOKEN`: mismo secreto que `APP_FEEDBACK_TOKEN` (o vacío si no usás token)

## Pruebas locales

```bash
cd feedback-worker
npm test
```
