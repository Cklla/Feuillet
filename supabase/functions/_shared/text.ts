// Caractères de contrôle (C0, DEL, C1) et séparateurs de ligne ou de paragraphe Unicode : ils n'ont
// rien à faire dans un titre ni dans une requête de recherche.
export function isControl(codePoint: number): boolean {
  return codePoint <= 0x1f || (codePoint >= 0x7f && codePoint <= 0x9f) || codePoint === 0x2028 || codePoint === 0x2029;
}

export function hasControlChars(text: string): boolean {
  for (const char of text) if (isControl(char.codePointAt(0)!)) return true;
  return false;
}

// Remplace chaque caractère de contrôle par une espace, puis ramène les espaces multiples à une seule.
export function normalizeSpaces(text: string): string {
  let result = "";
  for (const char of text) result += isControl(char.codePointAt(0)!) ? " " : char;
  return result.replace(/\s+/g, " ").trim();
}

// Coupe à `count` unités UTF-16 au plus, comme `String.take` de Kotlin. Si la coupe tombe entre les
// deux moitiés d'un caractère hors plan de base, la moitié orpheline est retirée : un JSON qui en
// contiendrait une serait refusé par PostgreSQL.
export function takeChars(text: string, count: number): string {
  if (text.length <= count) return text;
  const cut = text.slice(0, count);
  const last = cut.charCodeAt(cut.length - 1);
  return last >= 0xd800 && last <= 0xdbff ? cut.slice(0, -1) : cut;
}

// Nombre de points de code, comme `char_length` de PostgreSQL.
export function codePointLength(text: string): number {
  let count = 0;
  for (const _ of text) count += 1;
  return count;
}

const NAMED_ENTITIES: Record<string, string> = {
  amp: "&",
  lt: "<",
  gt: ">",
  quot: '"',
  apos: "'",
  nbsp: " ",
};

function decodeEntity(match: string, body: string): string {
  const named = NAMED_ENTITIES[body.toLowerCase()];
  if (named !== undefined) return named;
  const code = /^#x([0-9a-f]+)$/i.exec(body) ? parseInt(body.slice(2), 16) : /^#(\d+)$/.exec(body) ? parseInt(body.slice(1), 10) : NaN;
  if (!Number.isInteger(code) || code < 0x20 || code > 0x10ffff || (code >= 0xd800 && code <= 0xdfff)) return match;
  return String.fromCodePoint(code);
}

// Texte brut d'un synopsis venu d'une source : balises retirées (les sauts de ligne HTML deviennent des
// sauts de ligne), entités décodées une seule fois, caractères de contrôle remplacés, paragraphes
// conservés. Rien n'est interprété : le résultat est une simple chaîne.
export function plainText(html: string): string {
  const withBreaks = html.replace(/<\s*br\s*\/?>/gi, "\n").replace(/<\s*\/\s*(p|div|li)\s*>/gi, "\n\n");
  const withoutTags = withBreaks.replace(/<[^>]*>/g, "");
  const decoded = withoutTags.replace(/&(#x[0-9a-f]+|#\d+|[a-z]+);/gi, decodeEntity);
  let result = "";
  for (const char of decoded) {
    const code = char.codePointAt(0)!;
    result += char === "\n" ? "\n" : isControl(code) ? " " : char;
  }
  return result
    .split("\n")
    .map((line) => line.replace(/[ \t ]+/g, " ").trim())
    .join("\n")
    .replace(/\n{3,}/g, "\n\n")
    .trim();
}
