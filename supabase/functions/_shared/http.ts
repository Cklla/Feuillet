import { corsHeaders } from "./cors.ts";
import { InputError, UpstreamError } from "./errors.ts";

// Gabarit commun aux fonctions : méthode, origine, authentification, taille du corps, JSON, puis
// traitement propre à la fonction. Aucune réponse ne contient de message venu de l'amont ni
// d'exception : seulement l'un des codes ci-dessous. Rien n'est journalisé de la requête.
export const MAX_BODY_BYTES = 2048;
const MAX_TOKEN_LENGTH = 4096;

export interface HandlerConfig {
  allowedOrigins(): readonly string[];
  // Vrai si le jeton désigne un compte connu et non anonyme.
  authenticate(token: string): Promise<boolean>;
  // Reçoit le JSON déjà décodé (à valider), rend la valeur à renvoyer (`null` compris).
  run(input: unknown): Promise<unknown>;
  // Étiquette du journal, sans donnée de requête.
  label: string;
}

function respond(status: number, body: unknown, origin: string | null, config: HandlerConfig, extra?: HeadersInit) {
  const headers = new Headers({
    "Content-Type": "application/json; charset=utf-8",
    "Cache-Control": "no-store",
    "X-Content-Type-Options": "nosniff",
    Vary: "Origin",
  });
  const cors = corsHeaders(origin, config.allowedOrigins());
  if (cors !== null) for (const [name, value] of Object.entries(cors)) headers.set(name, value);
  if (extra) new Headers(extra).forEach((value, name) => headers.set(name, value));
  return new Response(status === 204 ? null : JSON.stringify(body), { status, headers });
}

function fail(status: number, code: string, origin: string | null, config: HandlerConfig, extra?: HeadersInit) {
  return respond(status, { error: code }, origin, config, extra);
}

// Lit le corps en s'arrêtant au-delà de la limite, sans le charger en entier.
async function readBody(request: Request): Promise<string | null> {
  const declared = request.headers.get("Content-Length");
  if (declared !== null && Number(declared) > MAX_BODY_BYTES) return null;
  const reader = request.body?.getReader();
  if (!reader) return "";
  const chunks: Uint8Array[] = [];
  let total = 0;
  for (;;) {
    const { done, value } = await reader.read();
    if (done) break;
    total += value.byteLength;
    if (total > MAX_BODY_BYTES) {
      await reader.cancel().catch(() => undefined);
      return null;
    }
    chunks.push(value);
  }
  const bytes = new Uint8Array(total);
  let offset = 0;
  for (const chunk of chunks) {
    bytes.set(chunk, offset);
    offset += chunk.byteLength;
  }
  return new TextDecoder("utf-8", { fatal: true }).decode(bytes);
}

function bearerToken(request: Request): string | null {
  const header = request.headers.get("Authorization");
  const match = header === null ? null : /^Bearer ([A-Za-z0-9._~+\/-]+=*)$/.exec(header);
  if (match === null || match[1].length > MAX_TOKEN_LENGTH) return null;
  return match[1];
}

export function createHandler(config: HandlerConfig): (request: Request) => Promise<Response> {
  return async (request) => {
    const origin = request.headers.get("Origin");
    // Une origine qui n'est pas dans la liste n'a rien à faire ici (les appels hors navigateur,
    // sans en-tête Origin, restent soumis à l'authentification).
    if (origin !== null && corsHeaders(origin, config.allowedOrigins()) === null) {
      return fail(403, "forbidden_origin", origin, config);
    }
    if (request.method === "OPTIONS") return respond(204, null, origin, config);
    if (request.method !== "POST") return fail(405, "method_not_allowed", origin, config, { Allow: "POST, OPTIONS" });

    const token = bearerToken(request);
    if (token === null) return fail(401, "unauthorized", origin, config);
    try {
      if (!(await config.authenticate(token))) return fail(401, "unauthorized", origin, config);
    } catch {
      console.error(`${config.label}: vérification du jeton impossible`);
      return fail(502, "auth_unavailable", origin, config);
    }

    let text: string | null;
    try {
      text = await readBody(request);
    } catch {
      return fail(400, "bad_request", origin, config);
    }
    if (text === null) return fail(413, "payload_too_large", origin, config);
    let input: unknown;
    try {
      input = JSON.parse(text);
    } catch {
      return fail(400, "bad_request", origin, config);
    }

    try {
      return respond(200, await config.run(input), origin, config);
    } catch (error) {
      if (error instanceof InputError) return fail(400, "bad_request", origin, config);
      // Ni le message ni la pile : celui d'un appel raté peut contenir l'URL, donc une clé.
      console.error(`${config.label}: ${error instanceof UpstreamError ? "échec amont" : "erreur interne"}`);
      return error instanceof UpstreamError
        ? fail(502, "upstream_error", origin, config)
        : fail(500, "internal_error", origin, config);
    }
  };
}
