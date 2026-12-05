import { assertEquals, assertThrows } from "jsr:@std/assert@1.0.19";
import { InputError } from "../_shared/errors.ts";
import { parseBooksInput } from "./input.ts";

Deno.test("une recherche par texte est nettoyée", () => {
  assertEquals(parseBooksInput({ query: "  La  ligne   verte " }), { kind: "query", query: "La ligne verte" });
});

Deno.test("une recherche par ISBN-13 est acceptée", () => {
  assertEquals(parseBooksInput({ isbn13: "9782811649937" }), { kind: "isbn", isbn13: "9782811649937" });
});

Deno.test("tout le reste est refusé", () => {
  const invalid: unknown[] = [
    null,
    "texte",
    [],
    {},
    { query: "ok", isbn13: "9782811649937" },
    { query: "ok", url: "https://exemple.test" },
    { url: "https://exemple.test" },
    { query: "a" },
    { query: "x".repeat(201) },
    { query: 42 },
    { query: "ligne\ncontrôle" },
    { isbn13: "2811649937" },
    { isbn13: "1234567890123" },
    { isbn13: 9782811649937 },
    { isbn13: "9782811649937 " },
  ];
  for (const input of invalid) assertThrows(() => parseBooksInput(input), InputError);
});
