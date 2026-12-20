import test from "node:test";
import assert from "node:assert/strict";
import { handleRequest } from "../src/index.mjs";

function makeRequest(path, { method = "POST", headers = {}, body } = {}) {
  const url = `https://feedback.example.workers.dev${path}`;
  return new Request(url, {
    method,
    headers: {
      "Content-Type": "application/json",
      ...headers,
    },
    body,
  });
}

test("GET /health returns 200 ok", async () => {
  const res = await handleRequest(new Request("https://feedback.example.workers.dev/health"));
  assert.equal(res.status, 200);
  const data = await res.json();
  assert.deepEqual(data, { ok: true, service: "gastos-app-feedback" });
});

test("POST /feedback creates bug issue with expected labels, headers, and markdown", async () => {
  let capturedUrl = null;
  let capturedInit = null;

  const mockFetch = async (url, init) => {
    capturedUrl = url;
    capturedInit = init;
    return new Response(
      JSON.stringify({ number: 42, html_url: "https://github.com/frangcisneros/gastos-app/issues/42" }),
      { status: 201, headers: { "Content-Type": "application/json" } },
    );
  };

  const req = makeRequest("/feedback", {
    body: JSON.stringify({
      clientId: "uuid-123",
      kind: "bug",
      title: "Falla al abrir PDF",
      message: "Al compartir un comprobante de Brubank en PDF se cierra la pantalla.",
      contact: "@fran",
      includeDeviceInfo: true,
      appVersion: "0.1.0",
      versionCode: 100,
      deviceModel: "Pixel 8",
      androidVersion: "15",
      locale: "es_AR",
    }),
  });

  const res = await handleRequest(req, { GITHUB_TOKEN: "ghp_secret" }, mockFetch);
  assert.equal(res.status, 201);
  assert.deepEqual(await res.json(), {
    ok: true,
    issueNumber: 42,
    issueUrl: "https://github.com/frangcisneros/gastos-app/issues/42",
  });

  assert.equal(capturedUrl, "https://api.github.com/repos/frangcisneros/gastos-app/issues");
  assert.equal(capturedInit.method, "POST");
  assert.equal(capturedInit.headers.Authorization, "Bearer ghp_secret");
  assert.equal(capturedInit.headers.Accept, "application/vnd.github+json");
  assert.equal(capturedInit.headers["X-GitHub-Api-Version"], "2022-11-28");

  const ghBody = JSON.parse(capturedInit.body);
  assert.equal(ghBody.title, "[Bug] Falla al abrir PDF");
  assert.deepEqual(ghBody.labels, ["bug"]);
  assert.match(ghBody.body, /Al compartir un comprobante de Brubank en PDF/);
  assert.match(ghBody.body, /- \*\*Tipo:\*\* Bug/);
  assert.match(ghBody.body, /- \*\*Contacto:\*\* @fran/);
  assert.match(ghBody.body, /- \*\*Versión:\*\* 0\.1\.0 \(100\)/);
  assert.match(ghBody.body, /- \*\*Dispositivo:\*\* Pixel 8/);
  assert.match(ghBody.body, /- \*\*Android:\*\* 15/);
  assert.match(ghBody.body, /- \*\*Idioma:\*\* es_AR/);
  assert.match(ghBody.body, /- \*\*ID local:\*\* `uuid-123`/);
});

test("POST / maps idea -> enhancement and other -> question, and avoids double prefix", async () => {
  const requests = [];
  const mockFetch = async (_url, init) => {
    requests.push(JSON.parse(init.body));
    return new Response(
      JSON.stringify({ number: requests.length, html_url: `https://github.com/issues/${requests.length}` }),
      { status: 201 },
    );
  };

  const ideaRes = await handleRequest(
    makeRequest("/", {
      body: JSON.stringify({
        kind: "idea",
        title: "[Idea] Exportar CSV mensual",
        message: "Sería útil poder exportar también a CSV.",
      }),
    }),
    { GITHUB_TOKEN: "ghp_secret" },
    mockFetch,
  );
  assert.equal(ideaRes.status, 201);
  assert.equal(requests[0].title, "[Idea] Exportar CSV mensual");
  assert.deepEqual(requests[0].labels, ["enhancement"]);

  const otherRes = await handleRequest(
    makeRequest("/", {
      body: JSON.stringify({
        kind: "other",
        message: "Primera línea automática para el título\nSegunda línea con más detalles.",
      }),
    }),
    { GITHUB_TOKEN: "ghp_secret" },
    mockFetch,
  );
  assert.equal(otherRes.status, 201);
  assert.equal(requests[1].title, "[Feedback] Primera línea automática para el título");
  assert.deepEqual(requests[1].labels, ["question"]);
});

test("includeDeviceInfo: false omits device model, Android, and locale from issue body", async () => {
  let ghBody = null;
  const mockFetch = async (_url, init) => {
    ghBody = JSON.parse(init.body);
    return new Response(JSON.stringify({ number: 7, html_url: "https://github.com/issues/7" }), { status: 201 });
  };

  const res = await handleRequest(
    makeRequest("/feedback", {
      body: JSON.stringify({
        kind: "bug",
        message: "No quiero mandar datos del teléfono.",
        includeDeviceInfo: false,
        appVersion: "0.1.0",
        versionCode: 100,
        deviceModel: "Pixel 8",
        androidVersion: "15",
        locale: "es_AR",
      }),
    }),
    { GITHUB_TOKEN: "ghp_secret" },
    mockFetch,
  );

  assert.equal(res.status, 201);
  assert.doesNotMatch(ghBody.body, /Pixel 8/);
  assert.doesNotMatch(ghBody.body, /Dispositivo/);
  assert.doesNotMatch(ghBody.body, /Android/);
  assert.doesNotMatch(ghBody.body, /Idioma/);
  assert.match(ghBody.body, /- \*\*Versión:\*\* 0\.1\.0 \(100\)/);
});

test("APP_FEEDBACK_TOKEN requires matching X-Feedback-Token header", async () => {
  const env = { GITHUB_TOKEN: "ghp_secret", APP_FEEDBACK_TOKEN: "top-secret-token" };
  const payload = JSON.stringify({ kind: "idea", message: "Agregar filtros por semana." });
  const mockFetch = async () =>
    new Response(JSON.stringify({ number: 9, html_url: "https://github.com/issues/9" }), { status: 201 });

  const missing = await handleRequest(makeRequest("/feedback", { body: payload }), env, mockFetch);
  assert.equal(missing.status, 401);

  const wrong = await handleRequest(
    makeRequest("/feedback", { headers: { "X-Feedback-Token": "wrong" }, body: payload }),
    env,
    mockFetch,
  );
  assert.equal(wrong.status, 401);

  const valid = await handleRequest(
    makeRequest("/feedback", { headers: { "X-Feedback-Token": "top-secret-token" }, body: payload }),
    env,
    mockFetch,
  );
  assert.equal(valid.status, 201);
});

test("validation errors return 400, 405, and 413 without calling GitHub", async () => {
  let called = false;
  const mockFetch = async () => {
    called = true;
    return new Response("{}", { status: 201 });
  };
  const env = { GITHUB_TOKEN: "ghp_secret" };

  const badJson = await handleRequest(makeRequest("/feedback", { body: "{bad" }), env, mockFetch);
  assert.equal(badJson.status, 400);

  const shortMsg = await handleRequest(
    makeRequest("/feedback", { body: JSON.stringify({ kind: "bug", message: "hola" }) }),
    env,
    mockFetch,
  );
  assert.equal(shortMsg.status, 400);

  const largePayload = await handleRequest(
    makeRequest("/feedback", { body: JSON.stringify({ kind: "bug", message: "a".repeat(17 * 1024) }) }),
    env,
    mockFetch,
  );
  assert.equal(largePayload.status, 413);

  const wrongMethod = await handleRequest(makeRequest("/feedback", { method: "GET" }), env, mockFetch);
  assert.equal(wrongMethod.status, 405);

  const notFound = await handleRequest(makeRequest("/unknown", { method: "POST", body: "{}" }), env, mockFetch);
  assert.equal(notFound.status, 404);

  assert.equal(called, false);
});

test("upstream GitHub error returns 502 with ok: false", async () => {
  const mockFetch = async () => new Response("Unprocessable Entity", { status: 422 });
  const res = await handleRequest(
    makeRequest("/feedback", {
      body: JSON.stringify({ kind: "bug", message: "Error simulado desde GitHub." }),
    }),
    { GITHUB_TOKEN: "ghp_secret" },
    mockFetch,
  );

  assert.equal(res.status, 502);
  const body = await res.json();
  assert.equal(body.ok, false);
  assert.match(body.error, /422/);
});
