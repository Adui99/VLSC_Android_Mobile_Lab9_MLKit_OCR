# Lab 9 — VLSC Smart OCR Scanner

- **Họ và tên:** Hoàng Khương Duy
- **MSSV:** 2500114656

Ứng dụng Android nhận diện văn bản trực tiếp từ camera (**On-device AI**) sử dụng **CameraX** và **Google ML Kit Text Recognition v2 (bundled 16.0.1)**. Toàn bộ quá trình suy luận chạy cục bộ trên thiết bị, không cần Internet và không gửi ảnh ra ngoài.

## Mục đích

- Thực hành đường ống xử lý khung hình thời gian thực: `CameraX ImageAnalysis` → `InputImage` → `TextRecognizer` → `Text`.
- So sánh **On-device AI (ML Kit)** với **Cloud AI (Gemini API)** về độ trễ, chi phí, quyền riêng tư và giới hạn ngữ nghĩa.
- Áp dụng kiến trúc **MVVM** (`ViewModel` + `StateFlow`/`SharedFlow`), **ViewBinding**, **Material 3** và quản lý vòng đời tài nguyên (`ImageProxy`, `ExecutorService`, `TextRecognizer`).

## Tính năng chính

- **Quét trực tiếp (Live OCR)**: nhận diện chữ liên tục từ camera sau ở độ phân giải mục tiêu `1920×1080` (`STRATEGY_KEEP_ONLY_LATEST`).
- **Chống nhảy chữ (Giai đoạn 3)**: chỉ cập nhật `TextView` khi kết quả ổn định qua `STABLE_FRAMES_REQUIRED = 3` khung liên tiếp.
- **Throttle 1000 ms (Giải pháp D)**: giới hạn tần suất nhận diện tối thiểu `1000 ms` giữa hai lần suy luận ở cả `OcrAnalyzer` và `OcrViewModel` để giảm tải CPU và pin.
- **Quét 1 lần (`requestSingleScan()`)**: cho phép xử lý ngay đúng 1 khung hình rồi tự động tạm dừng để người dùng dễ đọc và sao chép.
- **Tạm dừng / Tiếp tục quét**: khi tạm dừng, `OcrAnalyzer` đóng và bỏ khung ngay lập tức, không gọi ML Kit.
- **Sao chép văn bản**: đưa kết quả đã quét vào clipboard qua nút *Sao chép văn bản*.
- **Hoạt động hoàn toàn offline**: sử dụng mô hình **bundled** (`com.google.mlkit:text-recognition:16.0.1`), không cần tải module qua Google Play Services lần đầu.
- **Quản lý vòng đời an toàn**:
  - Đóng `imageProxy.close()` đúng một lần trong mọi nhánh (`shouldProcess == false`, throttled, `mediaImage == null`, race condition single scan, và `addOnCompleteListener`).
  - Luôn truyền đúng `imageProxy.imageInfo.rotationDegrees`.
  - Giải phóng đúng thứ tự trong `onDestroy()`: `clearAnalyzer()` → `unbindAll()` → `cameraExecutor.shutdown()`, và đóng `repository.close()` trong `OcrViewModel.onCleared()`.
- **Phần mở rộng — Overlay khung bao văn bản (`OcrOverlayView`)**: vẽ khung chữ nhật (`Text.TextBlock.boundingBox`) lên trên `PreviewView` theo đúng hướng xoay ảnh và tỷ lệ `FILL_CENTER`, đóng băng đồng bộ khi tạm dừng hoặc Quét 1 lần.

## Cấu trúc mã nguồn

```text
app/src/main/
├── AndroidManifest.xml
├── java/vn/edu/vlsc/lab9/
│   ├── MainActivity.kt      # View: xin quyền CAMERA, gắn CameraX, quan sát StateFlow
│   ├── OcrViewModel.kt      # ViewModel: StateFlow, chốt ổn định 3 khung, throttle 1000 ms, quét 1 lần
│   ├── OcrAnalyzer.kt       # ImageAnalysis.Analyzer: throttle, chuyển ImageProxy -> InputImage -> ML Kit
│   ├── OcrOverlayView.kt    # Mở rộng: vẽ bounding box của các TextBlock lên PreviewView
│   └── OcrRepository.kt     # Repository: bọc TextRecognizer (bundled)
└── res/
    ├── layout/activity_main.xml
    └── values/
        ├── strings.xml
        └── themes.xml
gradle/libs.versions.toml
app/build.gradle.kts
```

## Yêu cầu môi trường

- Android Studio hỗ trợ **Android Gradle Plugin 9.5.3** (built-in Kotlin) và **Gradle 9.6.0**
- `compileSdk = 37`, `targetSdk = 37`, `minSdk = 24`
- **CameraX**: `1.6.2` (`camera-core`, `camera-camera2`, `camera-lifecycle`, `camera-view`)
- **ML Kit Text Recognition (bundled)**: `com.google.mlkit:text-recognition:16.0.1`
- Thiết bị Android thật (khuyến nghị) có camera sau hoặc Emulator cấu hình camera Virtual Scene.

## Các bước chạy thử

1. Clone repository:
   ```bash
   git clone https://github.com/Adui99/VLSC_Android_Mobile_Lab9_MLKit_OCR.git
   cd VLSC_Android_Mobile_Lab9_MLKit_OCR
   ```
2. Mở dự án bằng Android Studio và chờ Gradle Sync hoàn tất.
3. Kết nối thiết bị thật (hoặc khởi chạy Emulator có camera) và nhấn **Run**.
4. Cấp quyền truy cập **Camera** khi ứng dụng yêu cầu.
5. Đưa thẻ sinh viên, hóa đơn hoặc trang giấy có chữ rõ nét vào khung camera:
   - Quan sát kết quả tự động cập nhật ở chế độ quét trực tiếp (sau khi ổn định 3 khung).
   - Nhấn **Quét 1 lần** để chụp và chốt kết quả ngay lập tức (ứng dụng tự chuyển sang tạm dừng).
   - Nhấn **Tạm dừng quét / Tiếp tục quét** để đóng băng hoặc tiếp tục luồng quét.
   - Nhấn **Sao chép văn bản** để lưu chuỗi văn bản vào bộ nhớ tạm.
6. Kiểm tra Logcat với bộ lọc tag `MainActivity` và `OcrViewModel`.

## Ảnh chụp màn hình

| Quét trực tiếp | Quét 1 lần |
| :---: | :---: |
| <img src="screenshots/scan_live.png" alt="Quét trực tiếp" width="260" /> | <img src="screenshots/scan_one_shot.png" alt="Quét 1 lần" width="260" /> |

## Giới hạn đã biết

- **Dấu tiếng Việt**: mô hình Latin bundled (`16.0.1`) không được huấn luyện riêng cho dấu tiếng Việt chồng. Một số ký tự như `ệ`, `ữ`, `ổ`, `ơ`, `ư`, `đ` có thể bị nhận sai hoặc mất dấu; đường kẻ bảng trong hóa đơn có thể bị đọc nhầm thành ký tự.
- **Điều kiện ảnh**: ảnh mờ, thiếu sáng, bị lóa, chữ quá nhỏ hoặc chữ viết tay có thể trả về chuỗi rỗng hoặc sai ký tự.
- **Không hiểu ngữ nghĩa**: ML Kit chỉ trích xuất chuỗi chữ và vị trí (`TextBlock`, `Line`, `Element`). Để phân tích ngữ nghĩa hóa đơn/giấy tờ, cần kiến trúc hybrid: ML Kit quét nhanh trên máy rồi gửi văn bản đã kiểm tra lên Cloud AI (như Gemini API).
- **Chế độ độ phân giải 1080p**: mỗi khung `YUV_420_888` kích thước `1920×1080` chiếm khoảng `2.97 MiB` RAM; ứng dụng đã kết hợp `STRATEGY_KEEP_ONLY_LATEST` và throttle `1000 ms` để hạn chế tiêu thụ CPU và pin.

## Các mốc Git (Tags)

- `v0-init`: Khởi tạo dự án và `.gitignore` chuẩn.
- `v1-starter`: Cấu hình Gradle (AGP 9.5.3 built-in Kotlin), Manifest, strings, themes và layout.
- `v2-core`: Cài đặt `OcrRepository`, `OcrAnalyzer`, `OcrViewModel` và `MainActivity`.
- `v3-refactor`: Tối ưu chốt văn bản ổn định 3 khung, độ phân giải 1080p, throttle 1000 ms và chế độ Quét 1 lần (chỉ thay đổi `OcrViewModel.kt` và `MainActivity.kt` so với `v2-core`).
- `v4-final`: Tài liệu `README.md`, `ai-disclosure.md` và ảnh chụp minh chứng trong `screenshots/`.
