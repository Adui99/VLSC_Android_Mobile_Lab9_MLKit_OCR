package vn.edu.vlsc.lab9

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import androidx.core.graphics.toColorInt

/**
 * Dữ liệu khung bao văn bản đã quy đổi theo hướng xoay của ảnh đầu vào.
 * Không giữ tham chiếu ImageProxy hay Activity.
 */
data class OcrOverlayFrame(
    val boxes: List<Rect>,
    val imageWidth: Int,
    val imageHeight: Int
)

/**
 * Lớp phủ vẽ bounding box của các TextBlock lên trên CameraX PreviewView (chế độ FILL_CENTER).
 */
class OcrOverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var frame: OcrOverlayFrame? = null
    private val mappedRect = RectF()
    private val cornerRadius = 8f * resources.displayMetrics.density

    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = "#00E676".toColorInt()
        style = Paint.Style.STROKE
        strokeWidth = 2f * resources.displayMetrics.density
    }

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = "#2600E676".toColorInt()
        style = Paint.Style.FILL
    }

    fun setOverlayFrame(newFrame: OcrOverlayFrame?) {
        frame = newFrame
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val current = frame ?: return
        if (current.boxes.isEmpty() || current.imageWidth <= 0 || current.imageHeight <= 0) return
        if (width <= 0 || height <= 0) return

        // PreviewView mặc định dùng FILL_CENTER nên lấy tỷ lệ lớn hơn và căn giữa phần dư.
        val scale = maxOf(
            width.toFloat() / current.imageWidth,
            height.toFloat() / current.imageHeight
        )
        val offsetX = (width - current.imageWidth * scale) / 2f
        val offsetY = (height - current.imageHeight * scale) / 2f

        for (box in current.boxes) {
            mappedRect.set(
                box.left * scale + offsetX,
                box.top * scale + offsetY,
                box.right * scale + offsetX,
                box.bottom * scale + offsetY
            )
            canvas.drawRoundRect(mappedRect, cornerRadius, cornerRadius, fillPaint)
            canvas.drawRoundRect(mappedRect, cornerRadius, cornerRadius, strokePaint)
        }
    }
}
