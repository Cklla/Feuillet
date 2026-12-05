import { assertEquals } from "jsr:@std/assert@1.0.19";
import { corsHeaders, parseAllowedOrigins } from "./cors.ts";

Deno.test("parseAllowedOrigins découpe, retire les blancs et les entrées vides", () => {
  assertEquals(parseAllowedOrigins(" https://a.example , http://localhost:4321,,"), ["https://a.example", "http://localhost:4321"]);
  assertEquals(parseAllowedOrigins(undefined), []);
  assertEquals(parseAllowedOrigins(""), []);
});

Deno.test("corsHeaders n'autorise que les origines de la liste", () => {
  const allowed = ["https://a.example"];
  assertEquals(corsHeaders("https://a.example", allowed)?.["Access-Control-Allow-Origin"], "https://a.example");
  assertEquals(corsHeaders("https://b.example", allowed), null);
  assertEquals(corsHeaders(null, allowed), null);
  assertEquals(corsHeaders("https://a.example", []), null);
});
