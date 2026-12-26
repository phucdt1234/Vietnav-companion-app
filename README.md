# VietNav Companion

[English](#english) | [Tiếng Việt](#tieng-viet)

Android companion app (v1.1.0) that relays real-time navigation, speed, and road hazard data from Waze Mod and Google Maps to the VietNav Quick App (v1.3.0) on Xiaomi wearables over Xiaomi Mi Fitness Interconnect.

Wearable RPK repository: [phucdt1234/Vietnav](https://github.com/phucdt1234/Vietnav)

---

<a id="english"></a>
## English

### Supported Wearables

| Device | Display | Target Profile | Status |
| --- | --- | --- | --- |
| Xiaomi Smart Band 10 | 212x520 OLED | `band10` (BLE Protocol v4, up to 200 B) | Stable |
| Xiaomi Watch S4 (Beta) | 466x466 circular OLED | `watchs4` (BLE Protocol v4, up to 280 B) | Beta: verified on the 466x466 Xiaomi Vela emulator (`xiaomi_watch`, `vela-miwear-watch-5.0`); pending physical Watch S4 hardware verification |

Backward compatible with older VietNav v3 RPK builds (`LEGACY_V3`, up to 180 B).

### Key Features (v1.1.0 + RPK v1.3.0)

- **BLE Protocol v4 capability negotiation**: On handshake (`__hs__`), the wearable reports its protocol version and device profile (`band10` or `watchs4`). Companion automatically adapts payload fields and UTF-8 size budgets per device.
- **Jetpack Compose Material 3 UI**:
  - Three-tab navigation: Dashboard, Settings, and Test & Logs.
  - Automatic Light and Dark themes with Material You Dynamic Color on Android 12+ (API 31+) and a cobalt/slate fallback palette on Android 6 to 11.
  - Bilingual English and Vietnamese interface synced bidirectionally with the wearable (`__cfg__`).
  - Wearable Device Picker listing connected Xiaomi nodes with one-tap selection and refresh.
  - Live Payload Preview showing active direction, distance, street, ETA and remaining distance, speed and speed limit, camera/hazard alert, average speed zone, Watch S4 lane guidance and secondary turn (`then`), and exact UTF-8 byte size.
  - Raw Google Maps Notification Inspector and one-tap **Copy log** button to copy a diagnostic dump for bug reports.
- **Waze Mod Binder API** (`com.waze`, [Waze Mod](https://wazemod.io.vn/)): Direct route turns, lane guidance, secondary turn (`then_turn`), remaining trip distance, ETA, current speed, speed limits, average speed zones, camera/police/road hazard alerts, and free-roam alerts when driving without an active route.
- **Google Maps & notification fallback**: Reads Android navigation notifications (Google Maps, HERE, VietMap) with a bitmap turn-arrow classifier fallback (`GmapsIconClassifier`) when notification text omits or localizes maneuver cues.
- **Exclusive speed source**: Uses Waze Mod API speed or phone GPS speed exclusively (forced to phone GPS whenever Google Maps is active).
- **Smart haptics configuration sync**: Syncs turn approach vibration, two-tier camera and police approach vibration (`camVib`), and overspeed vibration (`overVib`) directly with VietNav RPK v1.3.0.

### Setup & Usage

1. Install the matching VietNav RPK (v1.3.0) on your wearable using Notify for Xiaomi or AstroBox.
2. Pair and sync the wearable with **Mi Fitness** and keep Mi Fitness running in the background.
3. Install VietNav Companion (v1.1.0) on your Android phone (Android 6.0 / API 23 or newer) and grant the requested Location, Notification, and Bluetooth permissions.
4. Choose your navigation source on the **Dashboard** tab:
   - **Waze Mod**: Open Waze Mod (`com.waze`), select **Auto** or **Waze Mod**, and approve the consent prompt inside Waze Mod.
   - **Google Maps**: Grant Notification Access when prompted on the Dashboard (or via Android Notification Access settings), then select **Auto** or **Google Maps**.
5. Start navigating. Use **Test & Logs** to send preset v4 test payloads or inspect raw Google Maps notifications if troubleshooting.

### Build Instructions

#### Requirements

- JDK 21 (Temurin or Microsoft Build of OpenJDK 21)
- Gradle 9.8.2
- Android SDK (compileSdk 36, minSdk 23, targetSdk 35)

#### Build and Test

```bash
gradle :app:testDebugUnitTest :app:assembleDebug :app:assembleRelease --console=plain
```

Release APK output: `app/build/outputs/apk/release/app-release.apk`

#### Signing Keystore Configuration

By default, both `debug` and `release` builds sign with `keystore/keystore.jks` included in this repository. That default keystore matches the Xiaomi XMS Wearable SDK signing certificate required for Mi Fitness Interconnect to recognize this package on stock setups.

To sign release builds with a custom keystore (locally or in CI), set these environment variables or Gradle properties:

| Variable | Purpose |
| --- | --- |
| `VIETNAV_KEYSTORE_PATH` | Path to the `.jks` keystore file |
| `VIETNAV_KEYSTORE_PASS` | Keystore password |
| `VIETNAV_KEY_ALIAS` | Key alias inside the keystore |
| `VIETNAV_KEY_PASS` | Key password |

If `VIETNAV_KEYSTORE_PATH` is unset or the file does not exist, Gradle falls back to `keystore/keystore.jks`. Note that signing with a different certificate may prevent Mi Fitness Interconnect from exposing connected Xiaomi wearables unless the certificate is authorized by Xiaomi's wearable SDK configuration.

### License & Third-Party Notices

- VietNav Companion source code is licensed under the [MIT License](LICENSE).
- Third-party SDKs, libraries (including the proprietary Xiaomi XMS Wearable SDK AAR), and trademark non-affiliation disclaimers are documented in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

---

<a id="tieng-viet"></a>
## Tiếng Việt

Ứng dụng Android đồng hành (v1.1.0) truyền dữ liệu dẫn đường, tốc độ và cảnh báo giao thông theo thời gian thực từ Waze Mod và Google Maps sang ứng dụng VietNav Quick App (v1.3.0) trên thiết bị đeo Xiaomi qua Xiaomi Mi Fitness Interconnect.

Kho mã nguồn RPK (trên vòng đeo / đồng hồ): [phucdt1234/Vietnav](https://github.com/phucdt1234/Vietnav)

### Thiết bị hỗ trợ

| Thiết bị | Màn hình | Hồ sơ giao thức | Trạng thái |
| --- | --- | --- | --- |
| Xiaomi Smart Band 10 | 212x520 OLED | `band10` (BLE Protocol v4, tối đa 200 B) | Ổn định |
| Xiaomi Watch S4 (Beta) | 466x466 OLED tròn | `watchs4` (BLE Protocol v4, tối đa 280 B) | Beta: đã kiểm thử trên trình giả lập Xiaomi Vela 466x466 (`xiaomi_watch`, `vela-miwear-watch-5.0`); đang chờ xác minh trên phần cứng Watch S4 thực tế |

Tương thích ngược với các bản VietNav RPK v3 cũ hơn (`LEGACY_V3`, tối đa 180 B).

### Tính năng chính (v1.1.0 + RPK v1.3.0)

- **Thương lượng khả năng BLE Protocol v4**: Khi bắt tay (`__hs__`), thiết bị đeo gửi phiên bản giao thức và loại thiết bị (`band10` hoặc `watchs4`). Ứng dụng tự động chọn tập trường dữ liệu và giới hạn kích thước UTF-8 phù hợp.
- **Giao diện Jetpack Compose Material 3**:
  - Ba tab chính: Điều khiển, Cài đặt, và Kiểm tra & Log.
  - Tự động chuyển Sáng/Tối kèm Dynamic Color trên Android 12+ (API 31+) và bảng màu xanh coban/xám trên Android 6 đến 11.
  - Song ngữ Tiếng Việt và Tiếng Anh, đồng bộ cài đặt hai chiều với thiết bị đeo (`__cfg__`).
  - Bộ chọn thiết bị đeo hiển thị danh sách thiết bị Xiaomi đang kết nối để chọn nhanh và làm mới.
  - Thẻ Xem trước trực tiếp hiển thị hướng rẽ, khoảng cách, tên đường, ETA và quãng đường còn lại, tốc độ và giới hạn tốc độ, cảnh báo camera/nguy hiểm, vùng tốc độ trung bình, làn đường và hướng rẽ tiếp theo (`then`) trên Watch S4, kèm dung lượng gói tin tính bằng byte UTF-8.
  - Trình soi thông báo gốc Google Maps (Raw Notification Inspector) và nút **Copy log** chép nhanh nhật ký chẩn đoán để báo lỗi.
- **Waze Mod Binder API** (`com.waze`, [Waze Mod](https://wazemod.io.vn/)): Lấy trực tiếp hướng rẽ, làn đường, hướng rẽ kế tiếp (`then_turn`), quãng đường còn lại, ETA, tốc độ, giới hạn tốc độ, vùng tốc độ trung bình, cảnh báo camera phạt nguội/CSGT/nguy hiểm, và hỗ trợ cảnh báo khi chạy tự do (free-roam) không dẫn đường.
- **Google Maps & nguồn thông báo dự phòng**: Đọc thông báo dẫn đường Android (Google Maps, HERE, VietMap) kèm bộ phân loại biểu tượng mũi tên rẽ dạng bitmap (`GmapsIconClassifier`) khi văn bản thông báo thiếu hướng rẽ.
- **Nguồn tốc độ độc quyền**: Chỉ dùng một nguồn tại một thời điểm, từ Waze Mod API hoặc GPS điện thoại (tự động dùng GPS điện thoại khi Google Maps hoạt động).
- **Đồng bộ rung cảnh báo thông minh**: Đồng bộ cấu hình rung rẽ, rung cảnh báo camera/CSGT hai mức (`camVib`) và rung quá tốc độ (`overVib`) với VietNav RPK v1.3.0.

### Hướng dẫn cài đặt và sử dụng

1. Cài bản VietNav RPK (v1.3.0) tương ứng cho thiết bị đeo bằng Notify for Xiaomi hoặc AstroBox.
2. Ghép nối và đồng bộ thiết bị đeo trong **Mi Fitness**, giữ Mi Fitness chạy nền.
3. Cài đặt VietNav Companion (v1.1.0) trên điện thoại Android (Android 6.0 / API 23 trở lên) và cấp quyền Vị trí, Thông báo, Bluetooth.
4. Chọn nguồn dẫn đường tại tab **Điều khiển**:
   - **Waze Mod**: Mở Waze Mod (`com.waze`), chọn **Auto** hoặc **Waze Mod**, sau đó đồng ý cấp quyền liên kết bên trong Waze Mod.
   - **Google Maps**: Cấp quyền Truy cập thông báo khi ứng dụng nhắc (hoặc trong Cài đặt Android), sau đó chọn **Auto** hoặc **Google Maps**.
5. Bắt đầu dẫn đường. Nếu cần kiểm tra kết nối hoặc báo lỗi, mở tab **Kiểm tra & Log** để gửi gói tin mẫu v4 hoặc sao chép nhật ký chẩn đoán.

### Hướng dẫn biên dịch (Build)

#### Yêu cầu môi trường

- JDK 21 (Temurin hoặc Microsoft Build of OpenJDK 21)
- Gradle 9.8.2
- Android SDK (compileSdk 36, minSdk 23, targetSdk 35)

#### Chạy kiểm thử và biên dịch APK

```bash
gradle :app:testDebugUnitTest :app:assembleDebug :app:assembleRelease --console=plain
```

Tệp APK bản phát hành nằm tại: `app/build/outputs/apk/release/app-release.apk`

#### Cấu hình Keystore ký APK

Mặc định, cả bản `debug` và `release` đều ký bằng tệp `keystore/keystore.jks` có sẵn trong kho mã nguồn. Chứng chỉ mặc định này khớp với chứng chỉ Xiaomi XMS Wearable SDK cần thiết để Mi Fitness Interconnect cho phép kết nối thiết bị đeo.

Để ký bản `release` bằng keystore riêng (cục bộ hoặc trên CI), thiết lập các biến môi trường hoặc thuộc tính Gradle sau:

- `VIETNAV_KEYSTORE_PATH`: Đường dẫn đến tệp `.jks`
- `VIETNAV_KEYSTORE_PASS`: Mật khẩu keystore
- `VIETNAV_KEY_ALIAS`: Tên alias khóa ký
- `VIETNAV_KEY_PASS`: Mật khẩu khóa ký

Nếu không thiết lập `VIETNAV_KEYSTORE_PATH`, Gradle tự động dùng lại `keystore/keystore.jks`. Lưu ý rằng việc ký bằng chứng chỉ khác có thể khiến Mi Fitness Interconnect không hiển thị thiết bị đeo nếu chứng chỉ chưa được Xiaomi cấp phép.

### Giấy phép và thông báo bên thứ ba

- Mã nguồn VietNav Companion được phát hành theo [Giấy phép MIT](LICENSE).
- Chi tiết về thư viện mã nguồn mở, Xiaomi XMS Wearable SDK độc quyền và tuyên bố không liên kết thương hiệu nằm trong [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
