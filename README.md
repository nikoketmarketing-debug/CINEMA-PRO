# CINECAM PRO — Android Studio starter

Phiên bản khởi đầu: **0.1.0**. Đây là bộ khung native Android/Kotlin để kiểm chứng Camera2, xem trước camera, kiểm tra năng lực thiết bị và chụp JPEG/RAW trên các thiết bị có hỗ trợ.

## Mở dự án
1. Giải nén ZIP.
2. Mở thư mục `CINECAM_PRO` bằng Android Studio.
3. Cài Android SDK Platform 35 và JDK 17.
4. Đồng bộ Gradle.
5. Chạy trên điện thoại Android thật và cấp quyền Camera.

## Tính năng đã đặt nền
- Camera2 API trực tiếp.
- Tự liệt kê camera và kiểm tra RAW_SENSOR / MANUAL_SENSOR.
- Preview qua TextureView.
- Chụp JPEG.
- Nhận RAW_SENSOR và tạo DNG bằng DngCreator khi thiết bị hỗ trợ.
- Điều khiển ISO và exposure time thủ công ở mức capture request trên camera hỗ trợ manual sensor.

## Giới hạn cần biết ở bản starter
- Đây chưa phải ứng dụng hoàn chỉnh và chưa được kiểm thử trên mọi model Android.
- Bản starter lưu `TotalCaptureResult` gần nhất để tạo DNG metadata. Đây mới là bước khởi đầu: trước khi dùng trong sản phẩm cần ghép chính xác RAW Image với CaptureResult bằng `SENSOR_TIMESTAMP`, đặc biệt khi chụp liên tiếp.
- ISO/shutter controls hiện áp dụng cho ảnh chụp, chưa được đồng bộ vào repeating preview.
- WB, focus manual, RGB curves, LUT, film simulation, waveform, video recording và Log chưa được triển khai.
- Quay Log không thể được đảm bảo trên mọi điện thoại. Cần xác minh đường xuất camera/codec và xây dựng Log encoding hợp lệ; không được gắn nhãn Log cho video SDR thông thường.
- Android 15 / API 35 và AGP 8.7.3 được dùng làm cấu hình khởi điểm; Android Studio có thể đề xuất nâng cấp plugin tùy phiên bản cài đặt.

## Kế hoạch kỹ thuật tiếp theo
1. Hoàn thiện Camera2 session và đồng bộ RAW + TotalCaptureResult theo SENSOR_TIMESTAMP.
2. Bổ sung manual preview controls, focus, WB Kelvin/tint khi HAL hỗ trợ.
3. Viết RAW pipeline native: black-level correction, demosaic, white balance, color transform, denoise, tone mapping.
4. Xây GPU color pipeline với 3D LUT `.cube`, curves và film effects.
5. Thêm video pipeline MediaCodec, kiểm tra profile/bit-depth thực tế, monitoring LUT và ghi metadata.
6. Xây device compatibility matrix và kiểm thử trên nhiều hãng.

## Nguyên tắc
Ứng dụng chỉ hiển thị và bật các chức năng mà camera/thiết bị thực sự hỗ trợ. Camera2 RAW_SENSOR cung cấp dữ liệu RAW từ đường camera HAL; không thể cam kết bỏ qua mọi xử lý phần cứng/firmware trên tất cả thiết bị.
