package com.alisalah.gallery.pdf

import android.app.Application
import android.net.Uri
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface PdfUiState {
    val fileName: String

    data class Loading(override val fileName: String) : PdfUiState
    data class Error(
        override val fileName: String,
        val message: String,
        val needsPassword: Boolean,
        val passwordWrong: Boolean
    ) : PdfUiState

    data class Ready(
        override val fileName: String,
        val loader: PdfPageLoader
    ) : PdfUiState
}

class PdfViewerViewModel(application: Application) : AndroidViewModel(application) {
    private val _state = MutableStateFlow<PdfUiState>(PdfUiState.Loading("مستند PDF"))
    val state: StateFlow<PdfUiState> = _state.asStateFlow()

    private var loadJob: Job? = null
    private var loader: PdfPageLoader? = null
    private var currentUri: Uri? = null
    private var fileName: String = "مستند PDF"

    fun open(uri: Uri, password: String? = null) {
        loadJob?.cancel()
        currentUri = uri
        loadJob = viewModelScope.launch {
            _state.value = PdfUiState.Loading(fileName)
            val app = getApplication<Application>()
            val resolvedName = withContext(Dispatchers.IO) {
                runCatching { resolvePdfDisplayName(app, uri) }.getOrDefault("مستند PDF")
            }
            fileName = resolvedName
            _state.value = PdfUiState.Loading(fileName)

            val result = withContext(Dispatchers.IO) {
                runCatching { openPdfDocument(app, uri, password) }
            }
            result.onSuccess { doc ->
                closeCurrentLoader()
                val newLoader = PdfPageLoader(doc)
                loader = newLoader
                _state.value = PdfUiState.Ready(fileName, newLoader)
            }.onFailure { error ->
                val permissionDenied = error.isPermissionDenial() || (error.cause?.isPermissionDenial() == true)
                val security = !permissionDenied &&
                    (error is SecurityException || error.cause is SecurityException)
                val message = when {
                    permissionDenied -> "لا يمكن الوصول إلى الملف. تأكد من منح التطبيق صلاحية قراءة الملف."
                    security && Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM ->
                        if (password != null) "كلمة المرور غير صحيحة" else "هذا الملف محمي بكلمة مرور"
                    security ->
                        "هذا الملف محمي بكلمة مرور. فتح الملفات المحمية يتطلب أندرويد 15 أو أحدث."
                    else -> "تعذر فتح الملف: ${error.message ?: "ملف غير صالح"}"
                }
                _state.value = PdfUiState.Error(
                    fileName = fileName,
                    message = message,
                    needsPassword = security && Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM,
                    passwordWrong = security && password != null
                )
            }
        }
    }

    fun retry() {
        currentUri?.let { open(it) }
    }

    private fun closeCurrentLoader() {
        loader?.close()
        loader = null
    }

    override fun onCleared() {
        loadJob?.cancel()
        closeCurrentLoader()
        super.onCleared()
    }
}

/** خطأ صلاحيات من مزوّد المحتوى وليس ملفاً محمياً بكلمة مرور. */
private fun Throwable.isPermissionDenial(): Boolean {
    if (this !is SecurityException) return false
    val text = message.orEmpty()
    return text.contains("Permission Denial", ignoreCase = true) ||
        (text.contains("permission", ignoreCase = true) && text.contains("requires", ignoreCase = true))
}
