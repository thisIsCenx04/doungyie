# DoungYie — Quy tắc làm việc cho Codex và cộng tác viên

Áp dụng cho toàn repository. Đầu mỗi phiên đọc [PLAN.md](PLAN.md), nhất là phần 1, 8 và 10. Đối chiếu với mã nguồn, git status, branch và CI trước khi nhận việc. Tài liệu mô tả cả tính năng tương lai. Chỉ báo đã hoàn thành khi có bằng chứng chạy thực tế.

## 1. Bắt đầu và kết thúc một phiên

1. Trao đổi bằng tiếng Việt, dùng tiếng Anh cho identifier và commit. Giữ đúng tên DoungYie. Tóm tắt mục tiêu, mã DY, tiêu chí hoàn thành và phần có thể ảnh hưởng quyền riêng tư.
2. Chạy `git status --short --branch`, `git branch -vv`, `git remote -v` và `git log -5 --oneline` khi có lịch sử. Nếu chưa có repository, xác minh URL để lấy đúng lịch sử dự án. Không dọn thay đổi có trước của người dùng.
3. Chọn hạng mục được yêu cầu. Nếu người dùng nói “tiếp tục”, lấy việc chưa hoàn thành gần nhất có đủ phụ thuộc trong PLAN. Chia công việc thành từng thay đổi kiểm tra được. Ghi rõ đường dẫn phụ trách khi phối hợp nhiều người. Chốt OpenAPI trước khi hai client triển khai song song.
4. Viết hoặc cập nhật test cho hành vi, triển khai phần nhỏ nhất đủ nghiệm thu, chạy test liên quan, đọc diff và sửa lỗi. Không thay kiến trúc, cài dependency lớn hay định dạng lại toàn repository chỉ vì đang sửa một chức năng.
5. Khi thay đổi mốc dự án, cập nhật dòng bàn giao cuối PLAN gồm ngày, mã DY, trạng thái, test thực chạy, vướng mắc và bước kế tiếp. Không sinh thêm báo cáo Markdown mỗi phiên. Không dùng lịch sử chat làm nguồn trạng thái duy nhất.
6. Kết thúc bằng kết quả, test qua hoặc chưa chạy kèm lý do, thay đổi DB/biến môi trường, SHA trên dev và việc còn lại. Được phép merge, push dev và xóa nhánh con trên origin theo phần 2. Không tự deploy, gửi email thật hoặc xóa nhánh cục bộ.

## 2. Git và quản lý nhánh

Giữ nguyên `main` và `origin/main`. Không checkout để làm việc, commit, merge, push, xóa hoặc đổi cấu hình bảo vệ của main. Chỉ đọc mốc main để khởi tạo dev một lần. Dùng `origin/dev` làm gốc cho mọi công việc và `dev` làm đích tích hợp, kể cả sửa khẩn cấp. Không tự phát hành lên main.

### Khởi tạo dev một lần

Chạy `git fetch origin --prune` và `git ls-remote --heads origin`. Nếu đã có origin/dev, dùng nhánh đó. Nếu thiếu dev cục bộ, chạy `git branch --track dev origin/dev`. Nếu chưa có origin/dev, kiểm tra origin/main và chỉ chạy khối dưới khi chưa có dev cục bộ.

~~~powershell
git branch --no-track dev origin/main
git push -u origin dev
~~~

Nếu dev cục bộ đã tồn tại nhưng chưa có trên origin, so sánh SHA với origin/main. Nếu trùng, chỉ cần `git push -u origin dev`. Nếu khác, kiểm tra lịch sử trước khi tích hợp, không đặt lại dev hoặc đưa thay đổi chưa rõ nguồn lên remote. Nếu thiếu repository, origin hoặc mốc main, dừng để xác minh nguồn, không tự tạo hay push main.

### Bắt đầu một chức năng

Mỗi chức năng, bản sửa, test hoặc thay đổi tài liệu có một nhánh con riêng. Dùng tiền tố `feature/`, `fix/`, `refactor/`, `test/`, `chore/` hoặc `docs/`. Thay tên ví dụ bên dưới theo công việc. Kiểm tra trạng thái trước khi chuyển nhánh, giữ nguyên mọi thay đổi có sẵn. Nếu một lệnh thất bại, dừng chuỗi lệnh để xử lý nguyên nhân.

~~~powershell
git fetch origin --prune
git status --short --branch
git switch dev
git merge --ff-only origin/dev
git switch --no-track -c feature/dy-04/recipient-editor origin/dev
git status --short --branch
~~~

Nếu dev có commit riêng chưa đẩy, kiểm tra và giải quyết trước khi bắt đầu. Không tách nhánh từ một nhánh tính năng cũ. Nếu tiếp tục việc đang làm, kiểm tra lịch sử rồi chuyển về đúng nhánh đã có.

### Hoàn tất chức năng

Sau khi đạt tiêu chí, chạy test liên quan, rà diff, cập nhật PLAN khi cần và commit theo phần 3. Nếu origin/dev đã thay đổi, tích hợp mốc mới vào nhánh công việc và kiểm thử lại trước khi merge. Sau đó merge nhánh con vào dev và push dev lên origin. Không cần push nhánh con chỉ để xóa nó.

~~~powershell
git fetch origin --prune
git switch dev
git merge --ff-only origin/dev
git merge --no-ff feature/dy-04/recipient-editor -m "Merge recipient editor into dev"
git diff --check origin/dev..dev
git push origin dev
git fetch origin --prune
git merge-base --is-ancestor feature/dy-04/recipient-editor origin/dev
git ls-remote --heads origin refs/heads/feature/dy-04/recipient-editor
~~~

Xác nhận commit tích hợp đã có trên origin/dev và kiểm tra CI. Chỉ khi nhánh con đúng công việc tồn tại trên origin, kiểm tra `git merge-base --is-ancestor origin/feature/dy-04/recipient-editor origin/dev` trả mã 0 rồi chạy `git push origin --delete feature/dy-04/recipient-editor`. Kiểm tra lại bằng git ls-remote. Nếu nhánh không tồn tại, bỏ qua bước xóa. Giữ nhánh cục bộ và kết thúc trên dev.

Không xóa main, dev, nhánh khác hoặc nhánh có commit chưa tích hợp. Không xóa nhánh khi push thất bại. Nếu remote từ chối push, kiểm tra thay đổi và chính sách bảo vệ nhánh. Khi cần PR, đặt base là dev và tuân thủ CI, review. Không dùng force push, reset --hard hoặc clean -fd. Nếu lỡ làm sai nhánh, giữ công việc trên nhánh cứu hộ rồi chuyển đúng commit sang nhánh tách từ origin/dev.

## 3. Commit và pull request

Dùng Conventional Commits theo mẫu `type(scope): imperative summary`. Chọn feat, fix, test, refactor, docs, style, perf, build, ci hoặc chore. Scope gợi ý api, web, mobile, access, letters, release, db, infra. Dùng style cho định dạng mã, dùng feat hoặc fix cho thay đổi hành vi UI. Một commit cho một ý định độc lập kèm test. Đặt mã DY trong tiêu đề PR hoặc footer commit.

~~~text
feat(letters): save drafts with optimistic locking

Reject stale updates so a second device cannot overwrite a newer letter.

Refs: DY-05
~~~

- Stage theo file hoặc hunk với git add -p. Kiểm tra file mới bằng git status vì add -p có thể bỏ sót. Chạy git diff --cached --check và git diff --cached trước khi commit.
- Không chứa bí mật, ảnh chụp thư thật, .env, private key, log, node_modules, .next, target, build hoặc SDK. Giữ package-lock.json và pubspec.lock của app trong Git.
- Mặc định chỉ push dev sau khi merge theo phần 2. Nếu cần PR, chỉ push đúng nhánh con và chọn base dev. Không tự sửa lịch sử nhánh có người khác dùng chung.
- Tiêu đề PR ví dụ `[DY-08] fix(access): reject revoked reading sessions`. Mô tả lý do, phạm vi, cách chạy thử, test, ảnh trước/sau với dữ liệu giả, thay đổi schema và cách rollback. Ghi rõ rủi ro lộ dữ liệu hay mở sớm.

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
