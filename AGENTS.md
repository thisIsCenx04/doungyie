# DoungYie — Quy tắc làm việc cho Codex và cộng tác viên

Áp dụng cho toàn repository. Đầu mỗi phiên đọc [PLAN.md](PLAN.md), nhất là phần 1, 8 và 10. Đối chiếu với mã nguồn, git status, branch và CI trước khi nhận việc. Tài liệu mô tả cả tính năng tương lai. Chỉ báo đã hoàn thành khi có bằng chứng chạy thực tế.

## 1. Bắt đầu và kết thúc một phiên

1. Trao đổi bằng tiếng Việt, dùng tiếng Anh cho identifier và commit. Giữ đúng tên DoungYie. Tóm tắt mục tiêu, mã DY, tiêu chí hoàn thành và phần có thể ảnh hưởng quyền riêng tư.
2. Chạy `git status --short --branch`, `git branch -vv`, `git remote -v` và `git log -5 --oneline` khi có lịch sử. Nếu ZIP chưa là repository, làm theo phần 2 khi cần khởi tạo. Không dọn thay đổi có trước của người dùng.
3. Chọn hạng mục được yêu cầu. Nếu người dùng nói “tiếp tục”, lấy việc chưa hoàn thành gần nhất có đủ phụ thuộc trong PLAN. Chia công việc thành từng thay đổi kiểm tra được. Ghi rõ đường dẫn phụ trách khi phối hợp nhiều người. Chốt OpenAPI trước khi hai client triển khai song song.
4. Viết hoặc cập nhật test cho hành vi, triển khai phần nhỏ nhất đủ nghiệm thu, chạy test liên quan, đọc diff và sửa lỗi. Không thay kiến trúc, cài dependency lớn hay định dạng lại toàn repository chỉ vì đang sửa một chức năng.
5. Khi thay đổi mốc dự án, cập nhật dòng bàn giao cuối PLAN gồm ngày, mã DY, trạng thái, test thực chạy, vướng mắc và bước kế tiếp. Không sinh thêm báo cáo Markdown mỗi phiên. Không dùng lịch sử chat làm nguồn trạng thái duy nhất.
6. Kết thúc bằng kết quả, test qua hoặc chưa chạy kèm lý do, thay đổi DB/biến môi trường và việc còn lại. Không tự push, merge, deploy, xóa nhánh hoặc gửi email thật nếu chưa được giao quyền.

## 2. Git và quản lý nhánh

Dùng main cho bản phát hành, dev cho tích hợp. Mỗi nhánh ngắn hạn chỉ xử lý một mục tiêu. ZIP không chứa .git. Khi tạo repository mới, chạy từ gốc sau khi kiểm tra các tệp sẽ đưa vào Git.

~~~powershell
git init -b main
git add .gitignore .gitattributes .editorconfig .github AGENTS.md PLAN.md apps contracts infra scripts tests
git diff --cached --stat
git diff --cached --check
git commit -m "chore(repo): bootstrap DoungYie workspace"
git switch -c dev
~~~

Nếu đã có repository, bỏ qua khối khởi tạo. Chỉ thêm remote khi biết chính xác URL. Khi có quyền đẩy lần đầu, dùng `git push -u origin main` và `git push -u origin dev`. Đặt dev làm base mặc định cho PR tính năng, bảo vệ cả hai nhánh bằng CI. Tránh để nhánh cũ đã merge làm gốc cho chức năng tiếp theo.

| Loại | Ví dụ | Tách từ | Đích PR |
|---|---|---|---|
| Tính năng | feature/dy-04/recipient-editor | dev | dev |
| Sửa lỗi | fix/dy-08/expired-session | dev | dev |
| Tái cấu trúc | refactor/dy-05/letter-policy | dev | dev |
| Kiểm thử | test/dy-07/release-race | dev | dev |
| Công cụ, tài liệu | chore/dy-01/ci hoặc docs/dy-01/setup | dev | dev |
| Phát hành | release/0.1.0 | dev | main rồi đồng bộ về dev |
| Sửa khẩn cấp | hotfix/dy-08/revoke-session | main | main rồi đồng bộ về dev |

Quy trình khi đã có origin/dev và working tree sạch, thay ID và slug theo việc thực tế.

~~~powershell
git fetch origin --prune
git switch dev
git pull --ff-only origin dev
git switch -c feature/dy-04/recipient-editor
git branch --show-current
git status --short --branch
~~~

Nếu chưa có remote, chỉ switch dev rồi tạo nhánh. Nếu lệnh thất bại, kiểm tra nguyên nhân trước khi chạy lệnh tiếp. Nếu nhánh đã tồn tại, kiểm tra lịch sử và dùng switch thay vì tạo lại. Sau merge, cập nhật dev từ origin/dev. Nếu remote của nhánh cũ đã bị xóa, không đẩy lại nhánh cũ.

**Lỡ code nhầm nhánh.** Nếu chưa commit, tạo nhánh cứu hộ ngay tại trạng thái hiện tại để giữ thay đổi rồi kiểm tra base. Nếu đã commit, tạo nhánh backup từ HEAD, ghi lại SHA bằng git log, tách nhánh đúng từ dev mới nhất khi working tree sạch và cherry-pick đúng commit cần thiết. Không reset --hard, clean -fd, push --force hay xóa phần việc của người khác. Nếu PR đang trỏ main nhầm, đổi base sang dev trước khi merge và kiểm tra lại Files changed.

## 3. Commit và pull request

Dùng Conventional Commits theo mẫu `type(scope): imperative summary`. Chọn feat, fix, test, refactor, docs, style, perf, build, ci hoặc chore. Scope gợi ý api, web, mobile, access, letters, release, db, infra. Dùng style cho định dạng mã, dùng feat hoặc fix cho thay đổi hành vi UI. Một commit cho một ý định độc lập kèm test. Đặt mã DY trong tiêu đề PR hoặc footer commit.

~~~text
feat(letters): save drafts with optimistic locking

Reject stale updates so a second device cannot overwrite a newer letter.

Refs: DY-05
~~~

- Stage theo file hoặc hunk với git add -p. Kiểm tra file mới bằng git status vì add -p có thể bỏ sót. Chạy git diff --cached --check và git diff --cached trước khi commit.
- Không chứa bí mật, ảnh chụp thư thật, .env, private key, log, node_modules, .next, target, build hoặc SDK. Giữ package-lock.json và pubspec.lock của app trong Git.
- Khi được giao push, kiểm tra tên nhánh và dùng `git push -u origin HEAD` trên nhánh công việc. Xác nhận base là dev với feature/fix. Không tự sửa lịch sử nhánh có người khác dùng chung.
- Tiêu đề PR ví dụ `[DY-08] fix(access): reject revoked reading sessions`. Mô tả lý do, phạm vi, cách chạy thử, test, ảnh trước/sau với dữ liệu giả, thay đổi schema và cách rollback. Ghi rõ rủi ro lộ dữ liệu hay mở sớm. Squash merge nhánh tính năng sau CI và review. Với release/hotfix, giữ lịch sử đồng bộ main về dev.

## 4. Impeccable và thiết kế giao diện

Dùng [Impeccable](https://github.com/pbakaus/impeccable) khi thiết kế, dựng mới hoặc rà soát UI. Công cụ không được đóng gói sẵn. Từ gốc dự án, nếu Codex chưa có skill, chạy một lần trong terminal sau khi kiểm tra nguồn gói.

~~~powershell
npx impeccable@4.13.22 install --providers=codex --scope=project --no-hooks
~~~

Nạp lại Codex. Các lệnh bắt đầu bằng $ sau đây là prompt nhập vào Codex, không chạy trong PowerShell. Nếu đã có bối cảnh thiết kế, đọc và tái sử dụng, không ghi đè tùy tiện.

~~~text
$impeccable init
$impeccable critique Review the guest letter flow at 390px and desktop widths.
$impeccable audit Check keyboard access, contrast, overflow and loading states.
$impeccable polish Refine the verified issues without changing access policy.
~~~

1. Khi init, cung cấp mục đích, người dùng, bối cảnh đau buồn, thiết bị và các trạng thái trong PLAN. Kiểm tra file tạo ra trước khi stage. Không commit cache hoặc ảnh của phiên làm việc trong .impeccable/.
2. Trước khi code, xác định một hành động chính cho mỗi màn hình, thiết kế cả trạng thái rỗng, chờ, lỗi, offline, hết hạn và thu hồi. Ưu tiên đường dẫn khách không cần cài app.
3. Sau khi code, chạy critique cho phân cấp và câu chữ, audit cho khả năng tiếp cận, rồi polish từng lỗi cụ thể. Chụp lại cùng kích thước sau sửa. Với Flutter, đối chiếu thêm trên thiết bị và công cụ semantics. Nếu skill chưa dùng được, ghi rõ và rà thủ công theo checklist, không tuyên bố đã chạy.
4. Màu gợi ý nền giấy #FAF6ED, chữ #203C37, nhấn #28594C. Dùng serif cho tiêu đề thư, sans dễ đọc cho biểu mẫu, hỗ trợ dấu tiếng Việt. Dùng khoảng trắng và đường phân cách, tránh hiệu ứng tang lễ, đếm ngược gây lo sợ hoặc ép chia sẻ.
5. Nội dung mẫu “Bạn có một lời nhắn từ A”. Không khẳng định người gửi qua đời từ tín hiệu mất liên lạc. Hiện rõ khi nào có thể mở và ai xem được nhãn. Lỗi không tiết lộ sự tồn tại của email hay người nhận.
6. Kiểm tra web tại 360, 390, 768 và 1440 px, zoom 200%, bàn phím, focus và trình đọc màn hình. Mục tiêu WCAG 2.2 AA, tương phản chữ thường tối thiểu 4.5:1, mục tiêu chạm khoảng 48 dp trên app, hỗ trợ giảm chuyển động. Không phân biệt trạng thái chỉ bằng màu.

## 5. Kỷ luật triển khai

- **Spring Boot** — Java 21, Maven, package theo nghiệp vụ. Controller nhận DTO đã kiểm tra, service giữ giao dịch, domain quyết định trạng thái, repository truy cập dữ liệu. Tiêm Clock và fake sender để test. Không cấp quyền bằng cách tin ownerId do client gửi.
- **MySQL** — Flyway tạo migration mới V001__description.sql theo số kế tiếp. Không sửa migration đã chạy ở môi trường chung. Thử trên schema rỗng và bản nâng cấp. Dùng expand/migrate/contract khi đổi cột. Không chạy thao tác xóa production trong test.
- **Next.js** — App Router và TypeScript strict. Tách Server/Client Component đúng nhu cầu. Không đưa secret vào NEXT_PUBLIC_*, không cache trang đọc. Kiểm tra cookie, CSRF và việc trình duyệt khôi phục trang sau đăng xuất.
- **Flutter** — Tổ chức lib/features theo luồng, tách widget khỏi repository HTTP. Không lưu token trong SharedPreferences. Tránh ghi nội dung thư ra console hoặc báo lỗi. Dùng cùng hợp đồng lỗi với web.
- **Liên nền tảng** — cập nhật contracts/openapi.yaml cùng test trước khi đổi API. Khi đổi có nguy cơ phá app đã phát hành, duy trì phiên bản cũ trong thời gian di chuyển. Không dùng cờ hiển thị phía client thay cho kiểm tra quyền tại server.

## 6. Kiểm thử và điều kiện hoàn tất

Chạy từ gốc. Với thay đổi một phần, chạy đúng nhóm bị ảnh hưởng. Khi đổi hợp đồng, luồng xác thực, phát hành hoặc trước release, chạy cả ba nhóm.

~~~powershell
mvn -B -f apps/api/pom.xml clean verify
npm --prefix apps/web ci
npm --prefix apps/web run typecheck
npm --prefix apps/web run build
node --test tests/e2e/web.test.mjs
Push-Location apps/mobile
flutter pub get
flutter analyze
flutter test
Pop-Location
git diff --check
~~~

Test web hiện chỉ kiểm tra HTML sau build của màn hình mẫu. Khi thay bằng trang tra cứu thật, chuyển sang Playwright với fixture năm thư. CI chưa thay thế thử thiết bị, kiểm tra sự cố và khôi phục.

- Unit test cho chuyển trạng thái, chuẩn hóa, biên UTC và quyền. Integration test cho HTTP, MySQL, concurrency, lock và outbox. E2E theo AT-01 đến AT-11 ở PLAN khi chức năng tương ứng sẵn sàng.
- Sửa lỗi phải có ca tái hiện. Dùng dữ liệu giả, cố định đồng hồ, không chờ nhiều ngày hoặc gọi nhà cung cấp thật. Kiểm tra đường thất bại và ảnh hưởng phụ, không chỉ HTTP 200.
- Chặn phát hành khi còn truy cập chéo, gửi nhầm, mở sớm, lộ bí mật, mất dữ liệu hoặc migration không thể khôi phục. Không bỏ assertion hay bỏ qua test đỏ để đạt CI xanh.
- Hoàn tất khi đáp ứng tiêu chí DY, test liên quan qua, cập nhật hợp đồng và tài liệu, xem diff, kiểm tra không chứa dữ liệu riêng tư và ghi rõ phần chưa xác minh. Chỉ đánh dấu đã triển khai sau khi kiểm tra môi trường đích.
