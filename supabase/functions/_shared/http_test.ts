import { assertEquals } from "jsr:@std/assert@1.0.19";
import { InputError, UpstreamError } from "./errors.ts";
import { MAX_BODY_BYTES, createHandler, type HandlerConfig } from "./http.ts";

const ORIGIN = "https://feuillet.cklla.fr";
const LOCAL = "http://localhost:4321";

function setup(overrides: Partial<HandlerConfig> = {}) {
  const calls = { authenticate: [] as string[], run: [] as unknown[] };
  const handler = createHandler({
    label: "test",
    allowedOrigins: () => [ORIGIN, LOCAL],
    authenticate: (token) => {
      calls.authenticate.push(token);
      return Promise.resolve(token === "bon.jeton");
    },
    run: (input) => {
      calls.run.push(input);
      return Promise.resolve({ ok: true });
    },
    ...overrides,
  });
  return { handler, calls };
}

function post(body: BodyInit | null, headers: Record<string, string> = {}): Request {
  return new Request("https://exemple.supabase.co/functions/v1/test", {
    method: "POST",
    headers: { Authorization: "Bearer bon.jeton", Origin: ORIGIN, "Content-Type": "application/json", ...headers },
    body,
  });
}

Deno.test("requête valide : 200, CORS pour l'origine autorisée, Vary: Origin", async () => {
  const { handler, calls } = setup();
  const response = await handler(post('{"query":"x"}'));
  assertEquals(response.status, 200);
  assertEquals(await response.json(), { ok: true });
  assertEquals(response.headers.get("Access-Control-Allow-Origin"), ORIGIN);
  assertEquals(response.headers.get("Vary"), "Origin");
  assertEquals(response.headers.get("Cache-Control"), "no-store");
  assertEquals(calls.run, [{ query: "x" }]);
});

Deno.test("la réponse peut être null (aucune correspondance)", async () => {
  const { handler } = setup({ run: () => Promise.resolve(null) });
  const response = await handler(post("{}"));
  assertEquals(response.status, 200);
  assertEquals(await response.json(), null);
});

Deno.test("l'origine de dev est acceptée, une origine inconnue est refusée sans en-tête CORS", async () => {
  const { handler, calls } = setup();
  assertEquals((await handler(post("{}", { Origin: LOCAL }))).headers.get("Access-Control-Allow-Origin"), LOCAL);

  const refused = await handler(post("{}", { Origin: "https://autre.example" }));
  assertEquals(refused.status, 403);
  assertEquals(refused.headers.get("Access-Control-Allow-Origin"), null);
  assertEquals(refused.headers.get("Vary"), "Origin");
  assertEquals(calls.authenticate.length, 1);
});

Deno.test("l'origine doit correspondre exactement (pas de préfixe, pas de joker)", async () => {
  const { handler } = setup();
  for (const origin of [`${ORIGIN}.evil.example`, "https://feuillet.cklla.fr:8443", "http://feuillet.cklla.fr", "null", "*"]) {
    assertEquals((await handler(post("{}", { Origin: origin }))).status, 403);
  }
});

Deno.test("sans liste d'origines, aucune origine n'est acceptée", async () => {
  const { handler } = setup({ allowedOrigins: () => [] });
  assertEquals((await handler(post("{}"))).status, 403);
});

Deno.test("OPTIONS : préflight 204 pour une origine autorisée, 403 sinon", async () => {
  const { handler, calls } = setup();
  const preflight = await handler(new Request("https://exemple.supabase.co/f", { method: "OPTIONS", headers: { Origin: ORIGIN } }));
  assertEquals(preflight.status, 204);
  assertEquals(preflight.headers.get("Access-Control-Allow-Origin"), ORIGIN);
  assertEquals(preflight.headers.get("Access-Control-Allow-Methods"), "POST, OPTIONS");
  assertEquals(preflight.headers.get("Access-Control-Allow-Headers")?.includes("authorization"), true);

  const refused = await handler(new Request("https://exemple.supabase.co/f", { method: "OPTIONS", headers: { Origin: "https://x.example" } }));
  assertEquals(refused.status, 403);
  assertEquals(calls.authenticate, []);
});

Deno.test("seul POST est accepté", async () => {
  const { handler, calls } = setup();
  for (const method of ["GET", "PUT", "DELETE", "PATCH"]) {
    const response = await handler(new Request("https://exemple.supabase.co/f", { method, headers: { Origin: ORIGIN, Authorization: "Bearer bon.jeton" } }));
    assertEquals(response.status, 405);
    assertEquals(response.headers.get("Allow"), "POST, OPTIONS");
  }
  assertEquals(calls.authenticate, []);
});

Deno.test("jeton absent, mal formé ou refusé : 401, sans lire le corps ni lancer le traitement", async () => {
  const { handler, calls } = setup();
  for (const authorization of [undefined, "", "Bearer", "Bearer ", "Basic abc", "bon.jeton", "Bearer a b", "Bearer mauvais.jeton", `Bearer ${"a".repeat(5000)}`]) {
    const headers: Record<string, string> = authorization === undefined ? {} : { Authorization: authorization };
    const request = new Request("https://exemple.supabase.co/f", {
      method: "POST",
      headers: { Origin: ORIGIN, ...headers },
      body: "{}",
    });
    const response = await handler(request);
    assertEquals(response.status, 401, String(authorization));
    assertEquals(await response.json(), { error: "unauthorized" });
  }
  assertEquals(calls.run, []);
});

Deno.test("vérification du jeton impossible : 502 générique", async () => {
  const { handler, calls } = setup({ authenticate: () => Promise.reject(new Error("secret interne")) });
  const response = await handler(post("{}"));
  assertEquals(response.status, 502);
  assertEquals(await response.json(), { error: "auth_unavailable" });
  assertEquals(calls.run, []);
});

Deno.test("corps trop gros : 413, déclaré ou non", async () => {
  const { handler, calls } = setup();
  const big = JSON.stringify({ query: "x".repeat(MAX_BODY_BYTES) });
  assertEquals((await handler(post(big))).status, 413);
  const stream = new ReadableStream<Uint8Array>({
    start(controller) {
      controller.enqueue(new TextEncoder().encode('{"query":"'));
      controller.enqueue(new Uint8Array(MAX_BODY_BYTES).fill(120));
      controller.enqueue(new TextEncoder().encode('"}'));
      controller.close();
    },
  });
  const chunked = new Request("https://exemple.supabase.co/f", {
    method: "POST",
    headers: { Authorization: "Bearer bon.jeton", Origin: ORIGIN },
    body: stream,
    // @ts-expect-error option propre à Deno pour un corps en flux
    duplex: "half",
  });
  assertEquals((await handler(chunked)).status, 413);
  assertEquals(calls.run, []);
});

Deno.test("un corps de la taille limite passe", async () => {
  const { handler } = setup();
  const body = JSON.stringify({ query: "x".repeat(MAX_BODY_BYTES - 12) });
  assertEquals(new TextEncoder().encode(body).length, MAX_BODY_BYTES);
  assertEquals((await handler(post(body))).status, 200);
});

Deno.test("corps absent, JSON invalide ou UTF-8 invalide : 400", async () => {
  const { handler, calls } = setup();
  for (const body of [null, "", "pas du json", "{", new Uint8Array([0x7b, 0xff, 0x7d])]) {
    const response = await handler(post(body));
    assertEquals(response.status, 400);
    assertEquals(await response.json(), { error: "bad_request" });
  }
  assertEquals(calls.run, []);
});

Deno.test("entrée refusée par le traitement : 400 sans détail", async () => {
  const { handler } = setup({ run: () => Promise.reject(new InputError("title hors bornes")) });
  const response = await handler(post("{}"));
  assertEquals(response.status, 400);
  assertEquals(await response.json(), { error: "bad_request" });
});

Deno.test("échec amont : 502 générique, rien de l'erreur n'est relayé ni journalisé", async () => {
  const logged: unknown[][] = [];
  const original = console.error;
  console.error = (...args: unknown[]) => void logged.push(args);
  try {
    const secretUrl = "error sending request for url (https://www.googleapis.com/books/v1/volumes?key=CLE-SECRETE)";
    const { handler } = setup({ run: () => Promise.reject(new UpstreamError(secretUrl)) });
    const response = await handler(post('{"query":"Hades"}'));
    assertEquals(response.status, 502);
    const text = await response.text();
    assertEquals(text, '{"error":"upstream_error"}');
    assertEquals(JSON.stringify(logged).includes("CLE-SECRETE"), false);
    assertEquals(JSON.stringify(logged).includes("Hades"), false);
  } finally {
    console.error = original;
  }
});

Deno.test("erreur inattendue : 500 générique, message non relayé ni journalisé", async () => {
  const logged: unknown[][] = [];
  const original = console.error;
  console.error = (...args: unknown[]) => void logged.push(args);
  try {
    const { handler } = setup({ run: () => Promise.reject(new Error("jeton eyJabc.def.ghi")) });
    const response = await handler(post("{}"));
    assertEquals(response.status, 500);
    assertEquals(await response.text(), '{"error":"internal_error"}');
    assertEquals(JSON.stringify(logged).includes("eyJabc"), false);
  } finally {
    console.error = original;
  }
});

Deno.test("sans en-tête Origin (appel hors navigateur) : traité, sans en-tête CORS", async () => {
  const { handler } = setup();
  const request = new Request("https://exemple.supabase.co/f", {
    method: "POST",
    headers: { Authorization: "Bearer bon.jeton" },
    body: "{}",
  });
  const response = await handler(request);
  assertEquals(response.status, 200);
  assertEquals(response.headers.get("Access-Control-Allow-Origin"), null);
});
