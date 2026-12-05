import { assertEquals, assertRejects } from "jsr:@std/assert@1.0.19";
import { UpstreamError } from "../_shared/errors.ts";
import { readSynopsis } from "./sources.ts";

const KEY = "FAUSSE-CLE-DE-TEST";

function fetchReturning(body: unknown, status = 200) {
  const seen: { url: string; init: RequestInit }[] = [];
  const impl = (url: string, init: RequestInit) => {
    seen.push({ url, init });
    return Promise.resolve(new Response(JSON.stringify(body), { status }));
  };
  return { impl, seen };
}

Deno.test("MangaBaka : lit la série par identifiant, retire le HTML et ne garde que le texte", async () => {
  const { impl, seen } = fetchReturning({
    status: 200,
    data: { id: 8312, description: "Deux frères.<br>Un <i>vœu</i> &amp; un prix.\n\n*Source: VIZ Media, Vol. 1*" },
  });
  const result = await readSynopsis({ source: "MANGABAKA", id: 8312 }, { fetchImpl: impl });
  assertEquals(result, { text: "Deux frères.\nUn vœu & un prix.\n\n*Source: VIZ Media, Vol. 1*", language: null });
  assertEquals(seen.length, 1);
  assertEquals(seen[0].url, "https://api.mangabaka.org/v2/series/8312");
  assertEquals(seen[0].init.method, "GET");
  assertEquals(seen[0].init.redirect, "error");
});

Deno.test("MangaBaka : description absente, nulle ou vide = pas de synopsis (définitif)", async () => {
  for (const data of [{ id: 1 }, { id: 1, description: null }, { id: 1, description: "  <br> " }, { id: 1, description: "" }]) {
    const { impl } = fetchReturning({ status: 200, data });
    assertEquals(await readSynopsis({ source: "MANGABAKA", id: 1 }, { fetchImpl: impl }), { text: null, language: null });
  }
});

Deno.test("MangaBaka : série introuvable (404) ou réponse sans `data` = erreur amont, jamais « pas de synopsis »", async () => {
  await assertRejects(
    () => readSynopsis({ source: "MANGABAKA", id: 9 }, { fetchImpl: fetchReturning({ status: 404, message: "NOT_FOUND" }, 404).impl }),
    UpstreamError,
  );
  for (const body of [{ status: 200 }, { status: 200, data: "texte" }, [], null]) {
    await assertRejects(() => readSynopsis({ source: "MANGABAKA", id: 9 }, { fetchImpl: fetchReturning(body).impl }), UpstreamError);
  }
});

Deno.test("Google Books : champs réduits, clé dans un en-tête et jamais dans l'adresse", async () => {
  const { impl, seen } = fetchReturning({ volumeInfo: { description: "<p>Un roman.</p><p>Une suite.</p>", language: "en" } });
  const result = await readSynopsis({ source: "GOOGLE_BOOKS", id: "abc_DEF-123" }, { fetchImpl: impl, googleBooksKey: () => KEY });
  assertEquals(result, { text: "Un roman.\n\nUne suite.", language: "en" });
  const url = new URL(seen[0].url);
  assertEquals(url.origin + url.pathname, "https://www.googleapis.com/books/v1/volumes/abc_DEF-123");
  assertEquals(url.searchParams.get("fields"), "volumeInfo(description,language)");
  assertEquals(seen[0].url.includes(KEY), false);
  assertEquals((seen[0].init.headers as Record<string, string>)["X-Goog-Api-Key"], KEY);
});

Deno.test("Google Books : sans description, ou langue illisible", async () => {
  assertEquals(
    await readSynopsis({ source: "GOOGLE_BOOKS", id: "x" }, { fetchImpl: fetchReturning({ volumeInfo: { language: "fr" } }).impl, googleBooksKey: () => KEY }),
    { text: null, language: "fr" },
  );
  assertEquals(
    await readSynopsis({ source: "GOOGLE_BOOKS", id: "x" }, {
      fetchImpl: fetchReturning({ volumeInfo: { description: "Texte", language: "<script>" } }).impl,
      googleBooksKey: () => KEY,
    }),
    { text: "Texte", language: null },
  );
});

Deno.test("Google Books : clé absente = erreur sans appel réseau", async () => {
  const { impl, seen } = fetchReturning({});
  await assertRejects(() => readSynopsis({ source: "GOOGLE_BOOKS", id: "x" }, { fetchImpl: impl, googleBooksKey: () => undefined }), UpstreamError);
  assertEquals(seen.length, 0);
});

Deno.test("MangaBaka : une série fusionnée est une erreur amont, jamais « pas de synopsis »", async () => {
  for (const mergedWith of [8312, "8312", 0]) {
    const { impl } = fetchReturning({ status: 200, data: { id: 1, description: null, merged_with: mergedWith } });
    await assertRejects(() => readSynopsis({ source: "MANGABAKA", id: 1 }, { fetchImpl: impl }), UpstreamError);
  }
  // `merged_with: null` est l'état normal d'une série qui n'a pas été fusionnée.
  const { impl } = fetchReturning({ status: 200, data: { id: 1, description: "Un texte.", merged_with: null } });
  assertEquals(await readSynopsis({ source: "MANGABAKA", id: 1 }, { fetchImpl: impl }), { text: "Un texte.", language: null });
});
