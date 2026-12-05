package fr.cklla.feuillet.domain.model

/**
 * Bornes acceptées par le serveur (contraintes `CHECK` des tables du schéma `feuillet`). Une
 * écriture qui en sort est refusée définitivement : l'opération est abandonnée, puis la synchro
 * supprime le livre local que le serveur n'a jamais reçu. Mieux vaut ramener une valeur dans la
 * borne que la laisser partir : perdre un bout de texte vaut mieux que perdre le livre entier.
 */
const val MAX_TITLE_LENGTH = 300
const val MAX_PUBLISHER_LENGTH = 200
const val MAX_AUTHORS = 50
const val MAX_AUTHORS_TOTAL_LENGTH = 2000
const val MAX_COVER_URL_LENGTH = 2000
const val MAX_SYNOPSIS_LENGTH = 10_000
const val MAX_NOTES_LENGTH = 5000
const val MAX_GOOGLE_BOOKS_ID_LENGTH = 100
const val MAX_BNF_ARK_LENGTH = 200
const val MIN_RATING = 1
const val MAX_RATING = 5
const val MAX_EPOCH_MILLIS = 32_503_680_000_000L
const val MAX_SAGA_POSITION = 9999
const val MIN_VOLUME_COUNT = 1
const val MAX_VOLUME_COUNT = 9999
const val MAX_VOLUME = 9999
const val MAX_MANGABAKA_ID = 9_999_999_999L

private val ISBN13_REGEX = Regex("^[0-9]{13}$")

/**
 * Coupe à [max] caractères sans séparer une paire de substitution : une moitié d'emoji ou de
 * caractère rare n'est pas du texte valide et serait refusée à l'enregistrement. Le serveur compte
 * des points de code, Kotlin des unités UTF-16 : rester sous [max] unités reste sous [max] points de code.
 */
fun String.takeWithinLimit(max: Int): String {
    if (length <= max) return this
    val end = if (max > 0 && this[max - 1].isHighSurrogate()) max - 1 else max
    return substring(0, end)
}

private fun String?.cappedOrNull(max: Int): String? = this?.takeWithinLimit(max)?.takeIf { it.isNotEmpty() }

private fun Long?.epochOrNull(): Long? = this?.takeIf { it in 0..MAX_EPOCH_MILLIS }

/** Adresse de couverture acceptée : `https://` seulement et pas plus longue que la borne (tronquée, elle ne désignerait plus rien). */
fun coverUrlOrNull(url: String?): String? =
    url?.takeIf { it.length <= MAX_COVER_URL_LENGTH && it.startsWith("https://") }

/** ISBN-13 sous sa forme stockée (13 chiffres), ou `null`. */
fun isbn13OrNull(isbn: String?): String? = isbn?.takeIf { ISBN13_REGEX.matches(it) }

/**
 * Auteurs dans les bornes : éléments vides écartés (un client strict ignorerait le livre entier),
 * au plus [MAX_AUTHORS] noms, et taille cumulée (noms séparés par une espace, comme le calcule le
 * serveur) au plus [MAX_AUTHORS_TOTAL_LENGTH]. Les noms qui ne tiennent plus sont écartés en entier,
 * jamais coupés au milieu.
 */
fun authorsWithinLimit(authors: List<String>): List<String> {
    val kept = mutableListOf<String>()
    var length = 0
    for (name in authors) {
        if (name.isEmpty()) continue
        if (kept.size >= MAX_AUTHORS) break
        val added = if (kept.isEmpty()) name.length else 1 + name.length
        if (length + added > MAX_AUTHORS_TOTAL_LENGTH) break
        kept += name
        length += added
    }
    return kept
}

/**
 * Synopsis et origine rendus cohérents avec la contrainte du serveur : un texte n'existe qu'avec
 * l'origine [SynopsisSource.EDITEUR] ou [SynopsisSource.TRADUIT], et [SynopsisSource.AUCUN] ne porte
 * jamais de texte. Un texte sans origine valable est écarté (une origine inventée serait fausse), une
 * origine de texte sans texte est effacée.
 */
internal fun consistentSynopsis(synopsis: String?, source: SynopsisSource?, fetchedAt: Long?): Triple<String?, SynopsisSource?, Long?> {
    val text = synopsis.cappedOrNull(MAX_SYNOPSIS_LENGTH)
    val date = fetchedAt.epochOrNull()
    return when {
        text != null && (source == SynopsisSource.EDITEUR || source == SynopsisSource.TRADUIT) -> Triple(text, source, date)
        text == null && source == SynopsisSource.AUCUN -> Triple(null, SynopsisSource.AUCUN, date)
        else -> Triple(null, null, date)
    }
}

/**
 * Ramène [this] dans les bornes du serveur, sans jamais lever : dernier filet avant l'envoi, quelle
 * que soit l'origine de la valeur (saisie, source externe, ligne déjà présente dans Room avant ces
 * bornes). Les textes sont tronqués, un nombre ou une date hors borne passe à `null`, une URL trop
 * longue est écartée. Les règles croisées du serveur sont respectées : la saga et son rang ne
 * valent que pour un roman, le nombre de tomes que pour un manga.
 */
fun Book.withinServerLimits(): Book {
    val (text, source, fetchedAt) = consistentSynopsis(synopsis, synopsisSource, synopsisFetchedAt)
    val isRoman = kind == BookKind.ROMAN
    val sagaKept = isRoman && sagaId != null
    return copy(
        title = title.takeWithinLimit(MAX_TITLE_LENGTH),
        originalTitle = originalTitle.cappedOrNull(MAX_TITLE_LENGTH),
        authors = authorsWithinLimit(authors.map { it.takeWithinLimit(MAX_AUTHORS_TOTAL_LENGTH) }),
        publisher = publisher.cappedOrNull(MAX_PUBLISHER_LENGTH),
        isbn13 = isbn13OrNull(isbn13),
        coverUrl = coverUrlOrNull(coverUrl),
        synopsis = text,
        synopsisSource = source,
        synopsisFetchedAt = fetchedAt,
        rating = rating?.takeIf { it in MIN_RATING..MAX_RATING },
        notes = notes.takeWithinLimit(MAX_NOTES_LENGTH),
        finishedAt = finishedAt.epochOrNull(),
        sagaId = if (sagaKept) sagaId else null,
        sagaPosition = if (sagaKept) sagaPosition?.takeIf { it in 0..MAX_SAGA_POSITION } else null,
        volumeCount = if (kind == BookKind.MANGA) volumeCount?.takeIf { it in MIN_VOLUME_COUNT..MAX_VOLUME_COUNT } else null,
        mangabakaId = mangabakaId?.takeIf { it in 0..MAX_MANGABAKA_ID },
        googleBooksId = googleBooksId.cappedOrNull(MAX_GOOGLE_BOOKS_ID_LENGTH),
        bnfArk = bnfArk.cappedOrNull(MAX_BNF_ARK_LENGTH),
    )
}

/** Équivalent de [Book.withinServerLimits] pour une saga. */
fun Saga.withinServerLimits(): Saga {
    val (text, source, fetchedAt) = consistentSynopsis(synopsis, synopsisSource, synopsisFetchedAt)
    return copy(
        title = title.takeWithinLimit(MAX_TITLE_LENGTH),
        synopsis = text,
        synopsisSource = source,
        synopsisFetchedAt = fetchedAt,
        coverUrl = coverUrlOrNull(coverUrl),
        bnfArk = bnfArk.cappedOrNull(MAX_BNF_ARK_LENGTH),
    )
}

/** Numéro de tome dans la borne du serveur (colonne `volume`). */
fun isValidVolume(volume: Int): Boolean = volume in 0..MAX_VOLUME
