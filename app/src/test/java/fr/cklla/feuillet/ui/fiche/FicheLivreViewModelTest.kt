package fr.cklla.feuillet.ui.fiche

import androidx.lifecycle.SavedStateHandle
import fr.cklla.feuillet.domain.model.Book
import fr.cklla.feuillet.domain.model.BookKind
import fr.cklla.feuillet.domain.model.MAX_NOTES_LENGTH
import fr.cklla.feuillet.domain.model.NextVolume
import fr.cklla.feuillet.domain.model.ReadStatus
import fr.cklla.feuillet.domain.model.Saga
import fr.cklla.feuillet.domain.model.SynopsisSource
import fr.cklla.feuillet.domain.repository.SynopsisTranslator
import fr.cklla.feuillet.domain.repository.TranslationResult
import fr.cklla.feuillet.domain.repository.TranslationSource
import fr.cklla.feuillet.domain.cover.RefreshCoverUseCase
import fr.cklla.feuillet.testing.FakeCoverAttempts
import fr.cklla.feuillet.testing.FakeCoverSearch
import fr.cklla.feuillet.domain.synopsis.TranslateSynopsisUseCase
import fr.cklla.feuillet.domain.usecase.SetVolumeReadUseCase
import fr.cklla.feuillet.domain.util.TimeSource
import fr.cklla.feuillet.testing.FakeBookRepository
import fr.cklla.feuillet.testing.FakeVolumeRepository
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class FicheLivreViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val in2023 = 1_688_169_600_000L

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    private class FakeTranslator : SynopsisTranslator {
        val calls = mutableListOf<Pair<TranslationSource, String>>()
        override suspend fun translate(source: TranslationSource, id: String): TranslationResult {
            calls += source to id
            return TranslationResult.Translated("Un résumé traduit.")
        }
    }

    private val roman = Book(
        id = "b1", kind = BookKind.ROMAN, title = "Dune", authors = listOf("Frank Herbert"),
        status = ReadStatus.A_LIRE, googleBooksId = "gb1",
    )
    private val repo = FakeBookRepository(MutableStateFlow(listOf(roman)))
    private val translator = FakeTranslator()
    private val volumeRepo = FakeVolumeRepository()
    private val manga = Book(
        id = "b1", kind = BookKind.MANGA, title = "Punpun", status = ReadStatus.A_LIRE, volumeCount = 3,
    )

    private fun TestScope.viewModel(): FicheLivreViewModel {
        val timeSource = object : TimeSource {
            override fun nowMillis() = 1_800_000_000_000L // 2027
            override val zone: ZoneId = ZoneOffset.UTC
        }
        val vm = FicheLivreViewModel(
            savedStateHandle = SavedStateHandle(mapOf("id" to "b1")),
            books = repo,
            volumeRepository = volumeRepo,
            setVolumeRead = SetVolumeReadUseCase(repo, volumeRepo),
            timeSource = timeSource,
            translateSynopsis = TranslateSynopsisUseCase(repo, translator, timeSource),
            refreshCover = RefreshCoverUseCase(repo, FakeCoverSearch(), FakeCoverAttempts(), timeSource),
        )
        backgroundScope.launch(dispatcher) { vm.uiState.collect { } }
        runCurrent()
        return vm
    }

    @Test
    fun `l'etat charge montre le livre et ses notes`() = runTest(dispatcher) {
        repo.library.value = listOf(roman.copy(notes = "Début prometteur"))
        val state = viewModel().uiState.value

        assertFalse(state.isLoading)
        assertEquals("Dune", state.book?.title)
        assertEquals("Début prometteur", state.notes)
        assertFalse(state.canEditYear)
        assertTrue(state.yearChoices.isEmpty())
    }

    @Test
    fun `un livre inconnu donne un livre nul une fois le chargement fini`() = runTest(dispatcher) {
        repo.library.value = emptyList()
        val state = viewModel().uiState.value

        assertFalse(state.isLoading)
        assertNull(state.book)
    }

    @Test
    fun `choisir un statut n'ecrit que ce statut`() = runTest(dispatcher) {
        val vm = viewModel()

        vm.onStatusSelected(ReadStatus.EN_COURS)
        runCurrent()

        assertEquals(listOf("setStatus(b1, EN_COURS)"), repo.calls)
        assertEquals(ReadStatus.EN_COURS, vm.uiState.value.book?.status)
    }

    @Test
    fun `l'annee n'est modifiable que pour un livre lu ou abandonne, de l'annee en cours a 1950`() = runTest(dispatcher) {
        val vm = viewModel()
        assertFalse(vm.uiState.value.canEditYear)

        repo.library.value = listOf(roman.copy(status = ReadStatus.LU, finishedAt = in2023))
        runCurrent()

        val state = vm.uiState.value
        assertTrue(state.canEditYear)
        assertEquals(2023, state.finishedYear)
        assertEquals(2027, state.yearChoices.first())
        assertEquals(1950, state.yearChoices.last())

        repo.library.value = listOf(roman.copy(status = ReadStatus.ABANDONNE, finishedAt = in2023))
        runCurrent()
        assertTrue(vm.uiState.value.canEditYear)

        repo.library.value = listOf(roman.copy(status = ReadStatus.EN_COURS))
        runCurrent()
        assertFalse(vm.uiState.value.canEditYear)
        assertNull(vm.uiState.value.finishedYear)
    }

    @Test
    fun `choisir une annee passe par setFinishedYear`() = runTest(dispatcher) {
        repo.library.value = listOf(roman.copy(status = ReadStatus.LU, finishedAt = in2023))
        val vm = viewModel()

        vm.onYearSelected(2019)
        runCurrent()

        assertEquals(listOf("setFinishedYear(b1, 2019)"), repo.calls)
    }

    @Test
    fun `retoucher l'etoile de la note actuelle l'efface, une autre etoile la remplace`() = runTest(dispatcher) {
        val vm = viewModel()

        vm.onRatingSelected(4); runCurrent()
        vm.onRatingSelected(2); runCurrent()
        vm.onRatingSelected(2); runCurrent()

        assertEquals(listOf("setRating(b1, 4)", "setRating(b1, 2)", "setRating(b1, null)"), repo.calls)
        assertNull(vm.uiState.value.book?.rating)
    }

    @Test
    fun `les deux formats se cochent et se decochent chacun de leur cote`() = runTest(dispatcher) {
        val vm = viewModel()

        vm.onOwnsPaperToggled(); runCurrent()
        vm.onOwnsDigitalToggled(); runCurrent()
        vm.onOwnsPaperToggled(); runCurrent()

        assertEquals(listOf("setOwnsPaper(b1, true)", "setOwnsDigital(b1, true)", "setOwnsPaper(b1, false)"), repo.calls)
        assertEquals(false, vm.uiState.value.book?.ownsPaper)
        assertEquals(true, vm.uiState.value.book?.ownsDigital)
    }

    @Test
    fun `la saisie des notes s'affiche tout de suite et ne s'enregistre qu'apres une pause`() = runTest(dispatcher) {
        val vm = viewModel()

        vm.onNotesChanged("Pre")
        vm.onNotesChanged("Premier")
        runCurrent()
        assertEquals("Premier", vm.uiState.value.notes)
        assertTrue(repo.calls.isEmpty())

        advanceTimeBy(NOTES_SAVE_DELAY_MILLIS - 1); runCurrent()
        assertTrue(repo.calls.isEmpty())

        advanceTimeBy(2); runCurrent()
        assertEquals(listOf("setNotes(b1, Premier)"), repo.calls)
        assertEquals("Premier", vm.uiState.value.notes)
    }

    @Test
    fun `flushNotes enregistre tout de suite la saisie en attente`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.onNotesChanged("À chaud")
        runCurrent()

        vm.flushNotes()
        runCurrent()

        assertEquals("setNotes(b1, À chaud)", repo.calls.first())
    }

    @Test
    fun `flushNotes sans saisie n'ecrit rien`() = runTest(dispatcher) {
        val vm = viewModel()

        vm.flushNotes()
        runCurrent()

        assertTrue(repo.calls.isEmpty())
    }

    @Test
    fun `les notes sont coupees a la borne du serveur des la saisie`() = runTest(dispatcher) {
        val vm = viewModel()

        vm.onNotesChanged("a".repeat(MAX_NOTES_LENGTH + 50))
        runCurrent()

        assertEquals(MAX_NOTES_LENGTH, vm.uiState.value.notes.length)
    }

    @Test
    fun `un changement venu d'ailleurs apparait quand aucune saisie n'est en cours`() = runTest(dispatcher) {
        val vm = viewModel()

        repo.library.value = listOf(roman.copy(notes = "Écrit sur l'autre appareil"))
        runCurrent()

        assertEquals("Écrit sur l'autre appareil", vm.uiState.value.notes)
    }

    @Test
    fun `un echec d'ecriture est signale puis efface a la modification suivante`() = runTest(dispatcher) {
        val vm = viewModel()
        repo.failWrites = true
        vm.onRatingSelected(3); runCurrent()
        assertTrue(vm.uiState.value.writeFailed)

        repo.failWrites = false
        vm.onRatingSelected(3); runCurrent()
        assertFalse(vm.uiState.value.writeFailed)
    }

    @Test
    fun `retirer le livre le supprime et l'etat passe a livre nul`() = runTest(dispatcher) {
        val vm = viewModel()

        vm.onRemove(); runCurrent()

        assertEquals(listOf("deleteBook(b1)"), repo.calls)
        assertNull(vm.uiState.value.book)
        assertFalse(vm.uiState.value.isLoading)
    }

    @Test
    fun `la saga du roman est lue avec son livre`() = runTest(dispatcher) {
        repo.sagas.value = listOf(Saga(id = "s1", title = "Dune"))
        repo.library.value = listOf(roman.copy(sagaId = "s1", sagaPosition = 1))

        assertEquals("Dune", viewModel().uiState.value.saga?.title)
    }

    @Test
    fun `la traduction ne part qu'au deroule du resume, une fois par deroule`() = runTest(dispatcher) {
        val vm = viewModel()
        runCurrent()
        assertTrue("rien à l'ouverture de la fiche", translator.calls.isEmpty())

        vm.onSynopsisToggled(); runCurrent()
        assertEquals(listOf(TranslationSource.GOOGLE_BOOKS to "gb1"), translator.calls)
        assertEquals("Un résumé traduit.", vm.uiState.value.synopsis.translatedText)

        vm.onSynopsisToggled(); runCurrent()
        assertNull(vm.uiState.value.synopsis.translatedText)
        assertEquals(1, translator.calls.size)
    }

    @Test
    fun `un resume deja enregistre ne demande aucune traduction`() = runTest(dispatcher) {
        repo.library.value = listOf(roman.copy(synopsis = "Résumé de la BnF.", synopsisSource = SynopsisSource.EDITEUR, synopsisFetchedAt = 1L))
        val vm = viewModel()

        vm.onSynopsisToggled(); runCurrent()

        assertTrue(translator.calls.isEmpty())
    }

    @Test
    fun `un roman n'a pas de tomes`() = runTest(dispatcher) {
        assertNull(viewModel().uiState.value.volumes)
    }

    @Test
    fun `un manga montre ses tomes, sa progression et le prochain tome`() = runTest(dispatcher) {
        repo.library.value = listOf(manga.copy(status = ReadStatus.EN_COURS))
        volumeRepo.read.value = mapOf("b1" to setOf(1))

        val volumes = viewModel().uiState.value.volumes!!

        assertEquals(listOf(1, 2, 3), volumes.cells)
        assertEquals(1, volumes.readCount)
        assertEquals(NextVolume.Available(2), volumes.next)
    }

    @Test
    fun `cocher un tome l'ecrit puis passe le manga A lire a En cours`() = runTest(dispatcher) {
        repo.library.value = listOf(manga)
        val vm = viewModel()

        vm.onVolumeToggled(1)
        runCurrent()

        assertEquals(listOf("setVolumeRead(b1, 1, true)"), volumeRepo.calls)
        assertEquals(ReadStatus.EN_COURS, vm.uiState.value.book?.status)
        assertEquals(setOf(1), vm.uiState.value.volumes?.read)
    }

    @Test
    fun `toucher un tome lu le decoche`() = runTest(dispatcher) {
        repo.library.value = listOf(manga.copy(status = ReadStatus.EN_COURS))
        volumeRepo.read.value = mapOf("b1" to setOf(1, 2))
        val vm = viewModel()

        vm.onVolumeToggled(2)
        runCurrent()

        assertEquals(listOf("setVolumeRead(b1, 2, false)"), volumeRepo.calls)
        assertEquals(setOf(1), vm.uiState.value.volumes?.read)
    }

    @Test
    fun `tout cocher lit tous les tomes parus et passe le manga a Lu`() = runTest(dispatcher) {
        repo.library.value = listOf(manga)
        val vm = viewModel()

        vm.onMarkAllVolumesRead()
        runCurrent()

        assertEquals(setOf(1, 2, 3), vm.uiState.value.volumes?.read)
        assertEquals(ReadStatus.LU, vm.uiState.value.book?.status)
        assertEquals(NextVolume.Completed, vm.uiState.value.volumes?.next)
    }

    @Test
    fun `changer le nombre de tomes n'ecrit que cette colonne et laisse le statut`() = runTest(dispatcher) {
        repo.library.value = listOf(manga.copy(status = ReadStatus.LU))
        volumeRepo.read.value = mapOf("b1" to setOf(1, 2, 3))
        val vm = viewModel()

        vm.onVolumeCountChanged(4)
        runCurrent()

        assertEquals(listOf("setVolumeCount(b1, 4)"), repo.calls)
        assertEquals(4, vm.uiState.value.book?.volumeCount)
        assertEquals(ReadStatus.LU, vm.uiState.value.book?.status)
    }

    @Test
    fun `effacer ou baisser le nombre de tomes laisse aussi le statut`() = runTest(dispatcher) {
        repo.library.value = listOf(manga.copy(status = ReadStatus.EN_COURS, volumeCount = 5))
        volumeRepo.read.value = mapOf("b1" to setOf(1, 2, 3))
        val vm = viewModel()

        vm.onVolumeCountChanged(3)
        vm.onVolumeCountChanged(null)
        runCurrent()

        assertEquals(listOf("setVolumeCount(b1, 3)", "setVolumeCount(b1, null)"), repo.calls)
        assertEquals(ReadStatus.EN_COURS, vm.uiState.value.book?.status)
    }

    @Test
    fun `une ecriture de tome refusee est signalee sans changer le statut`() = runTest(dispatcher) {
        repo.library.value = listOf(manga)
        volumeRepo.failWrites = true
        val vm = viewModel()

        vm.onVolumeToggled(1)
        runCurrent()

        assertTrue(vm.uiState.value.writeFailed)
        assertEquals(ReadStatus.A_LIRE, vm.uiState.value.book?.status)
    }

    @Test
    fun `un manga montre ses tomes possedes a cote des tomes lus`() = runTest(dispatcher) {
        repo.library.value = listOf(manga.copy(status = ReadStatus.EN_COURS))
        volumeRepo.read.value = mapOf("b1" to setOf(1))
        volumeRepo.owned.value = mapOf("b1" to setOf(1, 3))

        val volumes = viewModel().uiState.value.volumes!!

        assertEquals(setOf(1, 3), volumes.owned)
        assertEquals(2, volumes.ownedCount)
        assertEquals(1, volumes.readCount)
    }

    @Test
    fun `cocher un tome possede l'ecrit sans changer le statut ni les tomes lus`() = runTest(dispatcher) {
        repo.library.value = listOf(manga)
        val vm = viewModel()

        vm.onVolumeOwnedToggled(2)
        runCurrent()

        assertEquals(listOf("setVolumeOwned(b1, 2, true)"), volumeRepo.calls)
        assertEquals(setOf(2), vm.uiState.value.volumes?.owned)
        assertTrue(vm.uiState.value.volumes?.read.orEmpty().isEmpty())
        assertEquals(ReadStatus.A_LIRE, vm.uiState.value.book?.status)
    }

    @Test
    fun `toucher un tome possede le decoche`() = runTest(dispatcher) {
        repo.library.value = listOf(manga)
        volumeRepo.owned.value = mapOf("b1" to setOf(1, 2))
        val vm = viewModel()

        vm.onVolumeOwnedToggled(2)
        runCurrent()

        assertEquals(listOf("setVolumeOwned(b1, 2, false)"), volumeRepo.calls)
        assertEquals(setOf(1), vm.uiState.value.volumes?.owned)
    }

    @Test
    fun `tout marquer possede couvre les tomes parus sans changer le statut`() = runTest(dispatcher) {
        repo.library.value = listOf(manga)
        val vm = viewModel()

        vm.onMarkAllVolumesOwned()
        runCurrent()

        assertEquals(listOf("markVolumesOwned(b1, [1, 2, 3])"), volumeRepo.calls)
        assertEquals(ReadStatus.A_LIRE, vm.uiState.value.book?.status)
    }

    @Test
    fun `un tome unique ne suit pas de collection`() = runTest(dispatcher) {
        repo.library.value = listOf(manga.copy(volumeCount = 1))
        val vm = viewModel()

        vm.onVolumeOwnedToggled(1)
        vm.onMarkAllVolumesOwned()
        runCurrent()

        assertFalse(vm.uiState.value.volumes!!.tracksOwnership)
        assertTrue(volumeRepo.calls.isEmpty())
    }

    @Test
    fun `sans nombre de tomes parus, tout marquer possede ne fait rien`() = runTest(dispatcher) {
        repo.library.value = listOf(manga.copy(volumeCount = null))
        val vm = viewModel()

        vm.onMarkAllVolumesOwned()
        runCurrent()

        assertTrue(volumeRepo.calls.isEmpty())
    }
}
