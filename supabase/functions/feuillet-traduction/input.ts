import { InputError } from "../_shared/errors.ts";

export type TranslationInput =
  | { source: "MANGABAKA"; id: number }
  | { source: "GOOGLE_BOOKS"; id: string };

const MAX_MANGABAKA_ID = 9_999_999_999;
const GOOGLE_BOOKS_ID = /^[A-Za-z0-9_-]{1,100}$/;

// Entrée : { source, id } et rien d'autre. Le client n'envoie jamais de texte : la fonction relit
// elle-même le synopsis à la source, elle ne peut donc pas servir de relais vers l'API de traduction.
export function parseTranslationInput(input: unknown): TranslationInput {
  if (input === null || typeof input !== "object" || Array.isArray(input)) throw new InputError("corps invalide");
  const body = input as Record<string, unknown>;
  if (Object.keys(body).some((key) => key !== "source" && key !== "id")) throw new InputError("champs inattendus");
  if (body.source === "MANGABAKA") {
    const id = body.id;
    if (typeof id !== "number" || !Number.isSafeInteger(id) || id < 1 || id > MAX_MANGABAKA_ID) throw new InputError("id invalide");
    return { source: "MANGABAKA", id };
  }
  if (body.source === "GOOGLE_BOOKS") {
    const id = body.id;
    if (typeof id !== "string" || !GOOGLE_BOOKS_ID.test(id)) throw new InputError("id invalide");
    return { source: "GOOGLE_BOOKS", id };
  }
  throw new InputError("source invalide");
}
