// Erreurs que les fonctions savent traduire en réponse. Leur message reste interne : le client ne
// reçoit jamais qu'un code générique (voir http.ts).

// Entrée du client invalide : réponse 400.
export class InputError extends Error {}

// Échec d'une API amont (réseau, délai, statut, corps illisible) : réponse 502, sans détail.
export class UpstreamError extends Error {}
