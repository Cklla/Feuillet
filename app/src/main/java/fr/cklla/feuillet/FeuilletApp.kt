package fr.cklla.feuillet

import android.app.Application
import dagger.hilt.android.HiltAndroidApp

// Point d'entrée de Hilt : génère le graphe de dépendances de toute l'application.
@HiltAndroidApp
class FeuilletApp : Application()
