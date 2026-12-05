import { assertEquals, assertRejects } from "jsr:@std/assert@1.0.19";
import { UpstreamError } from "./errors.ts";
import { fetchJson, UpstreamRateLimited } from "./upstream.ts";

Deno.test("fetchJson refuse toute destination hors des API autorisées, sans appeler fetch", async () => {
  let called = false;
  const fetchImpl = () => {
    called = true;
    return Promise.resolve(Response.json({}));
  };
  for (const url of [
    "https://exemple.org/v4/games",
    "https://api.rawg.io/api/games",
    "http://www.googleapis.com/v4/games",
    "https://www.googleapis.com.evil.example/x",
    "https://www.googleapis.com:8443/x",
    "https://user@evil.example/",
    "https://169.254.169.254/latest/meta-data",
  ]) {
    await assertRejects(() => fetchJson({ url: new URL(url), method: "GET" }, fetchImpl), UpstreamError);
  }
  assertEquals(called, false);
});

Deno.test("fetchJson refuse les redirections et borne la durée de l'appel", async () => {
  let seen: RequestInit | null = null;
  await fetchJson({ url: new URL("https://www.googleapis.com/books/v1/volumes"), method: "GET" }, (_url, init) => {
    seen = init;
    return Promise.resolve(Response.json({ ok: 1 }));
  });
  assertEquals(seen!.redirect, "error");
  assertEquals(seen!.signal instanceof AbortSignal, true);
});

Deno.test("fetchJson : erreur réseau, statut d'erreur ou corps illisible deviennent une UpstreamError sans détail", async () => {
  const url = new URL("https://www.googleapis.com/books/v1/volumes?key=CLE-SECRETE");
  const failures: Array<() => Promise<Response>> = [
    () => Promise.reject(new TypeError("error sending request for url (https://www.googleapis.com/books/v1/volumes?key=CLE-SECRETE)")),
    () => Promise.resolve(new Response('{"detail":"quota CLE-SECRETE"}', { status: 429 })),
    () => Promise.resolve(new Response("pas du json", { status: 200 })),
    () => Promise.resolve(new Response("x".repeat(2_000_001), { status: 200 })),
  ];
  for (const failure of failures) {
    const error = await assertRejects(() => fetchJson({ url, method: "GET" }, failure), UpstreamError);
    assertEquals(error.message.includes("CLE-SECRETE"), false);
  }
});

Deno.test("fetchJson distingue un 429 amont (débit dépassé) sans cesser d'être une UpstreamError ni en révéler le corps", async () => {
  const error = await assertRejects(
    () =>
      fetchJson(
        { url: new URL("https://www.googleapis.com/books/v1/volumes"), method: "POST" },
        () => Promise.resolve(new Response('{"message":"Too Many Requests CLE-SECRETE"}', { status: 429 })),
      ),
    UpstreamError,
  );
  assertEquals(error instanceof UpstreamRateLimited, true);
  assertEquals(error.message.includes("CLE-SECRETE"), false);
});

Deno.test("fetchJson applique le délai propre à l'appel et refuse de suivre une redirection", async () => {
  let seen: RequestInit | null = null;
  await fetchJson({ url: new URL("https://www.googleapis.com/books/v1/volumes"), method: "GET", timeoutMs: 30_000 }, (_url, init) => {
    seen = init;
    return Promise.resolve(Response.json({ ok: 1 }));
  });
  assertEquals(seen!.redirect, "error");
});

Deno.test("fetchJson accepte MangaBaka et l'API de traduction, et refuse leurs sous-domaines et autres ports", async () => {
  const ok = () => Promise.resolve(Response.json({ ok: 1 }));
  await fetchJson({ url: new URL("https://api.mangabaka.org/v2/series/1"), method: "GET" }, ok);
  await fetchJson({ url: new URL("https://api.anthropic.com/v1/messages"), method: "POST" }, ok);
  for (const url of ["https://api.mangabaka.org.evil.example/", "https://evil.api.anthropic.com/", "https://api.anthropic.com:444/", "http://api.mangabaka.org/"]) {
    await assertRejects(() => fetchJson({ url: new URL(url), method: "GET" }, ok), UpstreamError);
  }
});
