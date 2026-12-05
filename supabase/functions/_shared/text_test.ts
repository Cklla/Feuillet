import { assertEquals } from "jsr:@std/assert@1.0.19";
import { hasControlChars, normalizeSpaces } from "./text.ts";

Deno.test("les caractères de contrôle sont détectés", () => {
  for (const text of ["a\nb", "a\u0000b", "a\u007fb", "a\u0085b", "a b", "a b", "a\tb"]) assertEquals(hasControlChars(text), true);
  for (const text of ["", "La ligne verte", "Nausicaä — 風の谷", "emoji 😀"]) assertEquals(hasControlChars(text), false);
});

Deno.test("les espaces et caractères de contrôle sont ramenés à une espace", () => {
  assertEquals(normalizeSpaces("  Minimal \n\u0000 livre\u2028!  "), "Minimal livre !");
});
