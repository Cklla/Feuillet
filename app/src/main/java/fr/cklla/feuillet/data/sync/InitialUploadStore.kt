package fr.cklla.feuillet.data.sync

/**
 * Mémorise, par compte, que la bibliothèque présente dans Room a déjà été confrontée au serveur (voir
 * `BookSyncer.enqueueLocalOnFirstSync`). Sans cette mémoire, l'envoi du contenu local se rejouerait à
 * chaque démarrage et ressusciterait ce qui a été supprimé ailleurs depuis. Elle sert aussi à
 * reconnaître un Room resté d'un autre compte.
 */
interface InitialUploadStore {
    /** Compte pour lequel l'envoi initial a été fait, `null` s'il n'a jamais eu lieu sur cet appareil. */
    fun markedFor(): String?

    fun markDone(userId: String)

    /** Oublie la mémoire : appelé à la déconnexion, en même temps que le contenu local est vidé. */
    fun clear()
}
