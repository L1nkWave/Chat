# sgu-app

Ứng dụng chat SGU Chat cho Android và iOS, dùng chung backend và tài khoản với web.

## Chức năng

- Đăng nhập bằng tài khoản do nhà trường cấp, bắt buộc đổi mật khẩu ở lần đầu.
- ADMIN và ROOT đăng nhập bằng cách duyệt trên app `otp-app` (chọn đúng số đối chiếu), hoặc nhập mã 2FA.
- Giữ phiên tự động: khi access token hết hạn, app đổi token mới bằng refresh token lưu trên máy. Nếu refresh cũng hết hạn hoặc bị thu hồi, app quay về màn đăng nhập và báo "Phiên đăng nhập đã hết hạn".
- Danh sách hội thoại, gửi và nhận tin nhắn theo thời gian thực qua ws-server.
- Sửa tin chữ đã gửi, thu hồi tin của mình (giữ lâu trên tin nhắn). Mọi thay đổi hiện realtime cho cả đoạn chat.
- Gửi tệp và ảnh, tải về, mở tệp, lưu ảnh vào thư viện.
- Nhắn riêng, tạo nhóm, mời và xoá thành viên, đổi vai trò, đổi tên nhóm (realtime cho thành viên khác), rời nhóm. Quản trị viên nhóm mới thực hiện quản lý.
- Lời mời vào nhóm: xem, tham gia hoặc từ chối. Lời mời mới hiện ngay khi có.
- Ghim đoạn chat (tối đa 5), ẩn đoạn chat khỏi danh sách của mình (giữ lâu trên đoạn chat).
- Thông tin đoạn chat (chạm vào nút ⋮ trên thanh tiêu đề): danh sách thành viên, kho ảnh và tệp, đổi tên, rời nhóm.
- Báo cáo tin nhắn của người khác (giữ lâu trên tin nhắn).

Ngoài phạm vi hiện tại: thông báo đẩy khi có tin mới.

## Chạy bằng Expo Go (Android và iOS)

Cài Expo Go từ Google Play hoặc App Store. Đảm bảo api-gateway (cổng `8080`) và ws-server (cổng `9090`) đang chạy. Expo Go tải JavaScript từ máy tính đang chạy Metro, nên máy tính phải bật trong lúc sử dụng.

### Cùng mạng LAN

1. Kết nối điện thoại và máy tính cùng Wi-Fi. Trên máy backend, chạy `ipconfig` và lấy IPv4 của card mạng đang dùng. Tránh Wi-Fi khách hoặc mạng bật client isolation.
2. Tạo `app/sgu-app/.env` và thay `<IP-may-chay-backend>` bằng địa chỉ trên:

   ```dotenv
   EXPO_PUBLIC_API_URL=http://<IP-may-chay-backend>:8080
   EXPO_PUBLIC_WS_URL=ws://<IP-may-chay-backend>:9090
   ```

   Không dùng `localhost` hoặc `127.0.0.1` trên điện thoại.
3. Trong PowerShell:

   ```powershell
   cd app\sgu-app
   npm.cmd install
   npx.cmd expo start --lan --port 8090
   ```

4. Mở Expo Go trên Android/iPhone và quét QR. Cho phép ứng dụng truy cập mạng nội bộ nếu được hỏi.

### Khác mạng bằng Tailscale

Cài và đăng nhập Tailscale trên điện thoại và máy chạy backend bằng cùng một tailnet. Nếu Expo và backend chạy cùng máy, cài Tailscale trên máy đó và điện thoại. Tailscale cho phép app gọi backend; Expo Go tải JavaScript từ Metro qua tunnel Expo.

1. Trên Windows, lấy IP Tailscale của máy backend bằng `tailscale ip -4`.
2. Đặt IP đó vào hai biến trong `app/sgu-app/.env`:

   ```dotenv
   EXPO_PUBLIC_API_URL=http://100.x.y.z:8080
   EXPO_PUBLIC_WS_URL=ws://100.x.y.z:9090
   ```

   Thay `100.x.y.z` bằng IP thật của máy backend. Nếu máy chạy Expo khác máy backend, hai biến này vẫn phải trỏ đến máy backend.
3. Từ thư mục gốc repo, chạy Metro qua tunnel:

   ```powershell
   cd app\sgu-app
   npx.cmd expo start --tunnel --port 8090 --clear
   ```

4. Quét QR bằng Expo Go. Điện thoại và máy chạy Expo cần truy cập Internet để tunnel hoạt động.

Cho phép điện thoại truy cập api-gateway (`8080`) và ws-server (`9090`) qua tailnet; kiểm tra tailnet ACL/grants nếu kết nối backend không được. Không cần mở các cổng backend ra Internet công cộng. `--clear` xóa cache Metro, có thể bỏ ở các lần chạy tiếp theo nếu không gặp bundle cũ hoặc lỗi cache. Tunnel chỉ dùng cho Metro; API và WebSocket vẫn kết nối trực tiếp qua Tailscale.

## Chạy Android native

Expo Go bổ sung lựa chọn chạy trên cả Android và iOS; cách build native Android vẫn dùng được. Cần Android Studio/Android SDK và bật USB debugging trên điện thoại. Với USB, đặt `.env` như sau:

```dotenv
EXPO_PUBLIC_API_URL=http://localhost:8080
EXPO_PUBLIC_WS_URL=ws://localhost:9090
```

Sau đó chạy trong PowerShell tại `app/sgu-app`:

```powershell
adb reverse tcp:8080 tcp:8080
adb reverse tcp:9090 tcp:9090
npx.cmd expo run:android
```

Chạy lại `adb reverse` sau khi cắm lại cáp. Nếu `adb` không được nhận dạng, dùng đường dẫn đầy đủ tới `%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe`. Khi không dùng USB, đặt URL trong `.env` thành IP LAN/Tailscale mà điện thoại truy cập được.

Kiểm tra kiểu dữ liệu: `npx tsc --noEmit`. Xem thêm cách dùng `adb` và `otp-app` trong `app/README.md`.

Lưu ý khi backend thay đổi: `docker restart` không build lại image. Phải chạy `docker compose up -d --build --no-deps <tên service>` trong thư mục `backend/`. Tên service của ws-server là `ws-server-1`.

## Cấu trúc

```
sgu-app/
  App.tsx                   điểm vào, điều hướng theo state, xử lý phiên hết hạn
  index.ts                  đăng ký App với Expo
  src/api/                  gọi REST và WebSocket
    client.ts               apiFetch: gắn token, tự đổi token khi 401
    auth.ts                 đăng nhập, 2FA, đổi mật khẩu, đăng xuất
    chats.ts                danh sách chat, tin nhắn, sửa và thu hồi (REST dự phòng)
    groups.ts               nhóm, thành viên, lời mời, ghim, kho ảnh và tệp, báo cáo
    chatSocket.ts           WebSocket realtime (tin, sửa, thu hồi, đổi tên, thành viên)
    files.ts, session.ts    tải tệp, kiểm tra phiên
  src/components/           modal và thành phần dùng chung (thông tin nhóm, lời mời, xem ảnh, báo cáo...)
  src/screens/              đăng nhập, đổi mật khẩu, danh sách chat, phòng chat
  src/storage/tokens.ts     lưu access token và refresh token (SecureStore)
  src/utils/, src/theme.ts  định dạng và giao diện dùng chung
  src/config.ts             địa chỉ API và WebSocket
```

`src/app/` và `src/state/` là phần còn sót từ thời dùng Expo Router, không được `App.tsx` sử dụng. Có thể xoá cả hai thư mục.

## Ghi chú cho lập trình viên

- Access token và refresh token lưu bằng `expo-secure-store` (khoá `sgu_access_token`, `sgu_refresh_token`), không lưu trong AsyncStorage.
- Mọi yêu cầu từ app gửi header `X-Client: mobile`. Máy chủ chỉ trả refresh token trong nội dung JSON khi có header này. Web không nhận và vẫn dùng cookie.
- Đổi token: `apiFetch` gặp 401 thì gọi `/api/v1/auth/refresh-tokens` với header `X-Refresh-Token`, lưu cặp token mới (máy chủ xoay vòng refresh token, mỗi token chỉ dùng một lần). Nhiều yêu cầu 401 cùng lúc chỉ gọi refresh một lần.
- Tin nhắn realtime gửi qua WebSocket theo khung `path=...`. Sửa và thu hồi có đường REST dự phòng khi chưa kết nối realtime.
- Không để mật khẩu hay token trong mã nguồn; đọc từ biến môi trường.
- Giao diện và API được dùng chung trên Android và iOS. Mở tệp tải về dùng trình xem tài liệu của hệ điều hành. iOS cần được kiểm thử bằng Expo Go trên thiết bị thật.