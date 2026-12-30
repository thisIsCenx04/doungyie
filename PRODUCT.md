<!-- impeccable:product-schema 1 -->
# Product

## Platform
adaptive

## Stack
Next.js App Router và TypeScript cho web, Flutter cho Android và iOS, Spring Boot cho API.

## Users
Người gửi quản lý từng thư. Người nhận có thể đang đau buồn, dùng điện thoại hoặc máy tính dùng chung và cần đọc thư ngay trên trình duyệt mà không phải đăng ký.

## Product Purpose
DoungYie giúp một người để lại lời nhắn và cho phép đúng người nhận đọc vào thời điểm đã chọn.

## Positioning
Thư cá nhân có kiểm soát quyền đọc. DoungYie không xác nhận tử vong hay cung cấp dịch vụ di chúc.

## Operating Context
Ưu tiên đường dẫn khách trên web. Khi mất mạng, hết hạn hoặc bị thu hồi, giải thích điều đang xảy ra và bước tiếp theo mà không tiết lộ thông tin người nhận.

## Capabilities and Constraints
DY-01 chỉ có năm nhãn giả B–F. Chọn nhãn để xem hướng dẫn xác thực. Không thu câu trả lời. Khi nối API, máy chủ quyết định quyền đọc từng thư.

## Brand Commitments
Nói nhẹ nhàng, rõ ràng bằng tiếng Việt. Không suy diễn từ việc mất liên lạc, tạo áp lực đếm ngược hoặc ép chia sẻ.

## Evidence on Hand
PLAN.md mục 2.2 và 2.3 mô tả kịch bản và trạng thái. Mẫu hiện tại nằm ở apps/web/app/page.tsx và apps/mobile/lib/main.dart.

## Product Principles
- Mỗi màn hình có một hành động chính và hướng dẫn cho trạng thái trống, chờ hoặc lỗi.
- Cho người gửi xem trước nhãn công khai và thời điểm có thể mở.
- Giữ kín thông tin liên hệ, câu hỏi và nội dung trước bước xác thực tương ứng.

## Accessibility & Inclusion
Hướng đến WCAG 2.2 AA. Hỗ trợ dấu tiếng Việt, bàn phím, focus rõ, trình đọc màn hình, zoom 200% và giảm chuyển động. Dùng chữ để diễn đạt trạng thái. Mục tiêu chạm trên app khoảng 48 dp.
