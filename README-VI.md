# NIGHTMARE TCYT

Website chính thức của NIGHTMARE TCYT, triển khai trên GitHub Pages:

- Website: https://anngtv.github.io/nmtcyt.github.io/
- Backend: https://minecraftrechargebackend.onrender.com
- Máy chủ Minecraft: snow.pikamc.vn:25013

## Kiến trúc hiện tại

- Website là frontend tĩnh trên GitHub Pages.
- Backend Express chạy trên Render.
- Dữ liệu giao dịch và tài khoản được lưu bằng MySQL.
- Tích hợp chuyển khoản tự động qua SePay được xử lý tại backend, không phải trong JavaScript phía trình duyệt.
- Plugin Minecraft xác thực với backend bằng khóa plugin cấu hình riêng ở môi trường máy chủ.

## SePay

Webhook đang dùng:

`POST https://minecraftrechargebackend.onrender.com/webhooks/sepay`

Backend xác minh chữ ký HMAC-SHA256 từ `X-SePay-Timestamp` và `X-SePay-Signature`, kiểm tra giao dịch tiền vào, tài khoản nhận, mã đơn, số tiền và mã giao dịch trùng lặp.

Payload JSON và `application/x-www-form-urlencoded` được hỗ trợ. Không gửi secret vào website, repository hoặc cuộc trò chuyện.

Cấu hình thanh toán được đặt trong Render Environment của backend. Tham khảo hướng dẫn vận hành tại:

https://github.com/AnNgTv/MinecraftRechargeBackend/blob/master/PAYMENTS_SETUP.md

## Bảo mật

- Không commit `JWT_SECRET`, `SEPAY_WEBHOOK_SECRET`, khóa plugin hoặc mật khẩu database.
- Không thay đổi khóa plugin hiện tại khi cập nhật website.
- JWT dùng HS256 và thời hạn 7 ngày; backend chỉ chấp nhận thuật toán HS256 và kiểm tra tên tài khoản trong token.
- Website đang dùng GitHub Pages project path `/nmtcyt.github.io/`. Các đường dẫn tuyệt đối có tiền tố này là có chủ đích, không đổi sang đường dẫn gốc khi chưa chuyển sang custom domain.

## Kiểm tra sau triển khai

1. Mở website và kiểm tra các trang chính.
2. Kiểm tra `GET /api/payments/config` trả về `enabled: true` khi cấu hình ngân hàng/SePay đầy đủ.
3. Tạo đơn thử nghiệm khi đã đăng nhập, kiểm tra đúng số tiền và nội dung chuyển khoản.
4. Chỉ thực hiện giao dịch thật giá trị nhỏ sau khi đã xác nhận tài khoản nhận và webhook trên SePay.
5. Đối chiếu trạng thái đơn trong website và log backend.

Không tự đánh dấu đơn đã thanh toán hoặc cấp điểm dựa trên ảnh biên nhận.
