# NightmareLink 1.6.0

Đồng bộ dữ liệu Minecraft lên website NIGHTMARE TCYT.

## Thay đổi 1.6.0
- Gỡ hoàn toàn tích hợp FastLogin khỏi plugin và metadata.
- AuthMe Reloaded là nguồn xác thực duy nhất, bao gồm Premium Bypass.
- ProtectedStaffGuard không còn kiểm tra PREMIUM/CRACKED và không kick vì FastLogin.
- Giữ bảo vệ tên QTV `DuongZX` và `seoni`, yêu cầu tài khoản đã đăng ký AuthMe.
- Nhúng SQLite JDBC trong JAR; lưu nhật ký sự kiện bảo mật tại `plugins/NightmareLink/database/nightmarelink-audit.db`.
- Backend/website tiếp tục dùng API hiện có; SQLite cục bộ không thay thế PostgreSQL của backend.

## Phụ thuộc
- Paper 1.20.6+
- AuthMe Reloaded 6.x
- PacketEvents 2.x nếu server kết nối trực tiếp ở offline-mode và muốn dùng AuthMe Premium Bypass.
- LuckPerms, PlayerPoints, Vault và plugin Economy cung cấp Vault.

## AuthMe Premium Bypass
AuthMe phải được cấu hình đúng theo topology của server:
- Kết nối trực tiếp, offline-mode: cài PacketEvents 2.x, bật `settings.enablePremium: true`.
- Sau khi đăng nhập bằng mật khẩu một lần, đăng ký tài khoản Premium bằng `/premium` hoặc Owner dùng `/authme premium <player>`.
- Nếu chạy sau Velocity/Bungee, phải dùng cấu hình và plugin proxy tương ứng của AuthMe, không áp dụng hướng dẫn kết nối trực tiếp một cách máy móc.
- Nếu AuthMe không xác minh được Premium, nó sẽ quay về luồng đăng nhập mật khẩu. NightmareLink không tự xác nhận Premium thay AuthMe.

## Cấu hình kết nối backend
1. Đặt `PLUGIN_SHARED_KEY` trong Render backend.
2. Điền cùng giá trị vào `plugin-key` trong config.
3. Đặt `ADMIN_SHARED_KEY` trong Render và giá trị tương ứng vào `admin-key`.
4. Không commit secret lên GitHub.

## Database
SQLite chỉ lưu audit bảo mật cục bộ. Dữ liệu tài khoản, giao dịch, đơn nạp và website vẫn do backend PostgreSQL quản lý. Không đặt file SQLite trên ổ đĩa dùng chung giữa nhiều server.

## Lệnh
- `/nmtcyt sync`
- `/nmtcyt duyet list`
- `/nmtcyt duyet <ID|player|số thứ tự>`

Các trạng thái giao dịch `processing` không được tự động chạy lại để tránh cộng trùng sau sự cố. Cần đối soát thủ công trước khi xử lý lại.
