package fr.cklla.feuillet.data.remote

import okhttp3.ResponseBody
import java.io.IOException

/**
 * Corps de réponse lu en texte, jamais au-delà de [maxBytes] : une source qui renverrait un corps
 * démesuré (erreur de proxy, page piégée) ne doit pas remplir la mémoire du téléphone.
 */
fun ResponseBody.readLimited(maxBytes: Long): String {
    val source = source()
    if (source.request(maxBytes + 1)) throw IOException("Réponse trop volumineuse")
    return source.readUtf8()
}

/** Même contrôle, pour un lecteur qui prend un flux (XML de la BnF). */
fun ResponseBody.bytesLimited(maxBytes: Long): ByteArray {
    val source = source()
    if (source.request(maxBytes + 1)) throw IOException("Réponse trop volumineuse")
    return source.readByteArray()
}
