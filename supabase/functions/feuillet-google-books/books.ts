import { UpstreamError } from "../_shared/errors.ts";
import { normalizeSpaces } from "../_shared/text.ts";
import { fetchJson, type FetchLike, GOOGLE_BOOKS_ORIGIN } from "../_shared/upstream.ts";
import type { BooksInput } from "./input.ts";

// Ce que la fonction renvoie pour un livre. Jamais de description : les conditions des API Google
// interdisent d'en garder une copie, et la traduction (une autre fonction) la relit à la demande.
export interface BookHit {
  id: string;
  title: string;
  authors: string[];
  publisher: string | null;
  year: number | null;
  isbn13: string | null;
  coverUrl: string | null;
}

const MAX_RESULTS = 20;
const MAX_TITLE_LENGTH = 300;
const MAX_NAME_LENGTH = 200;
const MAX_AUTHORS = 5;
const MAX_COVER_URL_LENGTH = 2000;
const ID_PATTERN = /^[A-Za-z0-9_-]{1,100}$/;
const FIELDS = "items(id,volumeInfo(title,authors,publisher,publishedDate,industryIdentifiers,imageLinks))";

// Nom du secret : lu seulement au moment de l'appel, jamais copié ailleurs.
export const API_KEY_ENV = "FEUILLET_GOOGLE_BOOKS_API_KEY";

export function buildUrl(input: BooksInput): URL {
  const url = new URL("/books/v1/volumes", GOOGLE_BOOKS_ORIGIN);
  if (input.kind === "isbn") {
    url.searchParams.set("q", `isbn:${input.isbn13}`);
  } else {
    url.searchParams.set("q", input.query);
    url.searchParams.set("langRestrict", "fr");
  }
  url.searchParams.set("printType", "books");
  url.searchParams.set("maxResults", String(MAX_RESULTS));
  url.searchParams.set("fields", FIELDS);
  return url;
}

function text(value: unknown, max: number): string | null {
  if (typeof value !== "string") return null;
  const cleaned = normalizeSpaces(value);
  return cleaned === "" ? null : [...cleaned].slice(0, max).join("");
}

// Couverture : https://books.google.com seulement (une autre origine n'est jamais proposée à l'application),
// sans l'effet de page cornée.
export function coverUrl(value: unknown): string | null {
  if (typeof value !== "string") return null;
  let url: URL;
  try {
    url = new URL(value);
  } catch {
    return null;
  }
  if (url.hostname !== "books.google.com" || url.port !== "") return null;
  url.protocol = "https:";
  url.searchParams.delete("edge");
  const result = url.toString();
  return result.length <= MAX_COVER_URL_LENGTH ? result : null;
}

function isbn13Of(identifiers: unknown): string | null {
  if (!Array.isArray(identifiers)) return null;
  for (const entry of identifiers) {
    if (entry !== null && typeof entry === "object") {
      const { type, identifier } = entry as Record<string, unknown>;
      if (type === "ISBN_13" && typeof identifier === "string" && /^(978|979)\d{10}$/.test(identifier)) return identifier;
    }
  }
  return null;
}

function toHit(item: unknown): BookHit | null {
  if (item === null || typeof item !== "object") return null;
  const { id, volumeInfo } = item as Record<string, unknown>;
  if (typeof id !== "string" || !ID_PATTERN.test(id)) return null;
  if (volumeInfo === null || typeof volumeInfo !== "object") return null;
  const info = volumeInfo as Record<string, unknown>;
  const title = text(info.title, MAX_TITLE_LENGTH);
  if (title === null) return null;
  const authors = Array.isArray(info.authors)
    ? info.authors.map((a) => text(a, MAX_NAME_LENGTH)).filter((a): a is string => a !== null).slice(0, MAX_AUTHORS)
    : [];
  const year = typeof info.publishedDate === "string" ? /^(\d{4})/.exec(info.publishedDate)?.[1] : undefined;
  const links = info.imageLinks !== null && typeof info.imageLinks === "object" ? info.imageLinks as Record<string, unknown> : {};
  return {
    id,
    title,
    authors,
    publisher: text(info.publisher, MAX_NAME_LENGTH),
    year: year === undefined ? null : Number(year),
    isbn13: isbn13Of(info.industryIdentifiers),
    coverUrl: coverUrl(links.thumbnail) ?? coverUrl(links.smallThumbnail),
  };
}

export async function searchBooks(
  input: BooksInput,
  readKey: () => string | undefined = () => Deno.env.get(API_KEY_ENV),
  fetchImpl?: FetchLike,
): Promise<{ items: BookHit[] }> {
  // L'entrée est déjà validée : seulement maintenant le secret est lu.
  const key = readKey();
  if (!key) throw new Error("clé absente");
  const body = await fetchJson(
    // La clé voyage dans un en-tête, jamais dans l'adresse (un appel raté recopie l'adresse dans son message).
    { url: buildUrl(input), method: "GET", headers: { "X-Goog-Api-Key": key, Accept: "application/json" } },
    fetchImpl,
  );
  if (body === null || typeof body !== "object") throw new UpstreamError("réponse inattendue");
  const items = (body as Record<string, unknown>).items;
  // Google omet `items` quand il n'y a aucun résultat.
  if (items === undefined) return { items: [] };
  if (!Array.isArray(items)) throw new UpstreamError("réponse inattendue");
  const hits: BookHit[] = [];
  for (const item of items) {
    const hit = toHit(item);
    if (hit !== null) hits.push(hit);
    if (hits.length >= MAX_RESULTS) break;
  }
  return { items: hits };
}
