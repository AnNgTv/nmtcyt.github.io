# NightmareLink 1.5.1

Đồng bộ dữ liệu Minecraft lên website NIGHTMARE TCYT.

## Nguồn dữ liệu chính
- Rank: LuckPerms primary group.
- Xu: PlayerPoints API theo UUID.
- Tiền: Vault Economy provider (EssentialsX Economy).
- Tài khoản: tên người chơi Minecraft trùng tên AuthMe để backend ghép hồ sơ website.

Plugin gửi snapshot khi người chơi vào server, theo chu kỳ `sync-seconds` (mặc định 60 giây), và theo lệnh `/nmtcyt sync`.

## Phụ thuộc
- Paper 1.20.6+
- AuthMe Reloaded
- LuckPerms
- PlayerPoints
- Vault
- EssentialsX (cung cấp Economy cho Vault)

## Cấu hình bảo mật
1. Tạo một chuỗi bí mật riêng bằng `openssl rand -hex 32`.
2. Đặt chuỗi đó làm biến môi trường `PLUGIN_SHARED_KEY` trong Render backend.
3. Điền đúng cùng chuỗi vào `plugins/NightmareLink/config.yml` tại `plugin-key`.
4. Không commit hoặc gửi chuỗi bí mật lên GitHub/Discord.
5. Khởi động lại backend và Minecraft server.

`api-base-url` mặc định trỏ đến backend Render. Chỉ dùng HTTPS.

## API
Plugin gửi `POST /internal/sync/player` với UUID, username, rank, points và balance. Backend xác thực bằng `X-Plugin-Key` và lưu snapshot trong MySQL table `nightmare_player_sync`.

Website dùng `/api/auth/me`, `/api/player/:username` và `/api/top-players` để đọc snapshot. Snapshot cuối cùng vẫn được giữ khi người chơi offline; thời gian cập nhật được trả về trong `syncedAt`.

## NightmareLink 1.2.0 — Website → Minecraft credits

Trang `/profile/` cho phép tài khoản đã đăng nhập tạo yêu cầu cộng `points` hoặc `money` (tối đa 1.000.000 mỗi yêu cầu). Yêu cầu chỉ ở trạng thái `pending` và KHÔNG tự cộng tài nguyên.

Quản trị viên phải xác minh giao dịch/ủy quyền độc lập rồi mới duyệt qua backend:

```sh
curl -X POST 'https://minecraftrechargebackend.onrender.com/internal/commands/REQUEST_UUID/approve' \\
  -H 'X-Admin-Key: YOUR_ADMIN_SHARED_KEY'
```

Cấu hình `ADMIN_SHARED_KEY` trên Render bằng một chuỗi ngẫu nhiên riêng (không dùng lại `PLUGIN_SHARED_KEY`). Không đưa khóa vào website, GitHub, Discord hoặc gửi trong chat. Plugin dùng `PLUGIN_SHARED_KEY` để nhận yêu cầu đã duyệt, áp dụng PlayerPoints/Vault trên server thread, rồi xác nhận trạng thái.

Trạng thái `processing` không được tự động chạy lại sau khi server/backend gặp sự cố giữa lúc cộng và lúc xác nhận. Quản trị viên cần kiểm tra số dư trong game trước khi xử lý thủ công để tránh cộng trùng.


## Protected Staff Names and Java Premium Verification

`ProtectedStaffGuard` protects the reserved usernames configured under `protected-staff.names`.

Initial NIGHTMARE TCYT list:
- `seoni`
- `DuongZX`

For protected names, `PREMIUM` from FastLogin passes the Premium gate and `CRACKED` is denied. If FastLogin reports `UNKNOWN`, is unavailable, or its API cannot be read, the plugin no longer kicks the player: it requires the existing AuthMe password instead and writes a warning to the server log. This fallback prevents false disconnects but does not count as Premium verification. FastLogin performs the Mojang session ownership check; this plugin does not inspect client files, collect Microsoft credentials, or use fixed-IP binding. Ordinary Java crack names and Bedrock players using other names are not affected.

### Required server setup

1. Keep the Paper server in offline mode. Do not switch the entire server to online mode.
2. Install a compatible FastLogin Bukkit build and its required ProtocolLib dependency. FastLogin's official setup documents the Paper/Spigot offline-mode path and AuthMe 5.x integration: https://code.brunner.ninja/TuxCoding/FastLogin
3. In FastLogin, have each QTV sign in with their own genuine Java account and complete FastLogin's `/premium` confirmation. FastLogin must recognize each protected account as `PREMIUM` before testing.
4. For each QTV, run FastLogin's `/premium` flow while logged in with the genuine Java account and complete its confirmation. Confirm `seoni` and `DuongZX` are already registered in AuthMe. FastLogin's AuthMe integration may handle premium auto-login; otherwise the QTV must complete AuthMe login.
5. Keep `protected-staff.require-premium-auth: true` in `plugins/NightmareLink/config.yml`.
6. Ensure the unauthenticated/default LuckPerms group has no staff permissions. Never grant OP from a username alone.
7. Restart the server and test with a separate non-premium account using a reserved QTV name. Then test each QTV account from a different network/device. Do not use the QTV accounts' passwords in this repository or Discord.

Security alerts are queued through the existing backend and delivered by the Discord bot to `Security` and `Qtv-staff`, without role mentions. No IP address is bound to a QTV account, so changing networks/devices is supported.

**Security boundary:** This protects the reserved Java names using FastLogin's session verification. It does not provide a universal client scan and does not prove account ownership through screenshots or a typed password. Keep the backend/plugin shared key private. Install and test FastLogin before relying on the protected staff gate.
