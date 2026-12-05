import { UpstreamError } from "../_shared/errors.ts";
import { plainText } from "../_shared/text.ts";
import { fetchJson, type FetchLike, GOOGLE_BOOKS_ORIGIN, MANGABAKA_ORIGIN } from "../_shared/upstream.ts";
import type { TranslationInput } from "./input.ts";

// Même secret que la fonction de recherche Google Books : lu seulement au moment de l'appel.
const GOOGLE_BOOKS_KEY_ENV = "FEUILLET_GOOGLE_BOOKS_API_KEY";

// Synopsis relu à la source, déjà débarrassé de son HTML. `text` vaut `null` quand la source n'en
// a pas : c'est une réponse définitive, rien n'est alors traduit.
export interface SourceSynopsis {
  text: string | null;
  // Langue déclarée par la source, quand elle en donne une (Google Books).
  language: string | null;
}

export interface SourceReaders {
  fetchImpl?: FetchLike;
  googleBooksKey?: () => string | undefined;
}

function cleaned(value: unknown): string | null {
  if (typeof value !== "string") return null;
  const text = plainText(value);
  return text === "" ? null : text;
}

function object(value: unknown): Record<string, unknown> {
  if (value === null || typeof value !== "object" || Array.isArray(value)) throw new UpstreamError("réponse inattendue");
  return value as Record<string, unknown>;
}

// MangaBaka : GET /v2/series/{id}, la série est sous `data`. Une série absente (404) ou fusionnée
// est une erreur amont : on ne conclut jamais « pas de synopsis » sur une réponse que l'on ne comprend pas.
async function fromMangaBaka(id: number, readers: SourceReaders): Promise<SourceSynopsis> {
  const body = object(await fetchJson(
    { url: new URL(`/v2/series/${id}`, MANGABAKA_ORIGIN), method: "GET", headers: { Accept: "application/json" } },
    readers.fetchImpl,
  ));
  const series = object(body.data);
  // Une série fusionnée renvoie vers une autre : sa description n'est pas fiable, et « pas de synopsis »
  // serait enregistré pour toujours. C'est une erreur amont, le client réessaiera plus tard.
  if (series.merged_with !== null && series.merged_with !== undefined) throw new UpstreamError("série fusionnée");
  return { text: cleaned(series.description), language: null };
}

// Google Books : GET /books/v1/volumes/{id}, champs réduits à la description et à la langue. La clé
// voyage dans un en-tête, jamais dans l'adresse.
async function fromGoogleBooks(id: string, readers: SourceReaders): Promise<SourceSynopsis> {
  const key = (readers.googleBooksKey ?? (() => Deno.env.get(GOOGLE_BOOKS_KEY_ENV)))();
  if (!key) throw new UpstreamError("clé absente");
  const url = new URL(`/books/v1/volumes/${encodeURIComponent(id)}`, GOOGLE_BOOKS_ORIGIN);
  url.searchParams.set("fields", "volumeInfo(description,language)");
  const body = object(await fetchJson(
    { url, method: "GET", headers: { "X-Goog-Api-Key": key, Accept: "application/json" } },
    readers.fetchImpl,
  ));
  const info = object(body.volumeInfo);
  const language = typeof info.language === "string" && /^[a-z]{2,3}(-[A-Za-z0-9]{2,8})?$/.test(info.language) ? info.language : null;
  return { text: cleaned(info.description), language };
}

export function readSynopsis(input: TranslationInput, readers: SourceReaders = {}): Promise<SourceSynopsis> {
  return input.source === "MANGABAKA" ? fromMangaBaka(input.id, readers) : fromGoogleBooks(input.id, readers);
}
