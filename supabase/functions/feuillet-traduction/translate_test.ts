import { assertEquals, assertRejects } from "jsr:@std/assert@1.0.19";
import { UpstreamError } from "../_shared/errors.ts";
import { TRANSLATION_MODEL, type Translator } from "../_shared/translation/translate.ts";
import type { TranslationInput } from "./input.ts";
import type { SourceSynopsis } from "./sources.ts";
import { translateSynopsis } from "./translate.ts";

const MANGA: TranslationInput = { source: "MANGABAKA", id: 1 };
const reading = (synopsis: SourceSynopsis) => () => Promise.resolve(synopsis);

function spyTranslator(result = "Traduction.") {
  const calls: string[] = [];
  const translator: Translator = (source) => {
    calls.push(source);
    return Promise.resolve(result);
  };
  return { calls, factory: () => translator };
}

Deno.test("traduit le synopsis lu à la source et renvoie l'original, la traduction et le modèle", async () => {
  const { calls, factory } = spyTranslator("Deux frères.");
  const result = await translateSynopsis(MANGA, reading({ text: "Two brothers.", language: null }), factory);
  assertEquals(result, { original: "Two brothers.", translated: "Deux frères.", model: TRANSLATION_MODEL });
  assertEquals(calls, ["Two brothers."]);
});

Deno.test("sans synopsis à la source : original nul, aucune traduction demandée, aucune clé lue", async () => {
  let factoryCalled = false;
  const result = await translateSynopsis(MANGA, reading({ text: null, language: null }), () => {
    factoryCalled = true;
    return () => Promise.resolve("x");
  });
  assertEquals(result, { original: null, translated: null, model: null });
  assertEquals(factoryCalled, false);
});

Deno.test("un résumé Google Books déjà en français n'est pas traduit", async () => {
  const { calls, factory } = spyTranslator();
  const result = await translateSynopsis(
    { source: "GOOGLE_BOOKS", id: "x" },
    reading({ text: "Un résumé français.", language: "fr" }),
    factory,
  );
  assertEquals(result, { original: "Un résumé français.", translated: "Un résumé français.", model: null });
  assertEquals(calls, []);
});

Deno.test("la langue « fr-CA » compte comme du français, « fra » ou « en » non", async () => {
  for (const [language, called] of [["fr-CA", 0], ["en", 1], ["fra", 1]] as const) {
    const { calls, factory } = spyTranslator();
    await translateSynopsis({ source: "GOOGLE_BOOKS", id: "x" }, reading({ text: "Texte.", language }), factory);
    assertEquals(calls.length, called, language);
  }
});

Deno.test("un synopsis trop long est coupé à une fin de phrase avant l'envoi", async () => {
  const { calls, factory } = spyTranslator("a".repeat(2400));
  const long = "Une phrase assez longue pour remplir le texte. ".repeat(200);
  const result = await translateSynopsis(MANGA, reading({ text: long, language: null }), factory);
  assertEquals(calls[0].length <= 4000, true);
  assertEquals(calls[0].endsWith("."), true);
  assertEquals(result.original, calls[0]);
});

Deno.test("une panne de la source ou de la traduction remonte telle quelle, sans réponse partielle", async () => {
  await assertRejects(
    () => translateSynopsis(MANGA, () => Promise.reject(new UpstreamError("source")), spyTranslator().factory),
    UpstreamError,
  );
  await assertRejects(
    () => translateSynopsis(MANGA, reading({ text: "Text.", language: null }), () => () => Promise.reject(new UpstreamError("api"))),
    UpstreamError,
  );
});
