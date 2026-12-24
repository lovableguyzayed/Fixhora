package com.example.ui.screens.helper

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.R
import com.example.ui.components.CircleIconButton
import com.example.ui.i18n.InAppLanguage
import com.example.ui.theme.BentoColors
import com.example.ui.theme.Radius
import com.example.ui.theme.Spacing

/** How many photos a card in a list shows before it says "+2". */
private const val PREVIEW_PHOTOS = 3

private val PreviewSize = 64.dp
private val GallerySize = 220.dp

/** The first few photos, small, so a helper can tell from the list that there is something to see. */
@Composable
internal fun JobPhotoPreview(photos: List<String>, bento: BentoColors) {
  Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm), verticalAlignment = Alignment.CenterVertically) {
    photos.take(PREVIEW_PHOTOS).forEachIndexed { index, uri ->
      JobPhoto(
        uri = uri,
        description = stringResource(R.string.cd_photo_n_of_m, index + 1, photos.size),
        bento = bento,
        modifier = Modifier.size(PreviewSize).clip(RoundedCornerShape(Radius.sm)),
        explainFailure = false,
      )
    }
    val more = photos.size - PREVIEW_PHOTOS
    if (more > 0) Text("+$more", style = MaterialTheme.typography.titleMedium, color = bento.onFill)
  }
}

/** Every photo, large enough to judge the job by, side by side. A tap fills the screen with one. */
@Composable
internal fun JobPhotoGallery(photos: List<String>, bento: BentoColors) {
  var openIndex by rememberSaveable { mutableStateOf<Int?>(null) }

  LazyRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
    itemsIndexed(photos) { index, uri ->
      JobPhoto(
        uri = uri,
        description = stringResource(R.string.cd_photo_n_of_m, index + 1, photos.size),
        bento = bento,
        modifier =
          Modifier.size(GallerySize)
            .clip(RoundedCornerShape(Radius.md))
            .clickable(role = Role.Button) { openIndex = index },
        explainFailure = true,
      )
    }
  }

  openIndex?.let { index ->
    val uri = photos.getOrNull(index) ?: return@let
    FullScreenPhoto(
      uri = uri,
      description = stringResource(R.string.cd_photo_n_of_m, index + 1, photos.size),
      onDismiss = { openIndex = null },
    )
  }
}

/** A photo, or a plain statement that it could not be opened: its file may have been deleted. */
@Composable
private fun JobPhoto(
  uri: String,
  description: String,
  bento: BentoColors,
  modifier: Modifier,
  explainFailure: Boolean,
) {
  var failed by remember(uri) { mutableStateOf(false) }
  Box(modifier = modifier.background(bento.onFill.copy(alpha = 0.1f)), contentAlignment = Alignment.Center) {
    if (failed) {
      val missing = stringResource(R.string.job_photo_missing)
      Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(Spacing.sm)) {
        Icon(
          Icons.Default.BrokenImage,
          contentDescription = if (explainFailure) null else missing,
          tint = bento.onFill,
          modifier = Modifier.size(28.dp),
        )
        if (explainFailure) {
          Spacer(Modifier.height(Spacing.xs))
          Text(
            missing,
            style = MaterialTheme.typography.bodySmall,
            color = bento.onFill,
            textAlign = TextAlign.Center,
          )
        }
      }
    } else {
      AsyncImage(
        model = uri,
        contentDescription = description,
        onError = { failed = true },
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize(),
      )
    }
  }
}

/** One photo on black, uncropped. Closes with the button, a tap on the photo, or back. */
@Composable
private fun FullScreenPhoto(uri: String, description: String, onDismiss: () -> Unit) {
  Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
    // A dialog is a window of its own, and would otherwise read its labels in the phone's language.
    InAppLanguage {
      Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        AsyncImage(
          model = uri,
          contentDescription = description,
          contentScale = ContentScale.Fit,
          modifier = Modifier.fillMaxSize().clickable(onClick = onDismiss),
        )
        CircleIconButton(
          icon = Icons.Default.Close,
          contentDescription = stringResource(R.string.cd_close_photo),
          onClick = onDismiss,
          container = Color.White,
          content = Color.Black,
          modifier = Modifier.align(Alignment.TopEnd).systemBarsPadding().padding(Spacing.lg),
        )
      }
    }
  }
}
