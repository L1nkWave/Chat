# Ứng dụng di động SGU Chat

Thư mục này chứa hai ứng dụng di động:

- `sgu-app/`: ứng dụng chat cho Android và iOS, dùng cùng backend với web qua api-gateway. Xem [README của sgu-app](./sgu-app/README.md).
- `otp-app/`: ứng dụng xác thực riêng, dùng để nhận mã OTP 6 số và duyệt (Approve) hoặc từ chối (Reject) đăng nhập. Không dùng chung mã với `sgu-app`; xem [README của otp-app](./otp-app/README.md).

## Công nghệ

- React Native + Expo, TypeScript. Dùng chung một ngôn ngữ với frontend Next.js.
- Ứng dụng chat hỗ trợ Android và iOS bằng cùng mã React Native; có thể chạy bằng Expo Go. iOS cần được kiểm thử trên thiết bị thật.
- `otp-app` chạy trên Android; hỗ trợ Expo Go để phát triển/kiểm thử và vẫn giữ cách build native.

## Yêu cầu

- Node.js 20 trở lên và npm.
- Expo Go trên điện thoại: cài từ Google Play hoặc App Store. Dùng Expo Go không cần Android Studio, Android SDK hay cáp USB.
- Android Studio/Android SDK và `adb` chỉ cần khi build/chạy app Android native hoặc dùng `adb reverse`.
- Backend SGU Chat đang chạy (xem `backend/` và README gốc).

## Chạy trên điện thoại bằng Expo Go

Expo Go tải JavaScript từ máy đang chạy Expo; máy đó phải bật trong lúc thử. Điện thoại cũng phải truy cập được backend. Không dùng `localhost` trong `.env` khi kết nối qua Wi-Fi hoặc Tailscale: trên điện thoại, `localhost` là chính điện thoại.

### Cùng mạng LAN

Kết nối điện thoại và máy tính cùng Wi-Fi; lấy IP máy chạy backend bằng `ipconfig` trên Windows. Đặt IP đó trong `.env` của app. Từ thư mục gốc repo, chạy lệnh tương ứng:

| App | Cấu hình backend trong `.env` | Lệnh chạy Expo Go |
|---|---|---|
| `sgu-app` | `EXPO_PUBLIC_API_URL=http://<IP-backend>:8080`<br>`EXPO_PUBLIC_WS_URL=ws://<IP-backend>:9090` | `cd app\sgu-app`<br>`npx.cmd expo start --lan --port 8090` |
| `otp-app` | `EXPO_PUBLIC_API_URL=http://<IP-backend>:8080` | `cd app\otp-app`<br>`npx.cmd expo start --lan --port 8091` |

Mở Expo Go và quét QR. Tránh Wi-Fi khách hoặc mạng bật client isolation. Xem README từng app để biết đầy đủ bước cài dependencies, cấu hình `.env` và xử lý lỗi.

### Khác mạng bằng Tailscale

Cài và đăng nhập Tailscale trên điện thoại và máy chạy backend bằng cùng một tailnet. Máy chạy Expo cũng cần Tailscale nếu đó đồng thời là máy backend. Khi khác mạng, Tailscale dùng để điện thoại truy cập API; Metro được Expo Go truy cập qua tunnel.

1. Dùng IP Tailscale của **máy backend** trong `EXPO_PUBLIC_API_URL` và `EXPO_PUBLIC_WS_URL` (chỉ `sgu-app` dùng biến WebSocket). Trên Windows, xem IP bằng `tailscale ip -4`.
2. Từ thư mục gốc repo, chạy Expo Go bằng tunnel tương ứng:

   ```powershell
   cd app\sgu-app
   npx.cmd expo start --tunnel --port 8090 --clear
   ```

   Với `otp-app`, dùng `cd app\otp-app` và `npx.cmd expo start --tunnel --port 8091 --clear`.
3. Quét QR bằng Expo Go. Máy chạy Expo và điện thoại cần truy cập Internet để dùng tunnel Expo.
4. Cho phép điện thoại truy cập các cổng backend qua tailnet: `8080`, thêm `9090` cho WebSocket của `sgu-app`. Không cần mở các cổng này ra Internet công cộng.

`--clear` xóa cache Metro; có thể bỏ ở những lần chạy tiếp theo nếu không gặp bundle cũ hoặc lỗi cache. Tunnel chỉ chuyển kết nối tới Metro, không thay thế Tailscale để app gọi API/backend.

## Chạy native bằng USB

Để build app Android riêng, cắm USB, bật USB debugging, rồi xem hướng dẫn `npx expo run:android` và `adb reverse` trong README của từng app. Cách này cần Android Studio/Android SDK; các lệnh `adb reverse` phải chạy lại sau khi cắm lại cáp.

## Trạng thái kiểm thử

| Ứng dụng | Android | iOS |
|---|---|---|
| sgu-app: đăng nhập, giữ phiên, chat, sửa và thu hồi tin, nhóm | Đã chạy thử | Chưa kiểm thử |
| otp-app: nhận OTP 6 số, duyệt Approve và Reject | Đã chạy thử | Chưa kiểm thử |