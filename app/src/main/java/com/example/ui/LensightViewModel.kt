package com.example.ui

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.GeminiVisionService
import com.example.camera.decodeUriToBitmap
import com.example.data.local.LensightDatabase
import com.example.data.local.ScanRecord
import com.example.data.local.ScanRepository
import com.example.domain.RecognizedObject
import com.example.domain.VisionAnalysisResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TAG = "LensightViewModel"
private const val AUTO_SCAN_COOLDOWN_MS = 3_200L

sealed interface VisionUiState {
    data object Idle : VisionUiState
    data object Scanning : VisionUiState
    data class Success(val result: VisionAnalysisResult, val savedToHistory: Boolean) : VisionUiState
    data class EmptyFrame(val caption: String) : VisionUiState
    data class Error(val message: String) : VisionUiState
}

class LensightViewModel(application: Application) : AndroidViewModel(application) {

    private val visionService = GeminiVisionService()
    private val repository: ScanRepository

    init {
        val db = LensightDatabase.getInstance(application)
        repository = ScanRepository(application, db.scanDao())
    }

    val scanHistory: StateFlow<List<ScanRecord>> = repository.allScans
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList()
        )

    private val _visionState = MutableStateFlow<VisionUiState>(VisionUiState.Idle)
    val visionState: StateFlow<VisionUiState> = _visionState.asStateFlow()

    private val _isAutoScanEnabled = MutableStateFlow(true)
    val isAutoScanEnabled: StateFlow<Boolean> = _isAutoScanEnabled.asStateFlow()

    private val _isFrontCamera = MutableStateFlow(false)
    val isFrontCamera: StateFlow<Boolean> = _isFrontCamera.asStateFlow()

    private val _isFlashEnabled = MutableStateFlow(false)
    val isFlashEnabled: StateFlow<Boolean> = _isFlashEnabled.asStateFlow()

    private val _selectedObjectIndex = MutableStateFlow(0)
    val selectedObjectIndex: StateFlow<Int> = _selectedObjectIndex.asStateFlow()

    private val _selectedPhotoBitmap = MutableStateFlow<Bitmap?>(null)
    val selectedPhotoBitmap: StateFlow<Bitmap?> = _selectedPhotoBitmap.asStateFlow()

    private val _frameAspectRatio = MutableStateFlow(9f / 16f)
    val frameAspectRatio: StateFlow<Float> = _frameAspectRatio.asStateFlow()

    private val _isInspectorExpanded = MutableStateFlow(false)
    val isInspectorExpanded: StateFlow<Boolean> = _isInspectorExpanded.asStateFlow()

    private val _qaAnswer = MutableStateFlow("")
    val qaAnswer: StateFlow<String> = _qaAnswer.asStateFlow()

    private val _activeQaQuestion = MutableStateFlow<String?>(null)
    val activeQaQuestion: StateFlow<String?> = _activeQaQuestion.asStateFlow()

    private val _isQaStreaming = MutableStateFlow(false)
    val isQaStreaming: StateFlow<Boolean> = _isQaStreaming.asStateFlow()

    private val _qaError = MutableStateFlow<String?>(null)
    val qaError: StateFlow<String?> = _qaError.asStateFlow()

    private var latestFrameBitmap: Bitmap? = null
    private var lastAnalyzedBitmap: Bitmap? = null
    private var lastScanFinishedAt = 0L
    private var activeAnalysisJob: Job? = null
    private var activeQaJob: Job? = null

    fun onLiveFrameCaptured(bitmap: Bitmap) {
        if (_selectedPhotoBitmap.value != null) {
            bitmap.recycle()
            return
        }

        val previous = latestFrameBitmap
        latestFrameBitmap = bitmap
        if (previous != null && previous !== lastAnalyzedBitmap && !previous.isRecycled) {
            previous.recycle()
        }

        if (bitmap.height > 0) {
            _frameAspectRatio.value = bitmap.width.toFloat() / bitmap.height.toFloat()
        }

        val now = System.currentTimeMillis()
        val isBusy = activeAnalysisJob?.isActive == true
        if (_isAutoScanEnabled.value && !isBusy && (now - lastScanFinishedAt) >= AUTO_SCAN_COOLDOWN_MS) {
            val frameCopy = bitmap.config?.let { cfg -> bitmap.copy(cfg, false) } ?: return
            runVisionAnalysis(frame = frameCopy, isLiveAutoScan = true, saveResult = false)
        }
    }

    fun captureAndRecognizeNow() {
        val source = _selectedPhotoBitmap.value ?: latestFrameBitmap ?: return
        if (source.isRecycled) return
        val frameCopy = source.config?.let { cfg -> source.copy(cfg, false) } ?: return
        activeAnalysisJob?.cancel()
        runVisionAnalysis(frame = frameCopy, isLiveAutoScan = false, saveResult = true)
    }

    fun analyzePickedPhoto(uri: Uri) {
        viewModelScope.launch {
            val decoded = withContext(Dispatchers.IO) {
                decodeUriToBitmap(getApplication(), uri)
            }
            if (decoded == null) {
                _visionState.value = VisionUiState.Error("Could not load selected image.")
                return@launch
            }
            activeAnalysisJob?.cancel()
            val oldPhoto = _selectedPhotoBitmap.value
            _selectedPhotoBitmap.value = decoded
            if (oldPhoto != null && oldPhoto !== decoded && !oldPhoto.isRecycled) {
                oldPhoto.recycle()
            }
            if (decoded.height > 0) {
                _frameAspectRatio.value = decoded.width.toFloat() / decoded.height.toFloat()
            }
            val copy = decoded.config?.let { cfg -> decoded.copy(cfg, false) } ?: decoded
            runVisionAnalysis(frame = copy, isLiveAutoScan = false, saveResult = true)
        }
    }

    fun clearPickedPhoto() {
        val old = _selectedPhotoBitmap.value
        _selectedPhotoBitmap.value = null
        if (old != null && !old.isRecycled) {
            old.recycle()
        }
        _visionState.value = VisionUiState.Idle
        resetQa()
    }

    private fun runVisionAnalysis(
        frame: Bitmap,
        isLiveAutoScan: Boolean,
        saveResult: Boolean
    ) {
        activeAnalysisJob = viewModelScope.launch {
            if (!isLiveAutoScan || _visionState.value is VisionUiState.Idle) {
                _visionState.value = VisionUiState.Scanning
            }
            try {
                val result = visionService.recognizeObjects(frame, isLiveAutoScan = isLiveAutoScan)

                val prevAnalyzed = lastAnalyzedBitmap
                lastAnalyzedBitmap = frame
                if (prevAnalyzed != null && prevAnalyzed !== latestFrameBitmap && prevAnalyzed !== _selectedPhotoBitmap.value && !prevAnalyzed.isRecycled) {
                    prevAnalyzed.recycle()
                }

                _selectedObjectIndex.value = 0
                if (result.objects.isEmpty()) {
                    _visionState.value = VisionUiState.EmptyFrame(result.sceneCaption)
                } else {
                    if (saveResult) {
                        repository.saveScan(
                            primary = result.objects.first(),
                            allObjects = result.objects,
                            sceneCaption = result.sceneCaption,
                            bitmap = frame
                        )
                    }
                    _visionState.value = VisionUiState.Success(
                        result = result,
                        savedToHistory = saveResult
                    )
                    if (!isLiveAutoScan) {
                        resetQa()
                    }
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Object recognition timed out", e)
                if (!isLiveAutoScan) {
                    _visionState.value = VisionUiState.Error("Recognition timed out. Please try again.")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Object recognition failed", e)
                _visionState.value = VisionUiState.Error(
                    e.localizedMessage ?: "Failed to recognize objects."
                )
            } finally {
                lastScanFinishedAt = System.currentTimeMillis()
            }
        }
    }

    fun saveCurrentResultToHistory() {
        val current = _visionState.value as? VisionUiState.Success ?: return
        if (current.savedToHistory || current.result.objects.isEmpty()) return
        viewModelScope.launch {
            val thumbSource = _selectedPhotoBitmap.value ?: lastAnalyzedBitmap ?: latestFrameBitmap
            repository.saveScan(
                primary = current.result.objects.first(),
                allObjects = current.result.objects,
                sceneCaption = current.result.sceneCaption,
                bitmap = thumbSource
            )
            _visionState.value = current.copy(savedToHistory = true)
        }
    }

    fun toggleAutoScan() {
        _isAutoScanEnabled.value = !_isAutoScanEnabled.value
    }

    fun toggleCameraFacing() {
        _isFrontCamera.value = !_isFrontCamera.value
        if (_isFrontCamera.value) {
            _isFlashEnabled.value = false
        }
    }

    fun toggleFlash() {
        if (!_isFrontCamera.value) {
            _isFlashEnabled.value = !_isFlashEnabled.value
        }
    }

    fun selectObject(index: Int) {
        _selectedObjectIndex.value = index
        resetQa()
    }

    fun toggleInspectorExpanded() {
        _isInspectorExpanded.value = !_isInspectorExpanded.value
    }

    fun setInspectorExpanded(expanded: Boolean) {
        _isInspectorExpanded.value = expanded
    }

    fun askFollowUp(recognizedObject: RecognizedObject, question: String) {
        val trimmed = question.trim()
        if (trimmed.isEmpty()) return
        activeQaJob?.cancel()
        activeQaJob = viewModelScope.launch {
            _activeQaQuestion.value = trimmed
            _qaAnswer.value = ""
            _qaError.value = null
            _isQaStreaming.value = true
            _isInspectorExpanded.value = true
            try {
                val contextBitmap = _selectedPhotoBitmap.value ?: lastAnalyzedBitmap
                visionService.askFollowUpStream(
                    bitmap = contextBitmap,
                    recognizedObject = recognizedObject,
                    question = trimmed
                ).collect { partial ->
                    _qaAnswer.value = partial
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Follow-up Q&A timed out", e)
                _qaError.value = "Question timed out. Please try again."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Follow-up Q&A failed", e)
                _qaError.value = e.localizedMessage ?: "Failed to answer question."
            } finally {
                _isQaStreaming.value = false
            }
        }
    }

    fun resetQa() {
        activeQaJob?.cancel()
        _activeQaQuestion.value = null
        _qaAnswer.value = ""
        _qaError.value = null
        _isQaStreaming.value = false
    }

    fun deleteScanRecord(record: ScanRecord) {
        viewModelScope.launch {
            repository.deleteScan(record)
        }
    }

    fun clearAllHistory() {
        viewModelScope.launch {
            repository.clearAll()
        }
    }

    override fun onCleared() {
        super.onCleared()
        latestFrameBitmap?.let { if (!it.isRecycled) it.recycle() }
        lastAnalyzedBitmap?.let { if (!it.isRecycled) it.recycle() }
        _selectedPhotoBitmap.value?.let { if (!it.isRecycled) it.recycle() }
    }
}
