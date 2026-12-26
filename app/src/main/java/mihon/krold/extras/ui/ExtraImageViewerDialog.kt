package mihon.krold.extras.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.ImageLoader
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.size.Size
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.components.AppBarActions
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.automirroredrounded.OpenInNew
import mihon.icons.materialsymbols.rounded.Close
import mihon.icons.materialsymbols.rounded.Image
import mihon.icons.materialsymbols.rounded.Save
import mihon.icons.materialsymbols.rounded.Share
import mihon.krold.extras.model.ExtraImage
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.stringResource

@Composable
fun ExtraImageViewerDialog(
    items: List<ExtraImage>,
    initialIndex: Int,
    mangaTitle: String,
    imageLoader: ImageLoader,
    isBusy: Boolean,
    canSetAsCover: Boolean,
    snackbarHostState: SnackbarHostState,
    onPageChanged: (Int) -> Unit,
    onShareClick: (ExtraImage) -> Unit,
    onSaveClick: (ExtraImage) -> Unit,
    onSetCoverClick: (ExtraImage) -> Unit,
    onOpenBrowserClick: (ExtraImage) -> Unit,
    onDismissRequest: () -> Unit,
) {
    val pagerState = rememberPagerState(
        initialPage = initialIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0)),
        pageCount = { items.size },
    )
    var isCurrentPageZoomed by remember { mutableStateOf(false) }
    var showCoverConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(pagerState.currentPage) {
        isCurrentPageZoomed = false
        onPageChanged(pagerState.currentPage)
    }

    val currentImage = items.getOrNull(pagerState.currentPage) ?: return

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Scaffold(
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            containerColor = Color.Black.copy(alpha = 0.94f),
            topBar = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = listOfNotNull(
                            "${pagerState.currentPage + 1}/${items.size}",
                            currentImage.title,
                            currentImage.subtitle.takeIf { it.isNotBlank() },
                            currentImage.readableRatingLabel(),
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            },
            bottomBar = {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(8.dp)
                        .navigationBarsPadding(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ViewerPill {
                        IconButton(onClick = onDismissRequest) {
                            Icon(
                                imageVector = MaterialSymbols.Rounded.Close,
                                contentDescription = stringResource(MR.strings.action_close),
                            )
                        }
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    ViewerPill {
                        if (isBusy) {
                            Box(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            }
                        } else {
                            AppBarActions(
                                actions = buildList {
                                    add(
                                        AppBar.Action(
                                            title = stringResource(MR.strings.action_share),
                                            icon = MaterialSymbols.Rounded.Share,
                                            onClick = { onShareClick(currentImage) },
                                        ),
                                    )
                                    add(
                                        AppBar.Action(
                                            title = stringResource(MR.strings.action_save),
                                            icon = MaterialSymbols.Rounded.Save,
                                            onClick = { onSaveClick(currentImage) },
                                        ),
                                    )
                                    if (canSetAsCover) {
                                        add(
                                            AppBar.Action(
                                                title = stringResource(MR.strings.krold_extras_set_cover),
                                                icon = MaterialSymbols.Rounded.Image,
                                                onClick = { showCoverConfirm = true },
                                            ),
                                        )
                                    }
                                    add(
                                        AppBar.Action(
                                            title = stringResource(MR.strings.krold_extras_open_web),
                                            icon = MaterialSymbols.AutoMirroredRounded.OpenInNew,
                                            onClick = { onOpenBrowserClick(currentImage) },
                                        ),
                                    )
                                },
                            )
                        }
                    }
                }
            },
        ) { contentPadding ->
            HorizontalPager(
                state = pagerState,
                userScrollEnabled = !isCurrentPageZoomed,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(contentPadding),
            ) { pageIndex ->
                val pageImage = items[pageIndex]
                ZoomableExtraPage(
                    image = pageImage,
                    imageLoader = imageLoader,
                    onZoomStateChanged = { zoomed ->
                        if (pageIndex == pagerState.currentPage) {
                            isCurrentPageZoomed = zoomed
                        }
                    },
                )
            }
        }

        if (showCoverConfirm) {
            AlertDialog(
                onDismissRequest = { showCoverConfirm = false },
                title = { Text(stringResource(MR.strings.krold_extras_set_cover_confirm_title)) },
                text = {
                    Text(
                        text = stringResource(MR.strings.krold_extras_set_cover_confirm_body, mangaTitle),
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            showCoverConfirm = false
                            onSetCoverClick(currentImage)
                        },
                    ) {
                        Text(stringResource(MR.strings.krold_extras_set_cover))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showCoverConfirm = false }) {
                        Text(stringResource(MR.strings.action_cancel))
                    }
                },
            )
        }
    }
}

@Composable
private fun ZoomableExtraPage(
    image: ExtraImage,
    imageLoader: ImageLoader,
    onZoomStateChanged: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    var scale by remember(image.id) { mutableFloatStateOf(1f) }
    var offset by remember(image.id) { mutableStateOf(Offset.Zero) }

    LaunchedEffect(scale) {
        onZoomStateChanged(scale > 1.02f)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(image.id) {
                detectTapGestures(
                    onDoubleTap = {
                        if (scale > 1.1f) {
                            scale = 1f
                            offset = Offset.Zero
                        } else {
                            scale = 2.5f
                        }
                    },
                )
            }
            .pointerInput(image.id) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val pressedCount = event.changes.count { it.pressed }
                        if (pressedCount >= 2 || scale > 1.02f) {
                            val zoomChange = event.calculateZoom()
                            val panChange = event.calculatePan()
                            val nextScale = (scale * zoomChange).coerceIn(1f, 5f)
                            scale = nextScale
                            offset = if (nextScale > 1.02f) {
                                Offset(offset.x + panChange.x, offset.y + panChange.y)
                            } else {
                                Offset.Zero
                            }
                            event.changes.forEach { it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        AsyncImage(
            model = ImageRequest.Builder(context)
                .data(image.fullUrl)
                .size(Size.ORIGINAL)
                .build(),
            imageLoader = imageLoader,
            contentDescription = image.title,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(
                    scaleX = scale,
                    scaleY = scale,
                    translationX = offset.x,
                    translationY = offset.y,
                ),
        )
    }
}

@Composable
private fun ViewerPill(content: @Composable () -> Unit) {
    Row(
        modifier = Modifier
            .clip(MaterialTheme.shapes.extraLarge)
            .background(MaterialTheme.colorScheme.background.copy(alpha = 0.92f)),
    ) {
        content()
    }
}
