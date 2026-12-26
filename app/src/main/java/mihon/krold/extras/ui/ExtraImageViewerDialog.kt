package mihon.krold.extras.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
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
import coil3.request.crossfade
import coil3.size.Size
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.components.AppBarActions
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.automirroredrounded.OpenInNew
import mihon.icons.materialsymbols.rounded.Close
import mihon.icons.materialsymbols.rounded.Image
import mihon.icons.materialsymbols.rounded.Refresh
import mihon.icons.materialsymbols.rounded.Save
import mihon.icons.materialsymbols.rounded.Share
import mihon.krold.extras.model.ExtraImage
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.stringResource

private val VIEWER_MAX_DECODE_SIZE = Size(2560, 2560)

@Composable
fun ExtraImageViewerDialog(
    items: List<ExtraImage>,
    initialIndex: Int,
    mangaTitle: String,
    imageLoader: ImageLoader,
    resolvingIds: Set<String>,
    failedResolveIds: Set<String>,
    isBusy: Boolean,
    canSetAsCover: Boolean,
    snackbarHostState: SnackbarHostState,
    onPageSettled: (Int) -> Unit,
    onRetryResolve: (ExtraImage) -> Unit,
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
    var coverConfirmTarget by remember { mutableStateOf<ExtraImage?>(null) }

    LaunchedEffect(pagerState.settledPage) {
        isCurrentPageZoomed = false
        onPageSettled(pagerState.settledPage)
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
                                                onClick = { coverConfirmTarget = currentImage },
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
                beyondViewportPageCount = 1,
                key = { idx -> items.getOrNull(idx)?.let { "${it.source.name}_${it.id}" } ?: idx },
                userScrollEnabled = !isCurrentPageZoomed,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(contentPadding),
            ) { pageIndex ->
                val pageImage = items.getOrNull(pageIndex) ?: return@HorizontalPager
                val itemKey = "${pageImage.source.name}_${pageImage.id}"
                ZoomableExtraPage(
                    image = pageImage,
                    imageLoader = imageLoader,
                    isResolvingHdUrl = itemKey in resolvingIds,
                    didResolveFail = itemKey in failedResolveIds,
                    onRetryHd = { onRetryResolve(pageImage) },
                    onZoomStateChanged = { zoomed ->
                        if (pageIndex == pagerState.currentPage) {
                            isCurrentPageZoomed = zoomed
                        }
                    },
                )
            }
        }

        val targetForCover = coverConfirmTarget
        if (targetForCover != null) {
            AlertDialog(
                onDismissRequest = { coverConfirmTarget = null },
                title = { Text(stringResource(MR.strings.krold_extras_set_cover_confirm_title)) },
                text = {
                    Text(
                        text = stringResource(MR.strings.krold_extras_set_cover_confirm_body, mangaTitle),
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            coverConfirmTarget = null
                            onSetCoverClick(targetForCover)
                        },
                    ) {
                        Text(stringResource(MR.strings.krold_extras_set_cover))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { coverConfirmTarget = null }) {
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
    isResolvingHdUrl: Boolean,
    didResolveFail: Boolean,
    onRetryHd: () -> Unit,
    onZoomStateChanged: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    var scale by remember(image.id) { mutableFloatStateOf(1f) }
    var offset by remember(image.id) { mutableStateOf(Offset.Zero) }
    var retryNonce by remember(image.id) { mutableIntStateOf(0) }
    var hdState by remember(image.id, image.fullUrl, retryNonce) { mutableStateOf(HdLoadState.LOADING) }

    val hasSeparateHd = image.fullUrl != image.thumbUrl

    LaunchedEffect(scale) {
        onZoomStateChanged(scale > 1.02f)
    }

    // Keep cached thumbnail underneath with crossfade disabled so opening, swiping,
    // or upgrading from thumb -> HD never flashes black.
    val thumbRequest = remember(image.id, image.thumbUrl) {
        ImageRequest.Builder(context)
            .data(image.thumbUrl)
            .crossfade(false)
            .build()
    }

    // Bounded decode size (2560px) prevents exceeding Android GPU MAX_TEXTURE_SIZE
    // or blowing MemoryCache on 6K-8K PNGs; Save still downloads raw originalUrl bytes.
    val hdRequest = remember(image.id, image.fullUrl, retryNonce) {
        ImageRequest.Builder(context)
            .data(image.fullUrl)
            .size(VIEWER_MAX_DECODE_SIZE)
            .crossfade(false)
            .build()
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
                                val maxX = (((nextScale - 1f) * size.width) / 2f).coerceAtLeast(0f)
                                val maxY = (((nextScale - 1f) * size.height) / 2f).coerceAtLeast(0f)
                                Offset(
                                    x = (offset.x + panChange.x).coerceIn(-maxX, maxX),
                                    y = (offset.y + panChange.y).coerceIn(-maxY, maxY),
                                )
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
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(
                    scaleX = scale,
                    scaleY = scale,
                    translationX = offset.x,
                    translationY = offset.y,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (!hasSeparateHd || hdState != HdLoadState.SUCCESS) {
                AsyncImage(
                    model = thumbRequest,
                    imageLoader = imageLoader,
                    contentDescription = image.title,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            if (hasSeparateHd) {
                key(retryNonce) {
                    AsyncImage(
                        model = hdRequest,
                        imageLoader = imageLoader,
                        contentDescription = image.title,
                        contentScale = ContentScale.Fit,
                        onLoading = { hdState = HdLoadState.LOADING },
                        onSuccess = { hdState = HdLoadState.SUCCESS },
                        onError = { hdState = HdLoadState.ERROR },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }

        val showLoadingPill = isResolvingHdUrl || (hasSeparateHd && hdState == HdLoadState.LOADING)
        if (showLoadingPill) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(12.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.Black.copy(alpha = 0.65f))
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(14.dp),
                    strokeWidth = 2.dp,
                    color = Color.White,
                )
                Text(
                    text = "HD",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                )
            }
        }

        val showRetry = didResolveFail || (hasSeparateHd && hdState == HdLoadState.ERROR)
        if (showRetry) {
            FilledTonalButton(
                onClick = {
                    retryNonce++
                    onRetryHd()
                },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 16.dp),
            ) {
                Icon(
                    imageVector = MaterialSymbols.Rounded.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.size(6.dp))
                Text(stringResource(MR.strings.krold_extras_retry_hd))
            }
        }
    }
}

private enum class HdLoadState {
    LOADING,
    SUCCESS,
    ERROR,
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
