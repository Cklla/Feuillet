import { assertEquals, assertRejects } from "jsr:@std/assert@1.0.19";
import { UpstreamError } from "../_shared/errors.ts";
import { UpstreamRateLimited } from "../_shared/upstream.ts";
import { buildUrl, coverUrl, searchBooks } from "./books.ts";

const KEY = "FAUSSE-CLE-DE-TEST";

// Forme de la réponse décrite par la documentation de l'API (volumes.list).
const RESPONSE = {
  items: [
    {
      id: "abc_DEF-123",
      volumeInfo: {
        title: "La Ligne verte",
        authors: ["Stephen King"],
        publisher: "Librio",
        publishedDate: "2010-05-01",
        description: "Texte qui ne doit jamais ressortir.",
        industryIdentifiers: [{ type: "ISBN_10", identifier: "2290016373" }, { type: "ISBN_13", identifier: "9782290016374" }],
        imageLinks: { thumbnail: "http://books.google.com/books/content?id=abc_DEF-123&printsec=frontcover&img=1&zoom=1&edge=curl&source=gbs_api" },
      },
    },
    { id: "sans-titre", volumeInfo: { authors: ["Quelqu'un"] } },
    { id: "id invalide !", volumeInfo: { title: "Id refusé" } },
    "pas un objet",
    { id: "minimal", volumeInfo: { title: "  Minimal \n livre " } },
  ],
};

function fetchReturning(body: unknown, status = 200) {
  const seen: { url: string; init: RequestInit }[] = [];
  const impl = (url: string, init: RequestInit) => {
    seen.push({ url, init });
    return Promise.resolve(new Response(JSON.stringify(body), { status }));
  };
  return { impl, seen };
}

Deno.test("la recherche par texte demande des livres en français et envoie la clé dans un en-tête", async () => {
  const { impl, seen } = fetchReturning(RESPONSE);
  await searchBooks({ kind: "query", query: "ligne verte" }, () => KEY, impl);
  const url = new URL(seen[0].url);
  assertEquals(url.origin, "https://www.googleapis.com");
  assertEquals(url.pathname, "/books/v1/volumes");
  assertEquals(url.searchParams.get("q"), "ligne verte");
  assertEquals(url.searchParams.get("langRestrict"), "fr");
  assertEquals(url.searchParams.get("printType"), "books");
  assertEquals((seen[0].init.headers as Record<string, string>)["X-Goog-Api-Key"], KEY);
  assertEquals(seen[0].url.includes(KEY), false);
  assertEquals(seen[0].init.redirect, "error");
});

Deno.test("la recherche par ISBN n'impose pas la langue", () => {
  const url = buildUrl({ kind: "isbn", isbn13: "9782811649937" });
  assertEquals(url.searchParams.get("q"), "isbn:9782811649937");
  assertEquals(url.searchParams.has("langRestrict"), false);
});

Deno.test("les résultats sont réduits, nettoyés, et ne portent ni description ni clé", async () => {
  const { impl } = fetchReturning(RESPONSE);
  const result = await searchBooks({ kind: "query", query: "ligne verte" }, () => KEY, impl);
  assertEquals(result.items.map((i) => i.id), ["abc_DEF-123", "minimal"]);
  assertEquals(result.items[0], {
    id: "abc_DEF-123",
    title: "La Ligne verte",
    authors: ["Stephen King"],
    publisher: "Librio",
    year: 2010,
    isbn13: "9782290016374",
    coverUrl: "https://books.google.com/books/content?id=abc_DEF-123&printsec=frontcover&img=1&zoom=1&source=gbs_api",
  });
  assertEquals(result.items[1].title, "Minimal livre");
  assertEquals(result.items[1].coverUrl, null);
  const serialized = JSON.stringify(result);
  assertEquals(serialized.includes("Texte qui ne doit jamais ressortir"), false);
  assertEquals(serialized.includes(KEY), false);
});

Deno.test("une réponse sans items est une liste vide", async () => {
  const { impl } = fetchReturning({ totalItems: 0 });
  assertEquals(await searchBooks({ kind: "query", query: "introuvable" }, () => KEY, impl), { items: [] });
});

Deno.test("la liste est bornée", async () => {
  const items = Array.from({ length: 60 }, (_, i) => ({ id: `id${i}`, volumeInfo: { title: `Livre ${i}` } }));
  const { impl } = fetchReturning({ items });
  assertEquals((await searchBooks({ kind: "query", query: "livre" }, () => KEY, impl)).items.length, 20);
});

Deno.test("sans clé la fonction échoue avant tout appel", async () => {
  let called = false;
  await assertRejects(
    () => searchBooks({ kind: "query", query: "livre" }, () => undefined, () => {
      called = true;
      return Promise.resolve(Response.json({}));
    }),
  );
  assertEquals(called, false);
});

Deno.test("un quota dépassé ou une erreur amont ne révèlent ni la clé ni le corps", async () => {
  for (const status of [400, 403, 429, 500]) {
    const { impl } = fetchReturning({ error: { message: `Clé ${KEY} refusée` } }, status);
    const error = await assertRejects(() => searchBooks({ kind: "query", query: "livre" }, () => KEY, impl), UpstreamError);
    assertEquals(error.message.includes(KEY), false);
    assertEquals(error instanceof UpstreamRateLimited, status === 429);
  }
});

Deno.test("une réponse qui n'est pas la forme attendue est une erreur amont", async () => {
  for (const body of [null, "texte", { items: "pas une liste" }]) {
    const { impl } = fetchReturning(body);
    await assertRejects(() => searchBooks({ kind: "query", query: "livre" }, () => KEY, impl), UpstreamError);
  }
});

Deno.test("seule une couverture de books.google.com est proposée, en https", () => {
  assertEquals(coverUrl("http://books.google.com/books/content?id=x&zoom=1"), "https://books.google.com/books/content?id=x&zoom=1");
  assertEquals(coverUrl("https://books.google.com/books/content?id=x&edge=curl"), "https://books.google.com/books/content?id=x");
  for (const bad of [
    "https://evil.example/c.jpg",
    "https://books.google.com.evil.example/c.jpg",
    "https://books.google.com:8443/c.jpg",
    "javascript:alert(1)",
    "pas une adresse",
    42,
    undefined,
  ]) assertEquals(coverUrl(bad), null);
});
