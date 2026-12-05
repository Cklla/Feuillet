import { supabaseAuthenticator } from "../_shared/auth.ts";
import { parseAllowedOrigins } from "../_shared/cors.ts";
import { createHandler } from "../_shared/http.ts";
import { translatorFromEnv } from "../_shared/translation/translate.ts";
import { parseTranslationInput } from "./input.ts";
import { readSynopsis } from "./sources.ts";
import { translateSynopsis } from "./translate.ts";

// feuillet-traduction : synopsis anglais d'un livre (POST { source, id }) et sa traduction française.
// Le texte vient de la source (MangaBaka ou Google Books), jamais du client ; les clés restent dans la fonction.
Deno.serve(
  createHandler({
    label: "feuillet-traduction",
    allowedOrigins: () => parseAllowedOrigins(Deno.env.get("FEUILLET_ALLOWED_ORIGINS")),
    authenticate: supabaseAuthenticator(),
    run: (input) => translateSynopsis(parseTranslationInput(input), (parsed) => readSynopsis(parsed), translatorFromEnv),
  }),
);
