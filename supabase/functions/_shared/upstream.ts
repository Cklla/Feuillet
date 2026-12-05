import { UpstreamError } from "./errors.ts";

// Les seules origines que les fonctions appellent. Les URL sont construites par le code, jamais
// reprises d'une valeur du client ; ce contrôle garantit qu'aucun chemin du code ne pourrait en
// viser une autre (pas de proxy ouvert).
export const GOOGLE_BOOKS_ORIGIN = "https://www.googleapis.com";
export const MANGABAKA_ORIGIN = "https://api.mangabaka.org";
export const TRANSLATION_ORIGIN = "https://api.anthropic.com";
const ALLOWED_ORIGINS: ReadonlySet<string> = new Set([GOOGLE_BOOKS_ORIGIN, MANGABAKA_ORIGIN, TRANSLATION_ORIGIN]);

export const UPSTREAM_TIMEOUT_MS = 8_000;
// Plafond de lecture d'une réponse amont : très au-dessus d'une réponse réelle.
const MAX_RESPONSE_BYTES = 2_000_000;

export type FetchLike = (input: string, init: RequestInit) => Promise<Response>;

export interface JsonRequest {
  url: URL;
  method: "GET" | "POST";
  headers?: Record<string, string>;
  body?: string;
  // Délai propre à l'appel (une traduction est plus longue qu'une recherche).
  timeoutMs?: number;
}

// Appel d'une API amont qui répond en JSON. Toute erreur devient une UpstreamError sans message :
// celui d'un `fetch` raté contient l'URL complète de la requête. Rien n'est jamais
// journalisé ni renvoyé de ce qui vient de l'amont (message, en-têtes, corps).
export async function fetchJson(
  request: JsonRequest,
  fetchImpl: FetchLike = fetch,
): Promise<unknown> {
  if (!ALLOWED_ORIGINS.has(request.url.origin) || request.url.protocol !== "https:") {
    throw new UpstreamError("destination refusée");
  }
  let response: Response;
  try {
    response = await fetchImpl(request.url.toString(), {
      method: request.method,
      headers: request.headers,
      body: request.body,
      // Une redirection pourrait mener hors de la liste ci-dessus.
      redirect: "error",
      signal: AbortSignal.timeout(request.timeoutMs ?? UPSTREAM_TIMEOUT_MS),
    });
  } catch {
    throw new UpstreamError("appel amont impossible");
  }
  if (response.status === 429) {
    await response.body?.cancel().catch(() => undefined);
    throw new UpstreamRateLimited();
  }
  if (!response.ok) {
    await response.body?.cancel().catch(() => undefined);
    throw new UpstreamError("statut amont refusé");
  }
  try {
    const text = await readLimited(response, MAX_RESPONSE_BYTES);
    return JSON.parse(text);
  } catch {
    throw new UpstreamError("réponse amont illisible");
  }
}

// Réponse 429 d'une API amont (quota dépassé) : distinguée pour qu'un
// appelant puisse retenter une fois après une pause. Sans cela, c'est une erreur amont générique :
// le client ne voit jamais ce que l'amont a répondu.
export class UpstreamRateLimited extends UpstreamError {}

async function readLimited(response: Response, maxBytes: number): Promise<string> {
  const reader = response.body?.getReader();
  if (!reader) return "";
  const decoder = new TextDecoder();
  let text = "";
  let total = 0;
  for (;;) {
    const { done, value } = await reader.read();
    if (done) break;
    total += value.byteLength;
    if (total > maxBytes) {
      await reader.cancel().catch(() => undefined);
      throw new Error("réponse trop grande");
    }
    text += decoder.decode(value, { stream: true });
  }
  return text + decoder.decode();
}
