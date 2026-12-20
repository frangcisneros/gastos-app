const MAX_BODY_BYTES = 16 * 1024;
const MIN_MESSAGE_LENGTH = 5;
const MAX_MESSAGE_LENGTH = 4000;
const MAX_TITLE_LENGTH = 120;
const MAX_CONTACT_LENGTH = 120;
const MAX_CLIENT_ID_LENGTH = 64;
const DEFAULT_GITHUB_REPO = "frangcisneros/gastos-app";

const KIND_CONFIG = {
  bug: { prefix: "[Bug]", label: "bug", labelEs: "Bug" },
  idea: { prefix: "[Idea]", label: "enhancement", labelEs: "Idea" },
  other: { prefix: "[Feedback]", label: "question", labelEs: "Otro" },
};

const encoder = new TextEncoder();

function jsonResponse(status, body) {
  return new Response(JSON.stringify(body), {
    status,
    headers: {
      "Content-Type": "application/json; charset=utf-8",
      "Cache-Control": "no-store",
    },
  });
}

function constantTimeEquals(a, b) {
  const bytesA = encoder.encode(a);
  const bytesB = encoder.encode(b);
  const maxLen = Math.max(bytesA.length, bytesB.length);
  let diff = bytesA.length ^ bytesB.length;
  for (let i = 0; i < maxLen; i += 1) {
    const byteA = i < bytesA.length ? bytesA[i] : 0;
    const byteB = i < bytesB.length ? bytesB[i] : 0;
    diff |= byteA ^ byteB;
  }
  return diff === 0;
}

function cleanString(value, maxLength) {
  if (typeof value !== "string") return "";
  return value.trim().slice(0, maxLength);
}

function normalizeKind(rawKind) {
  if (typeof rawKind !== "string") return "other";
  const normalized = rawKind.trim().toLowerCase();
  return Object.prototype.hasOwnProperty.call(KIND_CONFIG, normalized)
    ? normalized
    : "other";
}

function buildIssueTitle(rawTitle, message, kind) {
  const { prefix } = KIND_CONFIG[kind];
  let base = cleanString(rawTitle, MAX_TITLE_LENGTH);
  if (!base) {
    const firstLine =
      message
        .split(/\r?\n/)
        .map((line) => line.trim())
        .find((line) => line.length > 0) || message;
    base = firstLine.slice(0, 80).trim();
  }
  if (base.toLowerCase().startsWith(prefix.toLowerCase())) {
    return base.slice(0, MAX_TITLE_LENGTH);
  }
  return `${prefix} ${base}`.slice(0, MAX_TITLE_LENGTH + prefix.length + 1);
}

function buildIssueBody(payload, kind) {
  const { labelEs } = KIND_CONFIG[kind];
  const lines = [payload.message, "", "---", "", "### Detalles del reporte", `- **Tipo:** ${labelEs}`];

  if (payload.contact) {
    lines.push(`- **Contacto:** ${payload.contact}`);
  }
  if (payload.appVersion) {
    const codePart =
      typeof payload.versionCode === "number" && Number.isFinite(payload.versionCode)
        ? ` (${payload.versionCode})`
        : "";
    lines.push(`- **Versión:** ${payload.appVersion}${codePart}`);
  }
  if (payload.includeDeviceInfo !== false) {
    if (payload.deviceModel) {
      lines.push(`- **Dispositivo:** ${payload.deviceModel}`);
    }
    if (payload.androidVersion) {
      lines.push(`- **Android:** ${payload.androidVersion}`);
    }
    if (payload.locale) {
      lines.push(`- **Idioma:** ${payload.locale}`);
    }
  }
  if (payload.clientId) {
    lines.push(`- **ID local:** \`${payload.clientId}\``);
  }

  return lines.join("\n");
}

export async function handleRequest(request, env = {}, fetchImpl = fetch) {
  const url = new URL(request.url);
  const path = url.pathname;
  const method = request.method.toUpperCase();

  if (path === "/health") {
    if (method !== "GET") {
      return jsonResponse(405, { ok: false, error: "Method not allowed" });
    }
    return jsonResponse(200, { ok: true, service: "gastos-app-feedback" });
  }

  if (path !== "/" && path !== "/feedback") {
    return jsonResponse(404, { ok: false, error: "Not found" });
  }

  if (method !== "POST") {
    return jsonResponse(405, { ok: false, error: "Method not allowed" });
  }

  const expectedToken = typeof env.APP_FEEDBACK_TOKEN === "string" ? env.APP_FEEDBACK_TOKEN : "";
  if (expectedToken.length > 0) {
    const providedToken = request.headers.get("X-Feedback-Token") || "";
    if (!providedToken || !constantTimeEquals(providedToken, expectedToken)) {
      return jsonResponse(401, { ok: false, error: "Unauthorized" });
    }
  }

  const rawBody = await request.text();
  if (encoder.encode(rawBody).length > MAX_BODY_BYTES) {
    return jsonResponse(413, { ok: false, error: "Payload too large" });
  }

  let parsed;
  try {
    parsed = JSON.parse(rawBody);
  } catch {
    return jsonResponse(400, { ok: false, error: "Invalid JSON" });
  }

  if (!parsed || typeof parsed !== "object" || Array.isArray(parsed)) {
    return jsonResponse(400, { ok: false, error: "JSON object required" });
  }

  const rawMessage = typeof parsed.message === "string" ? parsed.message.trim() : "";
  if (rawMessage.length < MIN_MESSAGE_LENGTH || rawMessage.length > MAX_MESSAGE_LENGTH) {
    return jsonResponse(400, {
      ok: false,
      error: `El mensaje debe tener entre ${MIN_MESSAGE_LENGTH} y ${MAX_MESSAGE_LENGTH} caracteres`,
    });
  }

  const githubToken = typeof env.GITHUB_TOKEN === "string" ? env.GITHUB_TOKEN.trim() : "";
  if (!githubToken) {
    return jsonResponse(500, { ok: false, error: "Server misconfigured" });
  }

  const kind = normalizeKind(parsed.kind);
  const payload = {
    message: rawMessage,
    title: cleanString(parsed.title, MAX_TITLE_LENGTH),
    contact: cleanString(parsed.contact, MAX_CONTACT_LENGTH),
    clientId: cleanString(parsed.clientId, MAX_CLIENT_ID_LENGTH),
    includeDeviceInfo: parsed.includeDeviceInfo !== false,
    appVersion: cleanString(parsed.appVersion, 40),
    versionCode: typeof parsed.versionCode === "number" ? parsed.versionCode : null,
    deviceModel: cleanString(parsed.deviceModel, 80),
    androidVersion: cleanString(parsed.androidVersion, 32),
    locale: cleanString(parsed.locale, 32),
  };

  const repo = (typeof env.GITHUB_REPO === "string" && env.GITHUB_REPO.trim()) || DEFAULT_GITHUB_REPO;
  const issuePayload = {
    title: buildIssueTitle(payload.title, payload.message, kind),
    body: buildIssueBody(payload, kind),
    labels: [KIND_CONFIG[kind].label],
  };

  let ghResponse;
  try {
    ghResponse = await fetchImpl(`https://api.github.com/repos/${repo}/issues`, {
      method: "POST",
      headers: {
        Authorization: `Bearer ${githubToken}`,
        Accept: "application/vnd.github+json",
        "X-GitHub-Api-Version": "2022-11-28",
        "User-Agent": "gastos-app-feedback-worker",
        "Content-Type": "application/json",
      },
      body: JSON.stringify(issuePayload),
    });
  } catch {
    return jsonResponse(502, { ok: false, error: "GitHub API error (network)" });
  }

  if (!ghResponse.ok) {
    return jsonResponse(502, {
      ok: false,
      error: `GitHub API error (${ghResponse.status})`,
    });
  }

  let created;
  try {
    created = await ghResponse.json();
  } catch {
    return jsonResponse(502, { ok: false, error: "GitHub API error (invalid JSON)" });
  }

  return jsonResponse(201, {
    ok: true,
    issueNumber: created.number ?? null,
    issueUrl: created.html_url ?? null,
  });
}

export default {
  fetch(request, env) {
    return handleRequest(request, env);
  },
};
