import { InputError } from "../_shared/errors.ts";
import { hasControlChars } from "../_shared/text.ts";

export type BooksInput = { kind: "query"; query: string } | { kind: "isbn"; isbn13: string };

const MIN_QUERY_LENGTH = 2;
const MAX_QUERY_LENGTH = 200;
const ISBN13 = /^(978|979)\d{10}$/;

// Entrée : { query } ou { isbn13 }, l'un des deux et rien d'autre. Le texte cherché reste une simple
// chaîne de recherche : la fonction ne relaie aucune adresse ni aucun autre paramètre du client.
export function parseBooksInput(input: unknown): BooksInput {
  if (input === null || typeof input !== "object" || Array.isArray(input)) throw new InputError("corps invalide");
  const body = input as Record<string, unknown>;
  const keys = Object.keys(body);
  if (keys.length !== 1) throw new InputError("un seul champ attendu");
  if (keys[0] === "query") {
    const query = body.query;
    if (typeof query !== "string" || hasControlChars(query)) throw new InputError("query invalide");
    const text = query.trim().replace(/\s+/g, " ");
    if (text.length < MIN_QUERY_LENGTH || text.length > MAX_QUERY_LENGTH) throw new InputError("query invalide");
    return { kind: "query", query: text };
  }
  if (keys[0] === "isbn13") {
    const isbn = body.isbn13;
    if (typeof isbn !== "string" || !ISBN13.test(isbn)) throw new InputError("isbn13 invalide");
    return { kind: "isbn", isbn13: isbn };
  }
  throw new InputError("champ inattendu");
}
