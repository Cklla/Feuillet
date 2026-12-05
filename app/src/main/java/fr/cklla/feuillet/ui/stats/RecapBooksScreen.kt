package fr.cklla.feuillet.ui.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.cklla.feuillet.R
import fr.cklla.feuillet.domain.model.Book
import fr.cklla.feuillet.domain.model.BookKind
import fr.cklla.feuillet.domain.model.ReadStatus
import fr.cklla.feuillet.ui.components.BookCard
import fr.cklla.feuillet.ui.theme.BackgroundDark
import fr.cklla.feuillet.ui.theme.FeuilletTextStyles
import fr.cklla.feuillet.ui.theme.FeuilletTheme
import fr.cklla.feuillet.ui.theme.TextMuted
import fr.cklla.feuillet.ui.theme.TextPrimary

/** Liste des livres lus d'une année (voir [RecapBooksViewModel]) ; un tap ouvre la fiche du livre. */
@Composable
fun RecapBooksScreen(
    onBackClick: () -> Unit,
    onBookClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: RecapBooksViewModel = hiltViewModel(),
) {
    val books by viewModel.books.collectAsStateWithLifecycle()
    RecapBooksContent(
        year = viewModel.year,
        kind = viewModel.kind,
        books = books,
        onBackClick = onBackClick,
        onBookClick = onBookClick,
        modifier = modifier,
    )
}

@Composable
private fun RecapBooksContent(
    year: Int,
    kind: BookKind?,
    books: List<Book>,
    onBackClick: () -> Unit,
    onBookClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val titleRes = when (kind) {
        null -> R.string.recap_books_title_all
        BookKind.ROMAN -> R.string.recap_books_title_roman
        BookKind.MANGA -> R.string.recap_books_title_manga
    }
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(BackgroundDark),
    ) {
        StatsBackHeader(label = stringResource(R.string.recap_books_back), onBackClick = onBackClick)
        Column(modifier = Modifier.padding(top = 8.dp, start = 20.dp, end = 20.dp)) {
            Text(text = stringResource(titleRes, year), style = FeuilletTextStyles.screenTitle, color = TextPrimary)
        }
        if (books.isEmpty()) {
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(text = stringResource(R.string.recap_books_empty), style = FeuilletTextStyles.emptyMessage, color = TextMuted)
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(items = books, key = { it.id }) { book ->
                    BookCard(
                        title = book.title,
                        author = book.authors.firstOrNull(),
                        kind = book.kind,
                        status = book.status,
                        coverUrl = book.coverUrl,
                        onClick = { onBookClick(book.id) },
                    )
                }
            }
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF0A0812)
@Composable
private fun RecapBooksContentPreview() {
    val books = listOf(
        Book(id = "1", title = "Dune", kind = BookKind.ROMAN, status = ReadStatus.LU, authors = listOf("Frank Herbert")),
        Book(id = "2", title = "Fahrenheit 451", kind = BookKind.ROMAN, status = ReadStatus.LU, authors = listOf("Ray Bradbury")),
    )
    FeuilletTheme {
        RecapBooksContent(year = 2026, kind = BookKind.ROMAN, books = books, onBackClick = {}, onBookClick = {})
    }
}
