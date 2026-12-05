package fr.cklla.feuillet.ui.stats

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import fr.cklla.feuillet.R
import fr.cklla.feuillet.domain.model.Book
import fr.cklla.feuillet.domain.model.BookKind
import fr.cklla.feuillet.domain.recap.BusiestMonth
import fr.cklla.feuillet.domain.recap.DatedBook
import fr.cklla.feuillet.domain.recap.RecapSlide
import fr.cklla.feuillet.domain.recap.formatRecapDate
import fr.cklla.feuillet.domain.recap.frenchName
import fr.cklla.feuillet.ui.components.BookCoverPlaceholder
import fr.cklla.feuillet.ui.filterLabelRes
import fr.cklla.feuillet.ui.theme.AccentPurpleLight
import fr.cklla.feuillet.ui.theme.AccentPurpleMuted
import fr.cklla.feuillet.ui.theme.BorderHairline
import fr.cklla.feuillet.ui.theme.FeuilletTextStyles
import fr.cklla.feuillet.ui.theme.SurfaceCard
import fr.cklla.feuillet.ui.theme.TextPrimary
import fr.cklla.feuillet.ui.theme.TextSecondary
import fr.cklla.feuillet.ui.theme.TextTertiary
import fr.cklla.feuillet.ui.theme.color
import java.util.Locale

private const val COVER_ASPECT_RATIO = 2f / 3f
private const val MOSAIC_COLUMNS = 5

/** Couleur du total de la slide d'ouverture. */
private val TotalHeroColor = TextPrimary

/** Contenu d'une slide du récap en images ; les valeurs viennent telles quelles de [RecapSlide], sans calcul. */
@Composable
internal fun RecapSlideContent(slide: RecapSlide, year: Int, onBookClick: (String) -> Unit) {
    when (slide) {
        is RecapSlide.Total -> TotalSlide(slide)
        is RecapSlide.KindFavorites -> KindFavoritesSlide(slide, year, onBookClick)
        is RecapSlide.Facts -> FactsSlide(slide, onBookClick)
        is RecapSlide.Mosaic -> MosaicSlide(slide, year, onBookClick)
    }
}

@Composable
private fun TotalSlide(slide: RecapSlide.Total) {
    val clock = LocalRecapEntryClock.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = stringResource(R.string.recap_story_total_kicker),
            style = FeuilletTextStyles.kicker,
            color = AccentPurpleLight,
            modifier = Modifier.recapEnter(clock, RecapMotion.TITLE_DELAY, RecapMotion.TITLE_DURATION),
        )
        CountUpText(
            target = slide.total,
            clock = clock,
            style = FeuilletTextStyles.recapHero,
            color = TotalHeroColor,
            modifier = Modifier.recapEnter(clock, RecapMotion.KEY_FIGURE_DELAY, RecapMotion.KEY_FIGURE_DURATION),
        )
        Text(
            text = pluralStringResource(R.plurals.recap_story_total_title, slide.total, slide.year),
            style = FeuilletTextStyles.detailTitle,
            color = TextPrimary,
            textAlign = TextAlign.Center,
            modifier = Modifier.recapEnter(clock, RecapMotion.DETAIL_DELAY, RecapMotion.DETAIL_DURATION),
        )
        Spacer(modifier = Modifier.height(32.dp))
        KindRing(countsByKind = slide.countsByKind, total = slide.total, clock = clock)
        Spacer(modifier = Modifier.height(24.dp))
        Column(
            modifier = Modifier.recapEnter(clock, RecapMotion.DETAIL_DELAY, RecapMotion.DETAIL_DURATION),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            BookKind.entries.forEach { kind ->
                val count = slide.countsByKind[kind] ?: 0
                if (count > 0) KindLegendRow(kind = kind, count = count, clock = clock)
            }
        }
    }
}

@Composable
private fun KindLegendRow(kind: BookKind, count: Int, clock: RecapEntryClock) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(kind.color()))
        Text(
            text = stringResource(kind.filterLabelRes()),
            style = FeuilletTextStyles.legendLabel,
            color = TextSecondary,
            modifier = Modifier.weight(1f),
        )
        CountUpText(
            target = count,
            clock = clock,
            style = FeuilletTextStyles.legendCount,
            color = kind.color(),
            contentAlignment = Alignment.CenterEnd,
        )
    }
}

@Composable
private fun KindFavoritesSlide(slide: RecapSlide.KindFavorites, year: Int, onBookClick: (String) -> Unit) {
    val kindColor = slide.kind.color()
    val titleRes = when (slide.kind) {
        BookKind.ROMAN -> R.string.recap_story_kind_title_roman
        BookKind.MANGA -> R.string.recap_story_kind_title_manga
    }
    val countRes = when (slide.kind) {
        BookKind.ROMAN -> R.plurals.recap_story_kind_count_roman
        BookKind.MANGA -> R.plurals.recap_story_kind_count_manga
    }
    val clock = LocalRecapEntryClock.current
    Column(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 12.dp)) {
            val titleEnter = Modifier.recapEnter(clock, RecapMotion.TITLE_DELAY, RecapMotion.TITLE_DURATION)
            Text(
                text = stringResource(R.string.recap_story_favorites_kicker),
                style = FeuilletTextStyles.kicker,
                color = AccentPurpleLight,
                modifier = titleEnter,
            )
            Text(
                text = stringResource(titleRes),
                style = FeuilletTextStyles.detailTitle,
                color = TextPrimary,
                modifier = titleEnter,
            )
            Text(
                text = pluralStringResource(countRes, slide.readCount, slide.readCount, year),
                style = FeuilletTextStyles.detailSubtitle,
                color = kindColor,
                modifier = Modifier.recapEnter(clock, RecapMotion.DETAIL_DELAY, RecapMotion.DETAIL_DURATION),
            )
        }
        LazyVerticalGrid(
            columns = GridCells.Fixed(slide.columns),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            itemsIndexed(items = slide.favorites, key = { _, book -> book.id }) { index, book ->
                FavoriteCell(
                    book = book,
                    tint = kindColor,
                    onClick = { onBookClick(book.id) },
                    modifier = Modifier.recapEnter(clock, RecapMotion.coverDelay(index), RecapMotion.COVER_DURATION),
                )
            }
        }
    }
}

@Composable
private fun FavoriteCell(book: Book, tint: Color, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        BookCoverPlaceholder(
            title = book.title,
            coverUrl = book.coverUrl,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(COVER_ASPECT_RATIO),
        )
        book.rating?.let { RatingStars(rating = it, tint = tint) }
        Text(
            text = book.title,
            style = FeuilletTextStyles.cardSubtitle,
            color = TextPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun RatingStars(rating: Int, tint: Color) {
    val description = stringResource(R.string.recap_story_rating_content_description, rating)
    Row(modifier = Modifier.semantics { contentDescription = description }) {
        for (star in 1..5) {
            val filled = star <= rating
            Icon(
                imageVector = if (filled) Icons.Filled.Star else Icons.Outlined.Star,
                contentDescription = null,
                tint = if (filled) tint else AccentPurpleMuted,
                modifier = Modifier.size(14.dp),
            )
        }
    }
}

@Composable
private fun FactsSlide(slide: RecapSlide.Facts, onBookClick: (String) -> Unit) {
    val facts = slide.facts
    val clock = LocalRecapEntryClock.current
    // Les cartes présentes entrent l'une après l'autre, dans l'ordre d'affichage.
    var cardRank = 0
    fun nextCardEnter(): Modifier =
        Modifier.recapEnter(clock, RecapMotion.DETAIL_DELAY + cardRank++ * RecapMotion.DETAIL_STAGGER, RecapMotion.DETAIL_DURATION)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = stringResource(R.string.recap_story_facts_title),
            style = FeuilletTextStyles.detailTitle,
            color = TextPrimary,
            modifier = Modifier.recapEnter(clock, RecapMotion.TITLE_DELAY, RecapMotion.TITLE_DURATION),
        )
        facts.first?.let {
            BookFactCard(label = R.string.recap_story_fact_first, fact = it, onBookClick = onBookClick, modifier = nextCardEnter())
        }
        facts.last?.let {
            BookFactCard(label = R.string.recap_story_fact_last, fact = it, onBookClick = onBookClick, modifier = nextCardEnter())
        }
        facts.busiestMonth?.let { BusiestMonthCard(it, modifier = nextCardEnter()) }
    }
}

@Composable
private fun BookFactCard(label: Int, fact: DatedBook, onBookClick: (String) -> Unit, modifier: Modifier = Modifier) {
    FactCard(
        modifier = modifier,
        label = stringResource(label),
        headline = fact.book.title,
        detail = formatRecapDate(fact.date),
        book = fact.book,
        onClick = { onBookClick(fact.book.id) },
    )
}

@Composable
private fun BusiestMonthCard(busiest: BusiestMonth, modifier: Modifier = Modifier) {
    FactCard(
        modifier = modifier,
        label = stringResource(R.string.recap_story_fact_busiest_month),
        headline = busiest.month.frenchName().replaceFirstChar { it.titlecase(Locale.FRENCH) },
        detail = pluralStringResource(R.plurals.recap_story_fact_month_count, busiest.count, busiest.count),
        book = null,
        onClick = null,
    )
}

@Composable
private fun FactCard(
    label: String,
    headline: String,
    detail: String,
    book: Book?,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(SurfaceCard)
            .border(BorderStroke(0.5.dp, BorderHairline.copy(alpha = 0.5f)), shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (book != null) {
            BookCoverPlaceholder(title = book.title, coverUrl = book.coverUrl, width = 60.dp, height = 90.dp)
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(text = label.uppercase(Locale.FRENCH), style = FeuilletTextStyles.sectionLabel, color = TextTertiary)
            Text(
                text = headline,
                style = if (book == null) FeuilletTextStyles.donutValue else FeuilletTextStyles.cardTitle,
                color = TextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (detail.isNotEmpty()) {
                Text(text = detail, style = FeuilletTextStyles.detailSubtitle, color = AccentPurpleLight)
            }
        }
    }
}

@Composable
private fun MosaicSlide(slide: RecapSlide.Mosaic, year: Int, onBookClick: (String) -> Unit) {
    val clock = LocalRecapEntryClock.current
    Column(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 12.dp)) {
            Text(
                text = stringResource(R.string.recap_story_mosaic_title),
                style = FeuilletTextStyles.detailTitle,
                color = TextPrimary,
                modifier = Modifier.recapEnter(clock, RecapMotion.TITLE_DELAY, RecapMotion.TITLE_DURATION),
            )
            Text(
                text = pluralStringResource(R.plurals.recap_story_mosaic_subtitle, slide.books.size, slide.books.size, year),
                style = FeuilletTextStyles.detailSubtitle,
                color = TextTertiary,
                modifier = Modifier.recapEnter(clock, RecapMotion.DETAIL_DELAY, RecapMotion.DETAIL_DURATION),
            )
        }
        // La grille entre d'un bloc : animer chaque tuile coûterait cher avec une centaine de couvertures.
        LazyVerticalGrid(
            columns = GridCells.Fixed(MOSAIC_COLUMNS),
            modifier = Modifier
                .fillMaxSize()
                .recapEnter(clock, RecapMotion.DETAIL_DELAY, RecapMotion.DETAIL_DURATION),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(items = slide.books, key = { it.id }) { book ->
                MosaicTile(book = book, onClick = { onBookClick(book.id) })
            }
        }
    }
}

/** Petite couverture ; sans couverture, le titre sur fond [SurfaceCard]. */
@Composable
private fun MosaicTile(book: Book, onClick: () -> Unit) {
    val shape = RoundedCornerShape(4.dp)
    val tileModifier = Modifier
        .fillMaxWidth()
        .aspectRatio(COVER_ASPECT_RATIO)
        .clip(shape)
        .clickable(onClick = onClick)
    if (book.coverUrl != null) {
        AsyncImage(
            model = book.coverUrl,
            contentDescription = book.title,
            contentScale = ContentScale.Crop,
            modifier = tileModifier,
        )
    } else {
        Box(
            modifier = tileModifier
                .background(SurfaceCard)
                .border(BorderStroke(0.5.dp, BorderHairline.copy(alpha = 0.5f)), shape)
                .padding(3.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = book.title,
                style = FeuilletTextStyles.cardSubtitle.copy(fontSize = 9.sp, lineHeight = 11.sp),
                color = TextSecondary,
                textAlign = TextAlign.Center,
                maxLines = 5,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
