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
