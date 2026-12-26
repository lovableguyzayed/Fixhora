package com.example.ui.screens.mytasks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import com.example.R
import com.example.data.repository.HelperReview
import com.example.ui.components.BentoCard
import com.example.ui.components.FixTopBar
import com.example.ui.format.ratingText
import com.example.ui.format.relativeTimeText
import com.example.ui.theme.Bento
import com.example.ui.theme.BentoColors
import com.example.ui.theme.FixTheme
import com.example.ui.theme.Spacing

/** Everything other customers wrote about [helper], latest first. */
@Composable
fun HelperReviewsScreen(helper: AssignedHelper, onBack: () -> Unit) {
  Scaffold(
    containerColor = FixTheme.colors.background,
    topBar = {
      FixTopBar(
        title = stringResource(R.string.reviews_title),
        subtitle = helper.name ?: stringResource(R.string.helper_fallback_name),
        onBack = onBack,
      )
    },
  ) { padding ->
    LazyColumn(
      modifier = Modifier.fillMaxSize().padding(padding),
      contentPadding = PaddingValues(Spacing.lg),
      verticalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
      item(key = "summary") {
        Column {
          Text(ratingText(helper.rating), style = MaterialTheme.typography.titleLarge, color = FixTheme.colors.textPrimary)
          // The stars can outnumber the reviews, which would otherwise look like some were hidden.
          Text(
            stringResource(R.string.reviews_note),
            style = MaterialTheme.typography.bodyMedium,
            color = FixTheme.colors.textSecondary,
          )
        }
      }
      items(helper.reviews, key = { it.taskId }) { review ->
        BentoCard(colors = Bento.Cream, modifier = Modifier.fillMaxWidth()) { ReviewText(review, Bento.Cream) }
      }
    }
  }
}

/** The stars, the words, and who wrote them when. */
@Composable
fun ReviewText(review: HelperReview, bento: BentoColors, maxLines: Int = Int.MAX_VALUE) {
  Stars(review.rating, bento.onFill)
  Spacer(Modifier.height(Spacing.xs))
  Text(
    "“${review.text}”",
    style = MaterialTheme.typography.bodyMedium,
    color = bento.onFill,
    maxLines = maxLines,
    overflow = TextOverflow.Ellipsis,
  )
  val author = review.firstName ?: stringResource(R.string.review_author_unknown)
  Text(
    listOfNotNull(author, review.writtenAt?.let { relativeTimeText(it) }).joinToString(" · "),
    style = MaterialTheme.typography.bodySmall,
    color = bento.onFillSecondary,
  )
}

/** [rating] out of five, read out as such instead of star by star. */
@Composable
fun Stars(rating: Int, color: Color) {
  val description = stringResource(R.string.cd_rate_stars, rating)
  Text(
    "★".repeat(rating) + "☆".repeat(5 - rating),
    style = MaterialTheme.typography.titleMedium,
    color = color,
    modifier = Modifier.semantics { contentDescription = description },
  )
}
