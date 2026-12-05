import { createClient } from "jsr:@supabase/supabase-js@2.117.3";

// Résultat de auth.getUser(jeton) réduit à ce dont on a besoin.
export interface UserLookup {
  data: { user: { is_anonymous?: boolean } | null };
  error: unknown;
}

// Accepte un jeton si Supabase Auth le reconnaît et si le compte n'est pas anonyme. Toute erreur
// (jeton invalide, expiré, service injoignable) refuse : en cas de doute, on n'appelle rien.
export function createAuthenticator(
  getUser: (token: string) => Promise<UserLookup>,
): (token: string) => Promise<boolean> {
  return async (token) => {
    const { data, error } = await getUser(token);
    if (error || !data.user) return false;
    return data.user.is_anonymous !== true;
  };
}

// Clé publique du projet pour joindre Supabase Auth : la première clé publishable fournie par la
// plateforme, à défaut la clé historique. Ce n'est pas un secret.
export function pickPublicKey(publishableKeys: string | undefined, legacyAnonKey: string | undefined): string | null {
  if (publishableKeys) {
    try {
      const parsed: unknown = JSON.parse(publishableKeys);
      if (parsed !== null && typeof parsed === "object") {
        const keys = parsed as Record<string, unknown>;
        const preferred = keys["default"];
        if (typeof preferred === "string" && preferred !== "") return preferred;
        for (const value of Object.values(keys)) {
          if (typeof value === "string" && value !== "") return value;
        }
      }
    } catch {
      // Valeur illisible : on retombe sur la clé historique.
    }
  }
  return legacyAnonKey ? legacyAnonKey : null;
}

// Vérification réelle auprès de Supabase Auth. SUPABASE_URL et les clés sont posées par la
// plateforme dans l'environnement de la fonction : aucune adresse ne vient du client.
export function supabaseAuthenticator(): (token: string) => Promise<boolean> {
  let client: ReturnType<typeof createClient> | null = null;
  return createAuthenticator((token) => {
    if (client === null) {
      const url = Deno.env.get("SUPABASE_URL");
      const key = pickPublicKey(Deno.env.get("SUPABASE_PUBLISHABLE_KEYS"), Deno.env.get("SUPABASE_ANON_KEY"));
      if (!url || !key) throw new Error("environnement Supabase incomplet");
      client = createClient(url, key, { auth: { persistSession: false, autoRefreshToken: false } });
    }
    return client.auth.getUser(token);
  });
}
