import { supabaseAuthenticator } from "../_shared/auth.ts";
import { parseAllowedOrigins } from "../_shared/cors.ts";
import { createHandler } from "../_shared/http.ts";
import { searchBooks } from "./books.ts";
import { parseBooksInput } from "./input.ts";

// feuillet-google-books : recherche Google Books en repli de la BnF, et couverture d'un roman par ISBN
// (POST { query } ou { isbn13 }). La clé de l'API reste dans la fonction.
Deno.serve(
  createHandler({
    label: "feuillet-google-books",
    allowedOrigins: () => parseAllowedOrigins(Deno.env.get("FEUILLET_ALLOWED_ORIGINS")),
    authenticate: supabaseAuthenticator(),
    run: (input) => searchBooks(parseBooksInput(input)),
  }),
);
