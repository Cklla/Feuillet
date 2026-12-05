// Origines autorisées : le secret FEUILLET_ALLOWED_ORIGINS, séparées par des virgules, comparées
// telles quelles (aucun joker). Une origine absente de la liste ne reçoit aucun en-tête CORS.
export function parseAllowedOrigins(value: string | undefined): string[] {
  return (value ?? "")
    .split(",")
    .map((origin) => origin.trim())
    .filter((origin) => origin !== "");
}

// En-têtes CORS pour cette origine, ou `null` si elle n'est pas autorisée. `Vary: Origin` accompagne
// toujours la réponse (voir http.ts), puisqu'elle dépend de l'origine de la requête.
export function corsHeaders(origin: string | null, allowed: readonly string[]): Record<string, string> | null {
  if (origin === null || !allowed.includes(origin)) return null;
  return {
    "Access-Control-Allow-Origin": origin,
    "Access-Control-Allow-Methods": "POST, OPTIONS",
    "Access-Control-Allow-Headers": "authorization, apikey, content-type, x-client-info",
    "Access-Control-Max-Age": "600",
  };
}
