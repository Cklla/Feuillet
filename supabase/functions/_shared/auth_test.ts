import { assertEquals } from "jsr:@std/assert@1.0.19";
import { createAuthenticator, pickPublicKey } from "./auth.ts";

Deno.test("un compte connu et non anonyme est accepté", async () => {
  const authenticate = createAuthenticator(() => Promise.resolve({ data: { user: { is_anonymous: false } }, error: null }));
  assertEquals(await authenticate("jeton"), true);
  const withoutFlag = createAuthenticator(() => Promise.resolve({ data: { user: {} }, error: null }));
  assertEquals(await withoutFlag("jeton"), true);
});

Deno.test("un compte anonyme est refusé", async () => {
  const authenticate = createAuthenticator(() => Promise.resolve({ data: { user: { is_anonymous: true } }, error: null }));
  assertEquals(await authenticate("jeton"), false);
});

Deno.test("jeton inconnu, erreur d'Auth ou absence d'utilisateur : refusé", async () => {
  assertEquals(await createAuthenticator(() => Promise.resolve({ data: { user: null }, error: null }))("j"), false);
  assertEquals(await createAuthenticator(() => Promise.resolve({ data: { user: { is_anonymous: false } }, error: new Error("invalide") }))("j"), false);
});

Deno.test("le jeton est transmis tel quel à la vérification", async () => {
  const seen: string[] = [];
  const authenticate = createAuthenticator((token) => {
    seen.push(token);
    return Promise.resolve({ data: { user: null }, error: null });
  });
  await authenticate("abc.def.ghi");
  assertEquals(seen, ["abc.def.ghi"]);
});

Deno.test("pickPublicKey préfère la clé « default », puis la première clé, puis la clé historique", () => {
  assertEquals(pickPublicKey('{"other":"sb_publishable_b","default":"sb_publishable_a"}', "legacy"), "sb_publishable_a");
  assertEquals(pickPublicKey('{"web":"sb_publishable_w"}', "legacy"), "sb_publishable_w");
  assertEquals(pickPublicKey(undefined, "legacy"), "legacy");
  assertEquals(pickPublicKey("pas du json", "legacy"), "legacy");
  assertEquals(pickPublicKey('{"default":""}', undefined), null);
  assertEquals(pickPublicKey(undefined, undefined), null);
});
