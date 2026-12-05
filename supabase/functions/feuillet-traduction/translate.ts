import { prepareSource, TRANSLATION_MODEL, type Translator } from "../_shared/translation/translate.ts";
import type { TranslationInput } from "./input.ts";
import type { SourceSynopsis } from "./sources.ts";

export interface SynopsisTranslation {
  // Texte réellement traduit (au plus 4000 caractères, coupé à une fin de phrase), ou `null` si la
  // source n'a pas de synopsis : c'est définitif, rien n'est alors traduit.
  original: string | null;
  translated: string | null;
  // Modèle utilisé ; `null` si rien n'a été traduit (pas de synopsis, ou déjà en français).
  model: string | null;
}

// Les lecteurs sont des fabriques : un secret absent ne se découvre qu'après la validation de
// l'entrée, qui reste un 400. Les échecs (source, traduction) remontent en UpstreamError, sans écriture
// ni nouvel essai : le client réessaiera au prochain déroulé du synopsis.
export async function translateSynopsis(
  input: TranslationInput,
  read: (input: TranslationInput) => Promise<SourceSynopsis>,
  translator: () => Translator,
): Promise<SynopsisTranslation> {
  const synopsis = await read(input);
  if (synopsis.text === null) return { original: null, translated: null, model: null };
  const source = prepareSource(synopsis.text);
  // Un résumé que la source déclare déjà en français n'a pas à payer une traduction.
  if (synopsis.language !== null && /^fr(-|$)/i.test(synopsis.language)) {
    return { original: source.text, translated: source.text, model: null };
  }
  const translated = await translator()(source.text);
  return { original: source.text, translated, model: TRANSLATION_MODEL };
}
