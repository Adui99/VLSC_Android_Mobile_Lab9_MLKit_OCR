package vn.edu.vlsc.lab9

import android.os.SystemClock
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.mlkit.vision.common.InputImage

/**
 * Chuyển ImageProxy -> InputImage -> TextRecognizer.
 *
 * Invariant: imageProxy.close() phải được gọi đúng một lần cho mỗi khung hình,
 * kể cả khi bỏ qua khung, khi thành công và khi thất bại.
 *
 * Chi phí mỗi khung (YUV_420_888, 1920x1080):
 * - Bộ nhớ khung: 1920 * 1080 * 1.5 = 3 110 400 byte (~2.97 MiB).
 * - Thời gian: O(W * H) cho chuyển đổi định dạng, do ML Kit thực hiện.
 * - Analyzer không sao chép khung. InputImage.fromMediaImage chỉ bọc tham chiếu.
 *
 * Analyzer không giữ tham chiếu Activity, chỉ giữ lambda trả về ViewModel.
 */
@OptIn(ExperimentalGetImage::class)
class OcrAnalyzer(
    private val repository: OcrRepository,
    private val shouldProcess: () -> Boolean,
    private val onText: (String) -> Unit,
    private val onError: (Exception) -> Unit,
    private val minIntervalMs: Long = 0L,
    private val nowMs: () -> Long = { SystemClock.elapsedRealtime() },
    private val isSingleScanPending: () -> Boolean = { false },
    private val consumeSingleScan: () -> Boolean = { false },
    private val onOverlay: (OcrOverlayFrame) -> Unit = {}
) : ImageAnalysis.Analyzer {

    @Volatile
    private var lastCompletedAtMs: Long = 0L

    override fun analyze(imageProxy: ImageProxy) {
        val singleScan = isSingleScanPending()
        // Tạm dừng: bỏ khung ngay để tiết kiệm CPU và pin.
        if (!singleScan && !shouldProcess()) {
            imageProxy.close()
            return
        }

        // Throttle: bỏ qua khung nếu chưa đủ khoảng thời gian tối thiểu kể từ lần nhận diện trước.
        val now = nowMs()
        if (!singleScan && minIntervalMs > 0L &&
            lastCompletedAtMs > 0L && now - lastCompletedAtMs < minIntervalMs
        ) {
            imageProxy.close()
            return
        }

        val mediaImage = imageProxy.image
        if (mediaImage == null) {
            imageProxy.close()
            return
        }

        if (singleScan && !consumeSingleScan()) {
            imageProxy.close()
            return
        }

        val rotationDegrees = imageProxy.imageInfo.rotationDegrees
        val rotatedWidth = if (rotationDegrees == 90 || rotationDegrees == 270) {
            imageProxy.height
        } else {
            imageProxy.width
        }
        val rotatedHeight = if (rotationDegrees == 90 || rotationDegrees == 270) {
            imageProxy.width
        } else {
            imageProxy.height
        }

        val inputImage = InputImage.fromMediaImage(mediaImage, rotationDegrees)

        repository.process(inputImage)
            .addOnSuccessListener { visionText ->
                val boxes = visionText.textBlocks.mapNotNull { it.boundingBox }
                onOverlay(OcrOverlayFrame(boxes, rotatedWidth, rotatedHeight))
                onText(visionText.text)
            }
            .addOnFailureListener { error -> onError(error) }
            .addOnCompleteListener {
                lastCompletedAtMs = nowMs()
                imageProxy.close()
            }
    }
}
