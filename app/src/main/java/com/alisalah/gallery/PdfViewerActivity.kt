package com.alisalah.gallery

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTransformGestures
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ZoomOutMap
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alisalah.gallery.pdf.PdfPageLoader
import com.alisalah.gallery.pdf.PdfUiState
import com.alisalah.gallery.pdf.PdfViewerViewModel
import com.alisalah.gallery.ui.theme.AliSalahGalleryTheme
import kotlinx.coroutines.launch

class PdfViewerActivity : ComponentActivity() {
    private val viewModel: PdfViewerViewModel by viewModels()
    private var currentUri by mutableStateOf<Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIntent(intent)
        setContent {
            AliSalahGalleryTheme(darkTheme = true) {
                PdfViewerApp(
                    viewModel = viewModel,
                    uri = currentUri,
                    onClose = { finish() }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        val uri = intent?.data ?: return
        currentUri = uri
        viewModel.open(uri)
    }
}

@Composable
private fun PdfViewerApp(
    viewModel: PdfViewerViewModel,
    uri: Uri?,
    onClose: () -> Unit
) {
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current

    BackHandler(enabled = true) { onClose() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        when (val s = state) {
            is PdfUiState.Loading -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    CircularProgressIndicator(color = Color(0xFF4EA2FF), strokeWidth = 3.dp)
                    Spacer(Modifier.height(18.dp))
                    Text(
                        "جاري فتح الملف...",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        s.fileName,
                        color = Color.White.copy(alpha = 0.65f),
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            is PdfUiState.Error -> {
                PdfErrorContent(
                    message = s.message,
                    fileName = s.fileName,
                    onRetry = { viewModel.retry() },
                    onClose = onClose
                )
                if (s.needsPassword) {
                    PasswordDialog(
                        wrong = s.passwordWrong,
                        onSubmit = { pw ->
                            val target = uri
                            if (target != null) viewModel.open(target, pw)
                        },
                        onCancel = onClose
                    )
                }
            }

            is PdfUiState.Ready -> {
                if (uri != null) {
                    PdfReaderScreen(
                        loader = s.loader,
                        fileName = s.fileName,
                        onClose = onClose,
                        onShare = {
                            sharePdfDocument(context, uri, "application/pdf", s.fileName)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun PasswordDialog(
    wrong: Boolean,
    onSubmit: (String) -> Unit,
    onCancel: () -> Unit
) {
    var password by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = { },
        containerColor = Color(0xFF1C1C1E),
        shape = RoundedCornerShape(26.dp),
        icon = {
            Icon(Icons.Default.Lock, contentDescription = null, tint = Color(0xFF4EA2FF))
        },
        title = {
            Text(
                "الملف محمي بكلمة مرور",
                color = Color.White,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
        },
        text = {
            Column {
                Text(
                    if (wrong) "كلمة المرور غير صحيحة، حاول مرة أخرى." else "أدخل كلمة المرور لفتح الملف.",
                    color = if (wrong) Color(0xFFFF453A) else Color(0xFFA5A5AA),
                    fontSize = 13.sp
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp)
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSubmit(password) }) {
                Text("فتح", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onCancel) {
                Text("رجوع", color = Color(0xFFA5A5AA))
            }
        }
    )
}

@Composable
private fun PdfErrorContent(
    message: String,
    fileName: String,
    onRetry: () -> Unit,
    onClose: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(84.dp)
                .clip(CircleShape)
                .background(Color(0xFF2C2C2E)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Default.ErrorOutline,
                contentDescription = null,
                tint = Color(0xFFFF453A),
                modifier = Modifier.size(40.dp)
            )
        }
        Spacer(Modifier.height(18.dp))
        Text(
            "تعذر فتح ملف PDF",
            color = Color.White,
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp
        )
        Spacer(Modifier.height(8.dp))
        Text(
            message,
            color = Color.White.copy(alpha = 0.75f),
            fontSize = 14.sp,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(8.dp))
        Text(
            fileName,
            color = Color.White.copy(alpha = 0.45f),
            fontSize = 12.sp,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(24.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = onRetry,
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFF0381FE),
                    contentColor = Color.White
                )
            ) {
                Text("إعادة المحاولة", fontWeight = FontWeight.Bold)
            }
            TextButton(onClick = onClose) {
                Text("رجوع", color = Color(0xFFA5A5AA), fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun PdfReaderScreen(
    loader: PdfPageLoader,
    fileName: String,
    onClose: () -> Unit,
    onShare: () -> Unit
) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    val widthPx = remember(configuration.screenWidthDp, density.density) {
        with(density) { configuration.screenWidthDp.dp.roundToPx() }.coerceIn(320, 2048)
    }

    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var showJump by remember { mutableStateOf(false) }
    val zoomed = scale > 1.01f
    val currentPage by remember { derivedStateOf { listState.firstVisibleItemIndex + 1 } }
    val context = LocalContext.current

    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF111113))
                .statusBarsPadding()
                .padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "رجوع",
                    tint = Color.White
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    fileName,
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    "صفحة $currentPage من ${loader.pageCount}",
                    color = Color(0xFFA5A5AA),
                    fontSize = 12.sp
                )
            }
            if (zoomed) {
                IconButton(onClick = {
                    scale = 1f
                    offset = Offset.Zero
                }) {
                    Icon(
                        Icons.Default.ZoomOutMap,
                        contentDescription = "إعادة ضبط التكبير",
                        tint = Color.White
                    )
                }
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .clickable { showJump = true }
                    .background(Color(0xFF2C2C2E))
                    .padding(horizontal = 12.dp, vertical = 7.dp)
            ) {
                Text("صفحة", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.width(4.dp))
            IconButton(onClick = onShare) {
                Icon(
                    Icons.Default.Share,
                    contentDescription = "مشاركة",
                    tint = Color.White
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .then(
                    if (!zoomed) {
                        Modifier.pointerInput(Unit) {
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false)
                                do {
                                    val event = awaitPointerEvent()
                                    if (event.changes.size > 1) {
                                        val zoomChange = event.calculateZoom()
                                        if (zoomChange != 1f) {
                                            val next = (scale * zoomChange).coerceIn(1f, 4f)
                                            scale = next
                                            if (next <= 1f) offset = Offset.Zero
                                            event.changes.forEach { it.consume() }
                                        }
                                    }
                                } while (event.changes.any { it.pressed })
                            }
                        }
                    } else {
                        Modifier.pointerInput(Unit) {
                            detectTransformGestures { _, pan, zoomChange, _ ->
                                val next = (scale * zoomChange).coerceIn(1f, 4f)
                                val maxX = size.width * (next - 1f) / 2f
                                val maxY = size.height * (next - 1f) / 2f
                                val candidate = if (zoomChange != 1f) offset * (next / scale) + pan else offset + pan
                                scale = next
                                offset = if (next <= 1.01f) Offset.Zero else Offset(
                                    candidate.x.coerceIn(-maxX, maxX),
                                    candidate.y.coerceIn(-maxY, maxY)
                                )
                            }
                        }
                    }
                )
        ) {
            LazyColumn(
                state = listState,
                userScrollEnabled = !zoomed,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offset.x
                        translationY = offset.y
                    }
                    .navigationBarsPadding(),
                contentPadding = PaddingValues(top = 8.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(loader.pageCount) { index ->
                    PdfPageItem(
                        loader = loader,
                        pageIndex = index,
                        widthPx = widthPx
                    )
                }
            }
        }
    }

    if (showJump) {
        var query by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showJump = false },
            containerColor = Color(0xFF1C1C1E),
            shape = RoundedCornerShape(26.dp),
            title = {
                Text("الانتقال إلى صفحة", color = Color.White, fontWeight = FontWeight.Bold)
            },
            text = {
                Column {
                    Text(
                        "أدخل رقم الصفحة من 1 إلى ${loader.pageCount}",
                        color = Color(0xFFA5A5AA),
                        fontSize = 13.sp
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = query,
                        onValueChange = { input -> query = input.filter { it.isDigit() }.take(6) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp)
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val page = query.toIntOrNull()
                    if (page == null || page !in 1..loader.pageCount) {
                        Toast.makeText(context, "رقم صفحة غير صالح", Toast.LENGTH_SHORT).show()
                    } else {
                        showJump = false
                        scope.launch {
                            listState.scrollToItem(page - 1)
                        }
                    }
                }) {
                    Text("انتقال", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showJump = false }) {
                    Text("إلغاء", color = Color(0xFFA5A5AA))
                }
            }
        )
    }
}

@Composable
private fun PdfPageItem(
    loader: PdfPageLoader,
    pageIndex: Int,
    widthPx: Int
) {
    var bitmap by remember(pageIndex) { mutableStateOf<Bitmap?>(loader.peek(pageIndex)) }
    var ratio by remember(pageIndex) {
        mutableFloatStateOf(loader.ratio(pageIndex).takeIf { it > 0f } ?: (1f / 1.414f))
    }

    LaunchedEffect(pageIndex, widthPx) {
        val cached = loader.peek(pageIndex) ?: loader.render(pageIndex, widthPx)
        if (cached != null) {
            bitmap = cached
            if (cached.height > 0) ratio = cached.width.toFloat() / cached.height
            loader.prefetchAround(pageIndex, widthPx)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp)
            .aspectRatio(ratio.coerceIn(0.2f, 5f))
            .background(Color.White),
        contentAlignment = Alignment.Center
    ) {
        val bmp = bitmap
        if (bmp != null) {
            val imageBitmap = remember(bmp) { bmp.asImageBitmap() }
            Image(
                bitmap = imageBitmap,
                contentDescription = "صفحة ${pageIndex + 1}",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            CircularProgressIndicator(
                color = Color(0xFF4EA2FF),
                strokeWidth = 2.dp,
                modifier = Modifier.size(28.dp)
            )
        }
    }
}
