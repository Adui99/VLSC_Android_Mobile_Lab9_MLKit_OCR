package vn.edu.vlsc.lab9

import android.os.SystemClock
import android.util.Log
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Phiên bản tối ưu:
 * - Chỉ publish khi kết quả ổn định qua STABLE_FRAMES_REQUIRED khung liên tiếp.
 * - Throttle THROTTLE_INTERVAL_MS (1000 ms) ở cả OcrAnalyzer và OcrViewModel để giảm tải CPU/pin.
 * - Hỗ trợ chế độ Quét 1 lần (requestSingleScan): xử lý đúng một khung rồi tự tạm dừng.
 *
 * Thread confinement: callback ML Kit chạy trên main thread, nên các biến candidate* và
 * lastAcceptedAtMs không cần đồng bộ hóa thêm; cờ singleScan* dùng AtomicBoolean vì được đọc/ghi
 * giữa cameraExecutor và main thread.
 * Chi phí mỗi khung: O(n) so sánh chuỗi, O(1) cho phép kiểm tra thời gian (SystemClock.elapsedRealtime).
 */
class OcrViewModel : ViewModel() {

    companion object {
        private const val TAG = "OcrViewModel"
        const val STABLE_FRAMES_REQUIRED = 3
        const val THROTTLE_INTERVAL_MS = 1000L
    }

    private val repository = OcrRepository()

    private val _recognizedText = MutableStateFlow("")
    val recognizedText: StateFlow<String> = _recognizedText.asStateFlow()

    private val _isPaused = MutableStateFlow(false)
    val isPaused: StateFlow<Boolean> = _isPaused.asStateFlow()

    private val _errorEvents = MutableSharedFlow<Int>(extraBufferCapacity = 1)
    val errorEvents: SharedFlow<Int> = _errorEvents.asSharedFlow()

    private val _overlayFrame = MutableStateFlow<OcrOverlayFrame?>(null)
    val overlayFrame: StateFlow<OcrOverlayFrame?> = _overlayFrame.asStateFlow()

    private var candidateText: String? = null
    private var candidateStreak = 0
    private var lastAcceptedAtMs = 0L

    private val singleScanPending = AtomicBoolean(false)
    private val singleScanInFlight = AtomicBoolean(false)

    /** Tạo Analyzer gắn với ViewModel. Activity không nhìn thấy repository. */
    fun createAnalyzer(): OcrAnalyzer = OcrAnalyzer(
        repository = repository,
        shouldProcess = { !_isPaused.value },
        onText = ::onTextRecognized,
        onError = ::onRecognitionError,
        minIntervalMs = THROTTLE_INTERVAL_MS,
        isSingleScanPending = { singleScanPending.get() },
        consumeSingleScan = {
            if (singleScanPending.compareAndSet(true, false)) {
                singleScanInFlight.set(true)
                true
            } else {
                false
            }
        },
        onOverlay = ::onOverlayUpdated
    )

    fun togglePause() {
        val nowPaused = !_isPaused.value
        _isPaused.value = nowPaused
        if (nowPaused) {
            singleScanPending.set(false)
            singleScanInFlight.set(false)
        } else {
            resetCandidate()
            lastAcceptedAtMs = 0L
        }
    }

    /** Cho phép đúng một khung hình được nhận diện ngay, sau đó tự động tạm dừng. */
    fun requestSingleScan() {
        resetCandidate()
        singleScanInFlight.set(false)
        singleScanPending.set(true)
        _isPaused.value = false
    }

    private fun onTextRecognized(text: String) {
        val now = SystemClock.elapsedRealtime()
        if (singleScanInFlight.compareAndSet(true, false)) {
            lastAcceptedAtMs = now
            resetCandidate()
            _recognizedText.value = text
            _isPaused.value = true
            return
        }

        if (_isPaused.value) return
        if (lastAcceptedAtMs > 0L && now - lastAcceptedAtMs < THROTTLE_INTERVAL_MS) return
        lastAcceptedAtMs = now

        if (text == candidateText) {
            if (candidateStreak < STABLE_FRAMES_REQUIRED) candidateStreak++
        } else {
            candidateText = text
            candidateStreak = 1
        }

        if (candidateStreak >= STABLE_FRAMES_REQUIRED && text != _recognizedText.value) {
            _recognizedText.value = text
        }
    }

    private fun onOverlayUpdated(frame: OcrOverlayFrame) {
        if (_isPaused.value && !singleScanInFlight.get()) return
        _overlayFrame.value = frame
    }

    private fun resetCandidate() {
        candidateText = null
        candidateStreak = 0
    }

    private fun onRecognitionError(error: Exception) {
        Log.e(TAG, "ML Kit nhận diện thất bại", error)
        _errorEvents.tryEmit(R.string.error_ocr)
        if (singleScanInFlight.compareAndSet(true, false)) {
            _isPaused.value = true
        }
    }

    override fun onCleared() {
        repository.close()
        super.onCleared()
    }
}
