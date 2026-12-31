# DoungYie — Kế hoạch phát triển web và ứng dụng di động

**Bản 0.1 · 30/12/2026 · Trạng thái khởi tạo**  
[Chạy dự án](#start) · [Nghiệp vụ](#flows) · [Thiết kế dữ liệu](#data) · [API](#api) · [Lộ trình](#roadmap) · [Quy tắc làm việc](AGENTS.md)

DoungYie lưu thư, hình ảnh và giọng nói để một người có thể gửi lại điều chưa kịp nói. Người gửi A quản lý từng thư trên web hoặc app. Người nhận B chỉ cần trình duyệt. Thành công đầu tiên của sản phẩm là B tìm được A, đọc đúng thư dành cho mình và không thể xem nội dung của C, D, E hoặc F.

<a id="start"></a>
## 1. Bắt đầu từ bộ khung

| Thành phần | Có trong ZIP | Còn phải xây dựng |
|---|---|---|
| apps/api | Java 21, Spring Boot 4.1.4, Maven, GET /health, kiểm thử HTTP | Tài khoản, lưu trữ, phân quyền và nghiệp vụ |
| apps/web | Next.js App Router, TypeScript, giao diện 5 thư khóa | Tìm kiếm, soạn và mở thư qua API |
| apps/mobile | Flutter, màn hình mẫu, widget test, thư mục Android và iOS, script tạo lại khi thiếu cả hai | Kết nối API, phiên đăng nhập, thông báo |
| contracts, infra | OpenAPI cho health và Compose MySQL 8.4 tùy chọn | Migrations, môi trường staging, kho tệp riêng |
| tests, .github | Thư mục integration và E2E, workflow CI | Kiểm thử nghiệp vụ xuyên hệ thống |

**Trạng thái nhánh DY-14.** Bảng trên mô tả ZIP ban đầu. Web khách và người gửi đã kết nối API cho thư văn bản, ảnh và ghi âm. App vẫn dùng dữ liệu giả, Android tạm dừng. Không nhập thông tin riêng tư vào bản thử. Các mục từ phần 2 bao gồm cả thiết kế tương lai.

### Chạy trên Windows bằng PowerShell

Mở thư mục DoungYie trong VS Code. Cần JDK 21, Maven 3.9+, Node.js 24 và npm. Chỉ cài Flutter 3.50.4 và Android SDK nếu phát triển app. Chạy từng khối từ thư mục gốc trong cửa sổ riêng.

~~~powershell
mvn -f apps/api/pom.xml clean verify
mvn -f apps/api/pom.xml spring-boot:run
~~~

Kiểm tra ở cửa sổ khác bằng `Invoke-RestMethod http://localhost:8080/health`. Kết quả cần có status bằng ok. Nếu cổng bận, đặt `$env:SERVER_PORT="8081"` trước khi chạy Spring.

~~~powershell
npm --prefix apps/web ci
npm --prefix apps/web run dev
~~~

Mở http://localhost:3000 và nhập mã hồ sơ. Để tra cứu cần chạy API với profile mysql, khóa DY_DATA_KEY và dữ liệu thử đã phát hành. Có thể đổi cổng bằng `npm --prefix apps/web run dev -- -p 3001`.

~~~powershell
flutter doctor
if (!(Test-Path apps/mobile/android) -and !(Test-Path apps/mobile/ios)) { node scripts/mobile.mjs }
Set-Location apps/mobile
flutter pub get
flutter analyze
flutter test
flutter devices
flutter run
~~~

Script tạo hai thư mục nền tảng từ mẫu Flutter trong thư mục tạm, giữ nguyên lib và test. Nếu đã có một nền tảng, kiểm tra phần thiếu trước khi sinh bổ sung. Android chạy trên Windows qua máy ảo hoặc thiết bị. Cần macOS và Xcode để build iOS. Xác nhận lại application ID dev.doungyie.doungyie trước khi phát hành.

MySQL chưa cần cho health. Từ DY-02, nếu dùng Docker, sao chép infra/.env.example thành infra/.env, đặt hai mật khẩu riêng và chạy `docker compose --env-file infra/.env -f infra/compose.yaml up -d`. Cổng 3307 tránh trùng XAMPP. Có thể dùng MySQL 8.4 cục bộ cùng schema doungyie. Chỉ cấp tài khoản ứng dụng quyền trên schema đó. Dùng `down` để dừng, giữ volume.

### DY-02 · Chạy API với MySQL

Mặc định /health chạy độc lập. Để dùng MySQL, đặt DB_PASSWORD của tài khoản doungyie trong môi trường của tiến trình API. Compose chỉ đọc infra/.env cho container. Spring dùng DB_HOST mặc định 127.0.0.1 và DB_PORT mặc định 3307. Chỉ bật profile dưới đây trên schema doungyie dành cho phát triển vì Flyway tự chạy khi khởi động.

~~~powershell
mvn -f apps/api/pom.xml spring-boot:run "-Dspring-boot.run.profiles=mysql"
~~~

V001 tạo users. V002 tạo user_profiles và user_settings, bổ sung thiết lập riêng tư cho tài khoản đã có. Từ DY-03, khi đăng ký cần tạo user_settings cùng giao dịch với users.

Chạy `mvn -B -f apps/api/pom.xml clean verify "-Dmysql.it=true"` với Docker để Testcontainers tạo MySQL 8.4 riêng như CI. Nếu thiếu Docker, đặt DY_TEST_URL theo mẫu `jdbc:mysql://127.0.0.1:33863/doungyie_test2`, DY_TEST_USER và DY_TEST_PASSWORD cho schema thử nghiệm trống. Mỗi lần dùng schema mới có tên doungyie_test kèm số tùy chọn. Test giữ dữ liệu giả để đối chiếu và không xóa bảng.

### DY-03 · Xác thực cục bộ

Profile mysql bật sáu API trong contracts/openapi.yaml. Đăng ký bằng email, sau đó đặt mật khẩu khi xác minh. Mã xác minh và khôi phục dùng một lần trong 15 phút, chờ 60 giây trước khi cấp lại. Session Bearer có hạn một giờ. Đặt lại mật khẩu thu hồi mọi phiên. API kiểm tra trạng thái ACTIVE và email_verified_at mỗi lần dùng phiên.

Chỉ dùng dữ liệu giả. LocalInbox giữ tối đa 100 tin trong bộ nhớ tiến trình, không gửi thư thật và không có API đọc mã. IdentityTest dùng fake sender và đồng hồ cố định để thử trọn luồng. Khi thử ngoài Docker cần thêm DY_AUTH_TEST_URL trỏ vào schema trống riêng, ví dụ jdbc:mysql://127.0.0.1:33863/doungyie_auth_test3, cùng tài khoản test với DY-02.

Giới hạn hiện tại là 30 yêu cầu xác thực mỗi phút theo IP trực tiếp trên một tiến trình. Trước khi đưa lên staging cần thay hộp thư giả, kiểm tra giới hạn sau proxy và thiết lập dọn token hết hạn. Web cần cổng cùng origin, cookie bảo mật và kiểm tra CSRF khi tích hợp. Đường dẫn phát hành hiện chỉ tồn tại trong test.

### DY-04 · Hồ sơ và danh bạ

Đặt DY_DATA_KEY bằng khóa ngẫu nhiên 32 byte mã hóa Base64 chuẩn, giữ ổn định trong kho bí mật ngoài Git và DB. Mất khóa sẽ không đọc lại được dữ liệu. Khi thiếu khóa, thao tác cần mã hóa hay giải mã trả 503. Email người nhận được mã hóa AES-GCM, gắn với chủ và mã liên hệ. Biệt danh chỉ dùng làm nhãn, không điền địa chỉ liên hệ vào nhãn.

Test tạo khóa riêng trong bộ nhớ. Khi chạy mysql.it ngoài Docker, thêm DY_OWNER_TEST_URL trỏ đến schema trống riêng theo mẫu jdbc:mysql://127.0.0.1:33863/doungyie_owner_test4, cùng tài khoản test.

### DY-05 · Bản nháp

POST /api/v1/letters nhận Idempotency-Key dạng UUID do client tạo riêng cho mỗi nháp. Gửi lại cùng khóa và dữ liệu khi nháp vẫn ở phiên bản đầu trả cùng thư. Khi nội dung khác hoặc đã chỉnh sửa, server trả 409. Sau khi xóa nháp, khóa không còn được giữ. GET trả ETag của phiên bản. PATCH và DELETE yêu cầu If-Match dạng "1". Khi xung đột, tải lại trước khi chọn nội dung cần giữ.

Nội dung từng phiên bản dùng DY_DATA_KEY với ngữ cảnh chủ, thư và phiên bản. Nhãn hiển thị không mã hóa. Khi người nhận có thư, không được đổi email hoặc xóa liên hệ. Hãy tạo người nhận mới và sửa bản nháp nếu cần chuyển thư.

### DY-06 · Xác thực người nhận

Sau khi soạn xong, gọi PUT /api/v1/letters/{id}/access với If-Match. Thao tác tăng phiên bản. Nếu sửa nháp tiếp, cần thiết lập lại quyền nhận. CODE trả mã ngẫu nhiên một lần cho chủ thư để trao riêng, tiêu thụ sau khi khách trả lời đúng. OTP mặc định dùng hộp thư giả trong bộ nhớ. Câu hỏi được mã hóa, đáp án chuẩn hóa rồi băm từng biến thể bằng Argon2id.

Thử thách tồn tại 5 phút. Sau 5 lỗi trong 15 phút, giới hạn theo nguồn và thử thách. Chờ 60 giây khi gửi lại OTP. Chỉ dùng một tiến trình phát triển, các nhóm giới hạn nguồn và đích dùng giá trị ngẫu nhiên cục bộ, thay đổi khi khởi động lại. Trước staging cần giới hạn dùng chung giữa các tiến trình và kiểm tra tải.

### DY-07 · Phát hành thử

POST publish và revoke nhận If-Match theo phiên bản thư và Idempotency-Key dạng UUID riêng cho từng thao tác trên từng thư. Chỉ phát hành khi đã có cấu hình quyền nhận khớp phiên bản. Chọn DIRECT hoặc SCHEDULED cùng PUBLIC hay PRIVATE. Lịch cần mốc UTC trong tương lai chính xác tới microsecond và múi giờ IANA. Bản đã hẹn không cho sửa. Thu hồi để dừng và tạo nháp khác nếu muốn thay người nhận.

Chạy với profile mysql,release-worker để kiểm tra lịch mỗi 10 giây. Nếu chỉ bật mysql, lịch chờ worker. Sự kiện gửi nằm trong notification_outbox cùng giao dịch, không có nội dung hay địa chỉ. Profile smtp xử lý thông báo mới khi bật gửi email. Khi thu hồi, sự kiện đang chờ bị hủy.

### DY-09 · Web khách

Next.js nhận liên kết `/#profile=<publicCode>` và `/#letter=<publicId>`, rồi xóa phần sau dấu #. Các bước tra cứu, xác thực và đọc dùng chung trang để tránh lưu nội dung nhạy cảm trong lịch sử. Không đặt mã xác thực hoặc đáp án trong liên kết. Route POST /api/guest kiểm tra Origin, dùng cookie phiên HttpOnly, Secure, SameSite=Strict và không cache. Sử dụng HTTPS ngoài localhost. DY_API_ORIGIN mặc định http://127.0.0.1:8080. Đặt DY_WEB_ORIGIN bằng origin công khai chính xác, không có dấu / cuối, nếu chạy sau proxy. Hai biến chỉ dùng trên server.

Chạy `npm --prefix apps/web run build` rồi `node --test tests/e2e/web.test.mjs` với Chrome để thử fixture năm thư. Để chạy xuyên hệ thống sau build, đặt `$env:DY_WEB_E2E="true"` rồi chạy Maven với mysql.it như DY-02. OwnerApiTest khởi động API, tạo fixture biệt lập, chạy Playwright trên bản web đã build và ghi kết quả trong apps/api/target/guest-web.log. Không cần khởi động dịch vụ thủ công cho ca này.

### DY-10 · Web người gửi

Mở /letters hoặc chọn “Gửi thư”. Các bước đăng nhập, tạo liên hệ, lưu nháp, xem trước, tạo mã riêng, xác nhận thời điểm mở, thu hồi và lịch sử cùng nằm trên trang này. Mã riêng chỉ hiện trong bước thiết lập. Cần lưu mã trước khi xác nhận và trao riêng cho người nhận. Không đưa mã vào liên kết. Web dùng cookie __Host-dy-owner tách khỏi phiên đọc, dùng chung DY_API_ORIGIN và DY_WEB_ORIGIN với DY-09.

Tài khoản cần xác minh. LocalInbox chỉ giữ mã trong bộ nhớ và không gửi email thật. Để chạy thử mà không cần tài khoản sẵn có, dùng DY_WEB_E2E như DY-09. Bài kiểm thử tạo một tài khoản giả đã xác minh trong schema thử nghiệm, chạy cả web khách và người gửi. Tắt biến này nếu chỉ thử API. Không dùng thông tin đăng nhập thử nghiệm ngoài bài test.

V009 ghi hoạt động thành công cùng giao dịch từ thời điểm nâng cấp. GET /api/v1/me/activity trả tối đa 100 sự kiện mới nhất, chỉ có loại, thời gian UTC và tám ký tự cuối của mã thư. Lịch sử không chứa nội dung, địa chỉ, đáp án hoặc mã xác thực. Cần chạy worker như DY-07 để xử lý lịch đến hạn.

### DY-11 — Tệp riêng tư và MySQL trên Railway

Đặt `SPRING_PROFILES_ACTIVE=railway,release-worker` trên API có chạy worker. Profile railway bao gồm mysql, dùng các biến tham chiếu `MYSQLHOST`, `MYSQLPORT`, `MYSQLDATABASE`, `MYSQLUSER`, `MYSQLPASSWORD` từ dịch vụ MySQL Railway qua mạng riêng. Kết nối yêu cầu TLS. Kiểm tra TLS và sao lưu schema trước khi khởi động vì Flyway tự chạy. API nhận cổng từ PORT hoặc SERVER_PORT. Môi trường local vẫn dùng profile mysql và Compose.

Chỉ đặt `CLOUDINARY_URL` và `DY_DATA_KEY` trong môi trường API và worker. Giữ nguyên khóa dữ liệu 32 byte dạng Base64 và sao lưu riêng. Cấu hình `CLAMD_HOST` và `CLAMD_PORT` (mặc định 3310) tới clamd nội bộ, cho phép quét luồng ít nhất 10 MiB. Mặc định thiếu dịch vụ thì API từ chối tải lên.

Khi phát triển trên máy cá nhân chưa có clamd, đặt `DY_LOCAL_SKIP_CLAMAV=true` và `server.address=127.0.0.1` trong apps/api/.env nạp dưới dạng Spring properties. Chỉ thử tệp tin cậy và không công khai web hoặc API qua proxy. V012 phân biệt SKIPPED_LOCAL với CLEAN. Tệp vẫn được kiểm tra định dạng, giới hạn kích thước và mã hóa. Khi có clamd, đặt `DY_LOCAL_SKIP_CLAMAV=false`, cấu hình CLAMD_HOST, CLAMD_PORT rồi khởi động lại API. Mỗi lần tải tệp SKIPPED_LOCAL sẽ được quét lại trước khi trả dữ liệu. Không đưa các giá trị này vào Next.js hoặc Git.

Lưu nháp trước khi thêm tối đa năm ảnh JPEG/PNG (5 MiB mỗi ảnh, 16 triệu điểm ảnh) và một bản MP3 hoặc WAV PCM (10 MiB). Theo mặc định API quét trong bộ nhớ, ghi lại ảnh bỏ metadata, mã hóa rồi lưu dạng raw authenticated bằng tên ngẫu nhiên có đuôi `.enc`. Cloudinary đã từ chối đuôi `.bin` khi thử trên tài khoản thật. Tệp cũ được đọc theo khóa đã lưu. Trình duyệt chỉ nhận tệp qua API kiểm quyền. V010 lưu liên kết theo phiên bản và hàng đợi dọn tệp. Worker kiểm tra mỗi phút, chờ một giờ với tải lên dang dở và thử lại sau 15 phút nếu xóa lỗi. Thu hồi chặn tải mới, không xóa được bản người đọc đã lưu.

### DY-14 — Báo cáo và tạm dừng thư

Người gửi yêu cầu kiểm tra từ chi tiết thư đã hẹn hoặc đã phát hành. Khách báo nhầm người nhận trong phiên đọc. Mỗi thư ghi một báo cáo, không có ô nhập nội dung hoặc thông tin liên hệ. Báo cáo không tự chặn phát hành. Người gửi có thể thu hồi ngay.

V011 thêm delivery_reports và support_operators, mặc định chưa cấp quyền cho ai. Chỉ quản trị viên DB cấp vai trò cho tài khoản hỗ trợ chuyên biệt đã xác minh. Trong cùng giao dịch, thu hồi mọi phiên tài khoản khi cấp hoặc gỡ vai trò. Không dùng tài khoản cá nhân. Mỗi yêu cầu kiểm tra lại vai trò. Phiên hỗ trợ chỉ có quyền nghiệp vụ xem hàng đợi và tạm dừng qua API, không có quyền người gửi hoặc quyền đọc khách.

GET /api/v1/support/reports trả tối đa 100 báo cáo cũ nhất đang chờ với mã báo cáo, nguồn và giờ UTC. POST /api/v1/support/reports/{id}/pause chỉ nhận mã báo cáo. Giới hạn 10 lần tạm dừng mỗi nhân viên trong 15 phút. Ghi nhận người xử lý và thời gian, chuyển sang PAUSED, hủy thông báo chờ, vô hiệu thử thách và phiên đọc trong một giao dịch. Chủ thư thấy thay đổi trong lịch sử và vẫn thu hồi được. Hỗ trợ không có quyền tự mở lại. Trước beta cần thống nhất quy trình duyệt mở lại và thời hạn giữ nhật ký.

### DY-15 — Diễn tập AT-10 trên dữ liệu giả

Dùng MySQL thử nghiệm riêng tại 127.0.0.1, Java 21, Maven và mysql, mysqldump trong PATH. Đặt DY_RESTORE_PORT, DY_TEST_USER và DY_TEST_PASSWORD cho tài khoản thử nghiệm có quyền tạo và xóa schema trên máy thử. Chạy `mvn -B -f apps/api/pom.xml test "-Drestore.it=true" "-Dtest=RestoreDrillTest"`. CI dùng dịch vụ MySQL 8.4 dùng một lần.

Test tự tạo hai schema tên ngẫu nhiên, chạy Flyway, tạo ba thư giả bằng khóa ngẫu nhiên, sao lưu rồi nhập lại vào schema mới, kiểm tra quyền đọc và nhật ký. Ảnh giả mã hóa nằm trong bản sao riêng. Test đọc lại ảnh, chặn sai khóa, tệp hỏng và phiên của thư bị thu hồi hoặc tạm dừng. Chỉ hai schema do bài test vừa tạo được xóa trong finally. Không bật worker, không kết nối email, Cloudinary hay Railway. Bài này chưa kiểm tra khôi phục kho tệp trên đám mây, khôi phục khóa từ kho bí mật, sự kiện thu hồi sau thời điểm sao lưu hoặc chuyển lưu lượng staging.

### DY-03, DY-06, DY-07 — Gửi email qua SMTP

Mặc định dùng hộp thư giả. Để bật gửi thật, nạp biến SMTP_HOST, SMTP_PORT, SMTP_USERNAME, SMTP_PASSWORD, SMTP_SECURITY (starttls với cổng 587 hoặc ssl với 465), DY_MAIL_FROM và DY_WEB_ORIGIN (gốc HTTPS không có dấu / cuối). Dùng profile railway,smtp,release-worker trên API có xử lý lịch. Chỉ thử với địa chỉ được phép. Không đưa thông tin SMTP sang Next.js. Không dùng địa chỉ localhost cho liên kết gửi người khác.

V013 thêm proof_delivery cho mã xác minh, đặt lại mật khẩu và OTP đã mã hóa. Hàng đợi chỉ gửi sau khi giao dịch tạo mã hoàn tất. Hết hạn, dùng mã hoặc thay mã sẽ vô hiệu tác vụ cũ. Thông báo phát hành mới chỉ được lên lịch gửi khi profile smtp hoạt động. Các sự kiện cũ có next_attempt rỗng không tự gửi. Worker kiểm tra trạng thái thư trước khi gửi, tối đa 5 lần với thông báo và 4 lần với mã. Không gửi lại tự động khi chưa rõ SMTP đã nhận chưa. Kiểm tra SENDING bị gián đoạn, UNKNOWN và FAILED với nhà cung cấp trước khi xử lý thủ công. Không đảm bảo nhà cung cấp chuyển đến hộp thư. Không ghi mã, nội dung thư hoặc địa chỉ vào log.

### DY-15 — Quyền dữ liệu trên web

Trong Hồ sơ, nhập lại mật khẩu để tải ZIP hoặc xác nhận xóa vĩnh viễn. Bản xuất gồm hồ sơ, danh bạ, lịch sử, phiên bản hiện tại của thư và tệp có thể đọc. Không đưa mật khẩu, mã đăng nhập, câu trả lời, liên kết kho tệp hoặc khóa vào ZIP. Người dùng tự giữ bản sao không mã hóa trên thiết bị riêng. Tệp complete.json ở cuối đánh dấu xuất thành công.

Khi xóa, API kiểm tra mật khẩu, khóa tài khoản và thư trong giao dịch, vô hiệu phiên, xóa dữ liệu đang hoạt động, xếp hàng xóa tệp. Worker release-worker cần chạy để hoàn thành dọn Cloudinary. Bản sao của người nhận và bản sao lưu ngoài DB có thể vẫn tồn tại. Không khôi phục trực tiếp backup cũ lên hệ thống đang hoạt động. Trước beta cần quy trình đối chiếu yêu cầu xóa và thu hồi, thời hạn giữ backup và địa chỉ tiếp nhận khiếu nại.

### DY-15 — Chạy thử trên máy cá nhân

Build JAR và web theo AGENTS.md. Từ gốc dự án chạy hai lệnh trong hai terminal riêng. Kiểm tra trước khi bật worker vì Flyway có thể cập nhật schema và SMTP có thể gửi thư thật.

~~~powershell
java -jar apps/api/target/doungyie-api-0.1.0-SNAPSHOT.jar "--spring.config.import=file:apps/api/.env[.properties]" "--spring.profiles.active=railway,smtp,release-worker" "--server.address=127.0.0.1" "--server.port=8080"
npm --prefix apps/web run start -- -H 127.0.0.1 -p 3000
~~~

Trước khi chạy web, tạo apps/web/.env.production.local với hai dòng sau. Đặt DY_WEB_ORIGIN tương ứng trong apps/api/.env. Mở http://127.0.0.1:3000/letters trên cùng máy. Không công khai máy khi đang bỏ quét.

~~~dotenv
DY_WEB_ORIGIN=http://127.0.0.1:3000
DY_API_ORIGIN=http://127.0.0.1:8080
~~~

**Vercel.** Chọn Next.js, Root Directory `apps/web` và nhánh triển khai `dev`. Theo apps/web/.env.example, thay hai origin bằng địa chỉ HTTPS thật của web và API, không có dấu / cuối. Giữ bí mật ở API. Vercel không truy cập được API loopback trên máy cá nhân. Cần một máy chủ Java 21 chạy liên tục, hỗ trợ SMTP và dùng cùng DY_WEB_ORIGIN với web. Giữ một instance API để ghép các phần tệp. Kiểm tra đăng nhập, đọc thư và tải tệp bằng dữ liệu giả sau triển khai.

### DY-20 đến DY-23 — Triển khai thử từ dev

Dùng dữ liệu giả, một instance API và một schema riêng. Tắt worker cục bộ trước khi dùng chung DB. Giữ bản sao DB, tệp và khóa mã hóa tương ứng ở các nơi riêng. Đừng nạp toàn bộ apps/api/.env lên Render. Không đặt bí mật trong Git hoặc NEXT_PUBLIC_*.

1. **R2.** Trong Cloudflare → R2 Object Storage, tạo bucket Standard mặc định, tắt Public Access, không gắn custom domain công khai. Tạo R2 API token với Object Read & Write giới hạn ở bucket này. Sao chép Account ID, tên bucket, Access Key ID và Secret Access Key vào R2_ACCOUNT_ID, R2_BUCKET, R2_ACCESS_KEY_ID và R2_SECRET_ACCESS_KEY. Dùng endpoint mặc định của tài khoản. Profile r2 ghi khóa r2/doungyie/… đã mã hóa. Giữ CLOUDINARY_URL trên API nếu còn khóa cũ hoặc mục dọn tệp cũ. Không xóa dữ liệu cũ. Sau khi có tệp R2, giữ profile r2 cả khi rollback.
2. **Gmail.** Dùng tài khoản gửi riêng. Trong Google Cloud tạo project, bật Gmail API, cấu hình Google Auth Platform (Branding, Audience, Data Access), thêm tài khoản gửi làm test user nếu đang Testing. Chỉ yêu cầu https://www.googleapis.com/auth/gmail.send. Tạo OAuth client Web application với redirect URI https://developers.google.com/oauthplayground. Tại [OAuth Playground](https://developers.google.com/oauthplayground), chọn Use your own OAuth credentials, nhập client ID và secret, chọn offline và yêu cầu consent. Cấp quyền gmail.send bằng tài khoản gửi, đổi authorization code lấy refresh token. Lưu GMAIL_CLIENT_ID, GMAIL_CLIENT_SECRET, GMAIL_REFRESH_TOKEN và DY_MAIL_FROM (địa chỉ gửi) trong môi trường API. Gỡ redirect Playground sau khi cấp quyền. External Testing có thể hết hạn sau 7 ngày, hoàn tất quy trình Google trước khi vận hành. Không bật đồng thời smtp và gmail. Kiểm tra thư trong Sent trước khi xử lý thủ công trạng thái UNKNOWN hoặc SENDING.
3. **Railway.** Dùng MYSQLHOST và MYSQLPORT của TCP proxy công khai, MYSQLDATABASE, MYSQLUSER và MYSQLPASSWORD. Kết nối yêu cầu TLS. Giữ nguyên DY_DATA_KEY cho DB đang có dữ liệu. Với DB mới, sinh một khóa Base64 riêng bằng `node -e "console.log(require('node:crypto').randomBytes(32).toString('base64'))"`. Sinh DY_CRON_SECRET độc lập bằng lệnh tương tự với hex thay cho base64 (64 ký tự thường). Không chia sẻ kết quả. Flyway tự chạy lúc API khởi động.
4. **Render.** Tạo Blueprint trỏ đến dev và render.yaml. Nhập các biến sync: false theo các bước trên, gồm DY_WEB_ORIGIN là URL HTTPS chính xác của web. Kiểm tra plan Free trước khi tạo. Để PORT do Render cấp. Không đặt server.address=127.0.0.1 hay bật DY_LOCAL_SKIP_CLAMAV trên Render. Khi chưa có dịch vụ quét, API từ chối tải tệp mới và đọc lại tệp SKIPPED_LOCAL. Thử R2 trên máy local với dữ liệu giả bằng cách thêm r2 vào danh sách profile của lệnh local sau khi đã điền khóa. Kiểm tra /health, đăng ký, OTP và thử hẹn giờ. Theo dõi RAM, cold start, credit DB và băng thông.
5. **Vercel.** Theo mục DY-15, đặt DY_API_ORIGIN bằng URL HTTPS của Render. Cập nhật cùng DY_WEB_ORIGIN ở cả hai bên rồi redeploy. Chỉ dùng tài khoản thử. Xác nhận Git integration chọn dev và kiểm tra CI trước khi phát hành.
6. **Cloudflare Cron.** Từ infra/cron chạy `wrangler login`, `wrangler deploy --dry-run`, sau đó `wrangler deploy`. Chạy `wrangler secret put DY_API_ORIGIN` với origin Render (không có / cuối), rồi `wrangler secret put DY_CRON_SECRET` với giá trị trùng API. Lượt chạy trước khi có đủ hai biến sẽ báo lỗi cấu hình. Worker không có URL công khai. Mỗi 5 phút Worker POST /internal/release-due, không nhận ID hay giờ phát hành từ client. Kiểm tra Workers Logs và xác minh chỉ một thông báo cho mỗi lần phát hành. Worker không bảo đảm thời điểm gửi, API vẫn chạy lịch nội bộ khi thức. Để dừng hoàn toàn, tắt trigger và dừng API hoặc tắt cả cron, release-worker và profile gửi email trước khi khôi phục. Không bật lại worker cho đến khi đối chiếu hàng đợi, trạng thái thu hồi và khóa dữ liệu.

<a id="flows"></a>
## 2. Phạm vi và các quyết định sản phẩm

- **MVP web + app** gồm đăng ký, xác thực email, hồ sơ, quản lý người nhận, thư văn bản, ảnh và âm thanh giới hạn, mở trực tiếp hoặc hẹn giờ, tra cứu không tài khoản, OTP email hoặc mã riêng, câu hỏi kỷ niệm, thu hồi, thông báo và lịch sử.
- **Sau MVP** bổ sung tra cứu theo điện thoại đã xác minh, SMS, video, album, thông báo đẩy, xác nhận định kỳ và người tin cậy. Đánh giá riêng chi phí và nguy cơ phát hành nhầm.
- **Ngoài phạm vi ban đầu** gồm dịch vụ di chúc, xác nhận tử vong chính thức, lưu mật khẩu hoặc khóa tài chính, nhận diện khuôn mặt và cam kết lưu trữ vĩnh viễn.
- **Điểm cần nhớ** là B có thể mở thư trực tiếp khi A vẫn còn sống. Hẹn giờ cũng chỉ kiểm tra thời gian. Nếu A yêu cầu xác nhận sự kiện trước khi mở, giữ ở nháp cho đến khi cơ chế tương ứng hoạt động. Không tự chuyển sang chế độ dễ mở hơn.

### 2.1 Ai có thể làm gì?

| Vai trò | Có thể | Giới hạn |
|---|---|---|
| Người gửi | Tạo, xem trước, chỉnh sửa, hẹn giờ, thu hồi, xuất dữ liệu của mình | Không quản lý thư người khác |
| Khách nhận | Tra cứu có giới hạn, chứng minh quyền nhận, xem hoặc tải theo chính sách | Không cần đăng ký, không xem danh bạ của A |
| Người tin cậy | Chấp thuận lời mời, rút lui, xác nhận hoặc phản đối một sự kiện | Không có quyền đọc mặc định |
| Hỗ trợ | Xử lý báo cáo, tạm dừng phát hành, xem nhật ký tối thiểu | Không đọc thư, xem đáp án, cấp quyền mở hay đổi người nhận |

### 2.2 Ví dụ nghiệm thu với năm người bạn

A xác minh email, tạo mã hồ sơ ngẫu nhiên và chọn hiển thị biệt danh. A thêm từng người nhận riêng. Một người có thể nhận nhiều lá thư. Mỗi thư có một người nhận ở MVP.

| Nhãn minh họa | Câu hỏi chỉ hiện sau bước chứng minh quyền nhận | Đáp án giả |
|---|---|---|
| Gửi B | Lần đầu chúng ta gặp nhau ở đâu? | Quán cà phê Mộc |
| Gửi C | Biệt danh mình đặt cho bạn là gì? | Cá nóc |
| Gửi D | Chuyến đi đầu tiên của hai đứa đến đâu? | Đà Lạt |
| Gửi E | Con mèo từng nuôi tên gì? | Bông |
| Gửi F | Trò chơi đầu tiên chúng ta chơi cùng nhau? | Minecraft |

1. A nhập nội dung, tệp, đáp án và các biến thể cho phép. A chọn email nhận OTP hoặc trao trước một mã bí mật riêng của thư. Mã hồ sơ dùng để tìm kiếm không thay thế mã này.
2. A kiểm tra bản xem trước dành cho khách, chọn thời điểm và xác nhận. Hệ thống hiển thị rõ tiêu đề nào công khai và khi nào B có thể mở.
3. B truy cập web qua mã hồ sơ, QR hoặc liên kết. Với cấu hình trên, B thấy năm nhãn đang khóa. Thư riêng tư chỉ truy cập qua liên kết riêng. Không công khai số điện thoại, email, câu hỏi hay tệp.
4. B chọn “Gửi B”. Máy chủ kiểm tra trạng thái, gửi OTP đến địa chỉ A đã đặt hoặc yêu cầu mã trao trước. Sau khi chứng minh quyền nhận, B trả lời câu hỏi. Phương án chỉ dùng câu hỏi trong ý tưởng gốc dành cho mô phỏng với dữ liệu giả.
5. Nếu đúng, máy chủ cấp phiên giới hạn theo thư và phiên bản. B xem được thư và tệp hợp lệ. Khi chuyển sang C, B phải xác thực riêng. Nút thoát xóa phiên trên thiết bị dùng chung.
6. Nếu sai, trả thông báo chung, cho thử lại có giới hạn. Nếu mất mã và A không còn liên lạc, chỉ dùng phương án dự phòng A đã cấu hình. Không cho nhân viên tự ý bỏ qua bước kiểm tra.

### 2.3 Màn hình cần thiết

| Mã | Web | App | Trạng thái phải thiết kế |
|---|---|---|---|
| UI-01 | / và /lookup | Tra cứu hoặc mở liên kết | Trống, đang tìm, không có kết quả, bị giới hạn |
| UI-02 | /p/[code] | Hồ sơ công khai | Năm thư khóa, tên dài, không có thư hiển thị |
| UI-03 | /open | Mở thư | Chưa đến giờ, OTP hết hạn, sai câu trả lời, chờ thử lại |
| UI-04 | /read | Đọc kỷ niệm | Phiên hết hạn, thu hồi, tệp lỗi, thoát an toàn |
| UI-05 | /sign-in, /register | Đăng nhập, xác minh | Email chưa xác minh, khôi phục tài khoản |
| UI-06 | /letters | Thư của tôi | Nháp, đã hẹn, được phép mở, đã đọc, thu hồi |
| UI-07 | /letters/new, /letters/[id]/edit | Soạn, xem trước | Mất mạng, lưu lỗi, xung đột chỉnh sửa, tải tệp |
| UI-08 | /recipients, /settings | Danh bạ, riêng tư | Nhãn trùng, đổi email, mã dự phòng, đăng xuất |
| UI-09 | /activity | Hoạt động | Thời gian, kết quả, dữ liệu đã che |
| UI-10 | /check-in và /trusted | Xác nhận định kỳ | Tạm dừng, phản đối, hết hạn, đang chờ |
| UI-11 | /admin | Chỉ trên web | Báo cáo, đóng băng, kiểm toán |

## 3. Vòng đời và quy tắc phát hành

~~~mermaid
stateDiagram-v2
    [*] --> Draft
    Draft --> Armed : Xác nhận hẹn giờ
    Draft --> Released : Cho phép mở ngay
    Armed --> Released : Đủ điều kiện
    Armed --> Paused : Có tranh chấp
    Paused --> Armed : A xác nhận lại
    Armed --> Revoked : Thu hồi
    Paused --> Revoked : Thu hồi
    Released --> Revoked : Ngừng truy cập
    Released --> Expired : Hết hạn
~~~

Released chỉ có nghĩa là có thể bắt đầu xác thực. Lưu lần đọc đầu tiên ở first_opened_at. Không dùng trạng thái “đã đọc” để thay đổi quyền. Sửa người nhận hoặc chính sách sau khi hẹn phải hủy lịch cũ, tăng version, vô hiệu phiên và yêu cầu A xác nhận lại. Sau khi đã mở, giữ phiên bản đó bất biến và cho tạo bản mới. Thu hồi không xóa được bản người nhận đã tải.

| Chế độ | Điều kiện | Khi thiếu dữ kiện |
|---|---|---|
| Trực tiếp | A xác nhận phát hành ngay | Giữ nháp |
| Hẹn giờ | Giờ máy chủ UTC đạt release_at, lưu cả múi giờ IANA người gửi chọn | Không suy đoán ngày hoặc múi giờ |
| Mất liên lạc | Quá hạn phản hồi và hết thời gian chờ | Đề nghị xác nhận bổ sung với thư nhạy cảm |
| Người tin cậy | Đủ số phiếu hợp lệ trong cùng sự kiện | Tiếp tục khóa |
| Kết hợp | Cả thời gian chờ và ngưỡng biểu quyết đều đạt | Tạm dừng khi có phản đối |

### Kịch bản 54 ngày sau MVP

Ngày 0 A xác nhận vẫn ổn. Ngày 30 gửi yêu cầu mới, ngày 33 nhắc email, ngày 37 nhắc qua app hoặc SMS, ngày 40 liên hệ người tin cậy. Ngày 54 xét lại toàn bộ điều kiện. Đây là cấu hình mẫu, mất liên lạc không chứng minh đã qua đời.

- Ví dụ chọn 2 trong 3 người đã đồng ý tham gia. Mỗi người chỉ có một phiếu mỗi sự kiện. Phiếu của chu kỳ trước không tính. Thiếu người hoặc có tranh chấp thì khóa và báo hỗ trợ.
- Khi A xác nhận an toàn, hủy sự kiện đang chờ, vô hiệu phiếu và bắt đầu lại. Worker lấy khóa trên bản ghi, đọc lại trạng thái và version ngay trước khi phát hành. Khi đã phát hành, A có thể thu hồi.
- Ghi thay đổi trạng thái và bản ghi outbox trong cùng giao dịch. Khóa duy nhất theo thư, version, sự kiện và kênh. Thử lại sau lỗi có giới hạn, lưu riêng việc gửi thất bại. Kiểm tra lại trước khi gửi. Không đưa nội dung thư vào thông báo.
- Nếu hệ thống ngừng nhiều ngày, rà soát các lần nhắc bị lỡ và cấp lại thời gian phản hồi. Không lập tức mở toàn bộ thư quá hạn vì sự cố.

## 4. Kiến trúc dự kiến

~~~mermaid
flowchart TD
  W[Next.js web và quản trị] --> A[Spring Boot REST API]
  M[Flutter Android và iOS] --> A
  A --> D[(MySQL)]
  A --> S[Kho tệp riêng tư]
  A --> R[Redis khi cần]
  J[Scheduler trong Spring] --> D
  J --> N[Email và thông báo đẩy]
~~~

Dùng một backend chia package theo nghiệp vụ. Mỗi module phát triển thêm controller, application service, domain và repository khi cần. Không tạo thêm Maven module cho từng lớp. Web dùng Route Handlers làm cổng cùng origin cho thao tác cần phiên. App gọi API qua HTTPS. Chỉ Spring quyết định quyền truy cập.

| Package trong dev.doungyie | Trách nhiệm |
|---|---|
| identity, profiles | Spring Security, xác minh, hồ sơ công khai và liên hệ |
| letters | Nháp, phiên bản, nội dung, quyền sở hữu và tệp |
| access | Challenge, OTP, mã riêng, giới hạn thử và phiên đọc |
| release | Chính sách, đồng hồ, lịch, biểu quyết và thu hồi |
| notifications | Outbox, adapter email, thông báo đẩy và retry |
| audit, shared | Nhật ký tối thiểu, lỗi chung, Clock và mã tương quan |

Chọn Spring Data JPA, Flyway và MySQL cho DY-02. Testcontainers dùng MySQL thật khi kiểm thử tích hợp. Tệp mã hóa lưu trên Cloudinary. MySQL triển khai trên Railway. Redis chỉ bổ sung khi nhiều instance cần dùng chung hạn mức. Dùng Spring Scheduler và lưu lịch trong DB trước khi cân nhắc Quartz. Môi trường local dùng hộp thư thử, không gửi đến địa chỉ thật.

<a id="data"></a>
## 5. Mô hình dữ liệu đề xuất

Dùng BIGINT tự tăng làm khóa chính nội bộ, mã công khai ngẫu nhiên riêng cho URL, thời gian UTC, khóa ngoại và index theo truy vấn. Không tuần tự hóa trực tiếp entity. Mỗi dòng dưới đây là một bảng dự kiến, chưa phải migration.

| Bảng | Cột và ràng buộc chính |
|---|---|
| users | id, email_verified_at, identity_subject UNIQUE, status, created_at |
| user_profiles | user_id PK/FK, public_code UNIQUE, display_name, avatar_key, bio |
| user_settings | user_id PK/FK, timezone, lookup_opt_in, default_visibility |
| recipients | id, owner_id FK, alias, encrypted_contact, channel, UNIQUE(owner_id,id) |
| letters | id, public_id UNIQUE, owner_id, recipient_id, label, visibility, state, version, first_opened_at. FK ghép bảo đảm recipient thuộc owner |
| letter_contents | letter_id, version, ciphertext, key_ref, UNIQUE(letter_id,version) |
| letter_attachments | id, letter_id, version, object_key UNIQUE, bytes, media_type, scan_status |
| security_questions | id, letter_id, version, encrypted_prompt, normalization_policy |
| security_answers | id, question_id, answer_hash. Một dòng cho mỗi đáp án được chấp nhận |
| release_policies | letter_id PK, mode, release_at, timezone, expires_at, quorum, next_check_at |
| trusted_contacts | id, owner_id, encrypted_contact, accepted_at, revoked_at |
| release_events | id, letter_id, version, cycle_id, deadline, status, UNIQUE(letter_id,version,cycle_id) |
| release_confirmations | event_id, contact_id, decision, decided_at, PK(event_id,contact_id) |
| check_ins | id, user_id, cycle_id, due_at, confirmed_at, status |
| access_challenges | id, letter_id, version, method, expires_at, verified_at, attempts |
| access_codes | id, letter_id, version, code_hash, revoked_at, used_at |
| otp_verifications | id, challenge_id, otp_verifier, expires_at, consumed_at, attempts |
| access_sessions | id, token_hash UNIQUE, letter_id, version, expires_at, revoked_at |
| access_attempts | id, challenge_id, result, source_bucket, occurred_at |
| notifications | id, event_key UNIQUE, channel, status, next_attempt_at, attempts, provider_ref |
| audit_logs | id, actor_ref, action, resource_ref, outcome, request_id, created_at |

Index ưu tiên letters(owner_id,state,updated_at) với updated_at trong migration, release_policies(next_check_at), notifications(status,next_attempt_at) và access_attempts(challenge_id,occurred_at). Trước khi thêm tìm kiếm số điện thoại, bổ sung chỉ mục tra cứu riêng cho số đã xác minh, xử lý đổi chủ số và cho phép tắt ngay. Không xóa dây chuyền lịch sử kiểm toán khi xóa hồ sơ. Đặt lịch loại bỏ định danh theo chính sách lưu giữ.

<a id="api"></a>
## 6. Hợp đồng HTTP dự kiến

Đường dẫn bên dưới có tiền tố /api/v1. Riêng GET /health đã có trong contracts/openapi.yaml. Thêm hợp đồng và ví dụ giả vào file đó trước khi nối hai client.

| Phương thức và đường dẫn | Quyền | Kết quả mong đợi |
|---|---|---|
| POST /auth/register, /auth/verify, /auth/login, /auth/logout | Chủ tài khoản | Xác minh, tạo và kết thúc phiên |
| GET, PATCH /me/profile | A | Cập nhật hồ sơ, tùy chọn tìm kiếm |
| GET, POST /recipients | A | Danh sách phân trang và tạo người nhận |
| PATCH, DELETE /recipients/{id} | A | Chặn xóa nếu thư đang tham chiếu |
| GET, POST /letters | A | Liệt kê hoặc tạo nháp |
| GET, PATCH, DELETE /letters/{id} | A | Kiểm tra owner, If-Match khi sửa, chỉ xóa nháp |
| POST /letters/{id}/attachments | A | Tạo lượt tải tệp, chờ kiểm tra |
| POST /letters/{id}/publish, /letters/{id}/revoke | A | Xác nhận hoặc thu hồi có Idempotency-Key |
| POST /lookup | Khách | Mã hồ sơ trong body, trả nhãn được phép công khai |
| POST /challenges | Khách | Nhận letterRef, tạo thử thách giới hạn thời gian |
| POST /challenges/{id}/verify | Khách | Xác minh OTP hoặc mã trước khi trả câu hỏi |
| POST /challenges/{id}/answer | Khách | Kiểm tra đáp án và cấp phiên cho đúng một thư |
| GET, DELETE /reading-session | Phiên B | Đọc nội dung hoặc đóng phiên |
| GET /reading-session/files/{id} | Phiên B | Kiểm tra tệp thuộc thư và phiên bản |
| GET /me/activity | A | Lịch sử đã che định danh |
| POST /check-ins/{id}/confirm | A | Hủy chu kỳ đang chờ |
| POST /release-events/{id}/vote | Người được mời | Ghi phiếu duy nhất theo sự kiện |

Ví dụ kết quả tra cứu cho hai nhãn mẫu, không có nội dung, đáp án, khóa kho tệp hay địa chỉ nhận.

~~~json
{"displayName":"A","letters":[{"ref":"sample-b","label":"Gửi B","state":"LOCKED"},{"ref":"sample-c","label":"Gửi C","state":"LOCKED"}]}
~~~

Dùng 400 cho định dạng sai, 401 cho phiên hết hạn, 404 chung cho tài nguyên không tồn tại hoặc không được phép thấy, 409 cho xung đột, 429 kèm Retry-After khi vượt hạn mức. Trả mã lỗi ổn định và requestId, không trả stack trace. Không tiết lộ kênh liên hệ qua lỗi gửi OTP.

## 7. Bảo vệ ký ức và quyền riêng tư

1. **Khám phá có kiểm soát.** Mặc định là thư riêng. A có thể chọn biệt danh, tên che một phần, nhãn ẩn danh hoặc tên công khai sau khi xem trước. Không tìm gần đúng, không lập chỉ mục trang đọc, không đưa số điện thoại hoặc token vào URL, analytics hay log.
2. **Câu trả lời.** Chuẩn hóa Unicode NFC, bỏ khoảng trắng đầu cuối và gộp khoảng trắng lặp. A có thể cho phép bỏ dấu hoặc không phân biệt hoa thường, luôn xem trước biến thể. Kiểm thử “Đà Lạt”, “đà lạt”, “DA LAT”, “Đà   Lạt” và chữ đ. Băm từng đáp án bằng thư viện Argon2id được duy trì. Không dùng AI để đoán ý. Câu hỏi kỷ niệm có thể bị đoán nên cần bước chứng minh quyền nhận độc lập.
3. **Giá trị khởi điểm để kiểm thử.** OTP dùng một lần trong 5 phút, chờ 60 giây trước khi gửi lại. Sau 5 lần sai trong 15 phút, áp dụng thời gian chờ theo phiên và nguồn truy cập. Hạn chế cả theo thư và đích gửi để ngăn spam. Không khóa vĩnh viễn thư vì yêu cầu từ người lạ. Phiên đọc hết hạn sau 15 phút không hoạt động và tối đa 1 giờ. Kiểm tra thu hồi tại mỗi lần đọc.
4. **Phiên và nội dung.** Cookie web HttpOnly, Secure, SameSite với kiểm tra CSRF cho thao tác thay đổi. App dùng kho bảo mật hệ điều hành cho thông tin phiên. Nội dung nhạy cảm dùng Cache-Control no-store. Không lưu thư trong localStorage, push, bộ nhớ đệm công khai hay công cụ báo lỗi. Mã hóa nội dung bằng thư viện chuẩn và quản lý khóa tách khỏi DB. Thiết kế máy chủ giải mã theo quyền chưa bảo đảm mã hóa đầu cuối. Cần đánh giá quyền vận hành và quy trình truy cập khẩn cấp.
5. **Tệp.** Giới hạn thử nghiệm 5 ảnh JPEG/PNG tối đa 5 MB mỗi ảnh và một ghi âm tối đa 10 MB. Xác minh loại tệp thật, bỏ EXIF ảnh, quét tệp cách ly trước khi cho phép phát hành. Dọn tệp mồ côi và kiểm tra quyền cả khi tải lại. Không hứa ngăn người đọc chụp màn hình.
6. **Lưu giữ.** Cho A xuất dữ liệu sau khi xác thực lại. Khi xóa, vô hiệu phiên trước, xử lý tệp và bản sao theo lịch công bố. Kiểm tra khôi phục cả dữ liệu lẫn khóa trong môi trường cô lập. Trước beta cần chốt thời hạn lưu, cơ chế đồng ý liên hệ, xử lý khiếu nại, chi phí dài hạn và kế hoạch đóng dịch vụ. Không đưa dữ liệu người thật vào môi trường dev.

Tham khảo [OWASP Forgot Password Cheat Sheet](https://cheatsheetseries.owasp.org/cheatsheets/Forgot_Password_Cheat_Sheet.html) cho nguyên tắc mã một lần, chống dò và giới hạn của câu hỏi bảo mật.

<a id="roadmap"></a>
## 8. Lộ trình và backlog

Ước tính cho một lập trình viên toàn thời gian. Một tuần tương đương 5 ngày công. Khoảng 10–16 tuần cho MVP thử nghiệm nếu ít thay đổi. Giai đoạn sau MVP và thời gian chờ duyệt cửa hàng ứng dụng tính riêng. Mỗi dòng là một hạng mục để tách nhánh, có thể chia nhỏ tiếp theo hợp đồng, backend và client.

| Mã | Công việc | Phụ thuộc | Điều kiện nghiệm thu | Ngày |
|---|---|---|---|---|
| DY-01 | Kiểm tra bộ khung, CI, chốt định danh app, bối cảnh Impeccable | Bộ khung | CI xanh, mở 5 thư mẫu trên web và máy ảo | 2–3 |
| DY-02 | MySQL, Flyway, schema tài khoản và fixture | 01 | Migration chạy trên DB trống và nâng cấp lại không mất dữ liệu | 2–3 |
| DY-03 | Spring Security, email, đăng nhập và phục hồi | 02 | Chặn tài khoản chưa xác minh phát hành, thu hồi phiên khi đổi mật khẩu | 4–6 |
| DY-04 | Hồ sơ và danh bạ | 03 | A chỉ sửa được dữ liệu của A, B không cần bảng users | 2–4 |
| DY-05 | Soạn, lưu nháp, phiên bản và mã hóa | 04 | Không ghi đè thay đổi mới, DB và log không chứa nội dung rõ | 4–6 |
| DY-06 | Câu hỏi, mã riêng và OTP email | 05 | Hết hạn, dùng lại, sai biến thể đều có test | 3–5 |
| DY-07 | Phát hành trực tiếp, hẹn giờ, outbox và thu hồi | 05,06 | Hai worker chạy đồng thời chỉ tạo một sự kiện hợp lệ | 4–6 |
| DY-08 | Tra cứu và phiên khách | 06,07 | Phiên B chỉ lấy được đúng thư B, thu hồi chặn lần đọc tiếp | 3–5 |
| DY-09 | Next.js cho khách, deep link, giao diện đọc | 01,08 | Dùng điện thoại mở thư không cần đăng ký, không rò dữ liệu khi Back | 3–5 |
| DY-10 | Next.js cho người gửi và lịch sử | 04,07 | Từ tạo nháp tới xem trước, hẹn và thu hồi trên web | 4–6 |
| DY-11 | Upload ảnh, audio, xem và tải có kiểm soát | 05,08 | Tệp sai loại, lỗi mạng và truy cập chéo đều được xử lý | 4–6 |
| DY-12 | Flutter cho người gửi | 03,04,07,11 | Soạn và hẹn trên app, kiểm tra từ web, xử lý mất mạng | 5–8 |
| DY-13 | Flutter cho khách, liên kết và thông báo email | 08,09,11 | Cùng link hoạt động với web khi chưa cài app, không gửi trùng | 3–5 |
| DY-14 | Nhật ký, hỗ trợ, báo cáo và giới hạn truy cập | 08,10 | Hỗ trợ có thể tạm dừng nhưng không đọc được thư | 2–4 |
| DY-15 | E2E, sao lưu, khôi phục, staging và beta | 09–14 | Đạt bảng nghiệm thu, diễn tập rollback và phục hồi | 5–8 |

**Tổng 50–80 ngày công.** Các mốc bàn giao gồm nền tảng (01–04), nghiệp vụ thư (05–08), web (09–10), tệp và app (11–13), vận hành và beta (14–15). Sau khi chốt OpenAPI có thể dựng UI với fixture trước khi API xong. Chỉ đánh dấu hoàn thành khi đã chạy với API thật.

### Sau MVP

- DY-16 bổ sung xác minh điện thoại, thay đổi số, tra cứu opt-in và xử lý số cấp lại.
- DY-17 thêm check-in định kỳ, lịch 54 ngày và thông báo đẩy. Chạy ở chế độ mô phỏng trước để kiểm tra các lần phát hành sai.
- DY-18 thêm người tin cậy, ngưỡng biểu quyết và xử lý tranh chấp. Chỉ bật phát hành tự động sau khi kiểm thử mất liên lạc, sự cố hạ tầng và xác nhận trễ.
- DY-19 thêm album, video, nhiều thư theo tuổi hoặc cột mốc, tâm nguyện cá nhân và thư giới hạn số lần xem. Cần quy tắc khôi phục nếu mạng đứt ngay khi mở.

## 9. Kế hoạch nghiệm thu và vận hành

| Ca | Thao tác | Kết quả bắt buộc |
|---|---|---|
| AT-01 | A tạo 5 nhãn và 1 thư riêng, B tra mã | Chỉ 5 nhãn hiện ra, không thấy câu hỏi hay email |
| AT-02 | B mở đúng thư rồi yêu cầu nội dung, tệp C | Từ chối, không có URL tải hoặc dữ liệu C |
| AT-03 | B biết đáp án, chưa qua OTP hoặc mã | Không tạo phiên đọc |
| AT-04 | Gửi lại OTP, dùng OTP cũ hoặc gửi song song | Mã cũ vô hiệu, chỉ một lần thành công |
| AT-05 | Chạy lịch trước, đúng và sau giờ hẹn tại Asia/Ho_Chi_Minh | Không mở sớm, không nhân đôi sự kiện |
| AT-06 | Thu hồi khi worker đang xử lý hoặc B đang đọc | Không cấp quyền mới, yêu cầu sau thu hồi bị chặn |
| AT-07 | Mất mạng lúc lưu và thử lại từ app | Một nháp duy nhất, xung đột báo rõ |
| AT-08 | Thư chứa ký tự HTML, ảnh giả hoặc quá cỡ | Hiển thị văn bản an toàn, chặn tệp không hợp lệ |
| AT-09 | A tạo thư trên Android, B đọc trên web và ngược lại | Trạng thái nhất quán, B không phải đăng ký |
| AT-10 | Khôi phục backup trong môi trường cô lập | Mở được thư hợp lệ, vẫn chặn thư đã thu hồi, không gửi email thật |
| AT-11 | Sau MVP, A phản hồi trước hạn hoặc có người phản đối | Không phát hành, phiếu cũ không áp dụng cho chu kỳ sau |

**Trước khi phát hành** chạy CI, thử trên Chrome, Safari, Android và iOS, xem xét quyền dữ liệu, xác nhận khóa và kênh gửi riêng cho staging. Thử phục hồi từ bản sao đã mã hóa với mục tiêu ban đầu RPO 24 giờ và RTO 8 giờ. Đo tuổi hàng đợi, lỗi gửi, tỷ lệ 429 và số lần phát hành bất thường. Không gắn nội dung hay địa chỉ nhận vào metric.

**Khi nghi phát hành sai** tạm dừng worker và kênh thông báo, khóa phiên liên quan, bảo toàn nhật ký đã che, xác định phạm vi và xử lý thông báo sự cố. Chỉ mở lại sau khi kiểm thử hồi quy. Rollback phiên bản ứng dụng tương thích schema, không tự động xóa dữ liệu để lùi migration.

## 10. Nhật ký bàn giao

| Ngày | Hạng mục | Bằng chứng | Việc tiếp theo |
|---|---|---|---|
| 30/12/2026 | Khởi tạo | mvn verify, Next build, typecheck, test HTML, dart analyze và Flutter widget test đã qua. Chưa chạy CI hoặc thiết bị thật | DY-01, xác minh CI và thiết bị trước khi bắt đầu lưu dữ liệu |
| 30/12/2026 | DY-01 đang làm | [CI main](https://github.com/thisIsCenx04/doungyie/actions/runs/52744023528) xanh. Chốt dev.doungyie.doungyie cho Android/iOS, test định danh và HTML qua. Web typecheck, build và thử B–F trên Chrome với HTML đã build và CSS nguồn qua ở 360/390/768/1440 px. Đã tạo [bối cảnh Impeccable](PRODUCT.md). | Tạm dừng Android từ 30/12/2026. Hoãn cài SDK và thử B–F trên máy ảo đến khi tiếp tục Android. Web và API có thể tiếp tục độc lập. Còn xác minh CI nhánh qua PR vào dev khi được phép push. Flutter analyze và widget test mới chưa chạy cục bộ. |
| 30/12/2026 | DY-02 qua cục bộ trên MySQL 8.0.46 | Maven clean verify với mysql.it qua 2/2. Đã thử schema trống, nâng cấp V001 lên V002 giữ tài khoản giả, chạy lại và kiểm tra riêng tư. HealthTest qua với profile mysql. | Android tạm dừng. DY-01 ở cfd6b48. Chưa có Docker để xác minh MySQL 8.4. Kiểm tra CI qua PR vào dev khi được phép push, sau đó chốt OpenAPI cho DY-03. |
| 30/12/2026 | DY-03 API qua cục bộ | OpenAPI hợp lệ. Maven clean verify với mysql.it qua 4/4 trên MySQL 8.0.46, gồm V003, HTTP xác thực, chặn phát hành trên route thử và giới hạn yêu cầu. Web typecheck, build, test HTML qua. | Android tạm dừng, thiếu Flutter và Docker. Chờ CI MySQL 8.4. DY-04 chốt hợp đồng hồ sơ và người nhận. Thử lại quyền trên API phát hành thật ở DY-07. |
| 30/12/2026 | DY-04 API qua cục bộ | V004 danh bạ, hồ sơ và kiểm tra quyền theo phiên. Maven 5/5 MySQL 8.0.46 và 1 test mã hóa riêng qua. OpenAPI, npm ci, typecheck, build, test HTML qua. | DY-05 gắn khóa ngoại và thử chặn xóa người nhận có thư. Chưa thử MySQL 8.4 và Flutter. Android tạm dừng. |
| 30/12/2026 | DY-05 API qua cục bộ | V005, Maven 7/7 MySQL 8.0.46. Hai lần lưu đồng thời chỉ một thành công, thử lại không nhân đôi, chặn truy cập chéo và xóa liên hệ đang dùng. Test log từng đỏ, sau sửa không thấy chuỗi mẫu. OpenAPI, web typecheck, build và HTML qua. | DY-06 bảo vệ quyền nhận. Chưa chạy Flutter, CI MySQL 8.4. |
| 30/12/2026 | DY-06 API chủ thư và dịch vụ xác thực qua cục bộ | V006, Maven 10/10 MySQL 8.0.46, OTP đồng thời chỉ một thành công, kiểm tra Unicode, hết hạn, gửi lại, mã riêng và giới hạn. Quét log mẫu sạch. OpenAPI và web qua. | DY-07 thay trạng thái giả bằng luồng phát hành. DY-08 nối HTTP cho khách. Chưa chạy Flutter và CI MySQL 8.4. |
| 30/12/2026 | DY-07 API qua cục bộ | V007, Maven 11/11 MySQL 8.0.46, API phát hành thật, thử trước giờ và đúng giờ UTC, hai worker chỉ tạo một sự kiện, thu hồi chặn thử thách. OpenAPI và web qua. | DY-08 tra cứu, phiên đọc. Chưa chạy Flutter, CI MySQL 8.4 hay gửi email thật. |
| 30/12/2026 | DY-08 API qua cục bộ | V008, Maven 12/12 MySQL 8.0.46. Fixture năm nhãn công khai và một riêng. Thử phiên đúng thư, thu hồi, đóng, hết hạn 15 phút và tối đa một giờ. OpenAPI, typecheck, build, test HTML qua. | DY-09 nối web. Tệp chờ DY-11. Chưa chạy Flutter và CI MySQL 8.4. |
| 30/12/2026 | DY-09 web khách qua cục bộ | Typecheck, build, Playwright Chrome với fixture và với Spring/MySQL 8.0.46 qua. Maven 12/12. Đã thử 360/390/768/1440 px, chữ 200%, bàn phím, liên kết, lỗi mã, ngoại tuyến, đóng và Back/Forward. | Dừng tại DY-09 theo yêu cầu. Chưa thử máy thật, Safari, trình đọc màn hình, zoom toàn trang hoặc CI MySQL 8.4. Android tạm dừng. |
| 30/12/2026 | DY-10 web người gửi qua cục bộ | OpenAPI, V009, Maven 12/12 trên MySQL 8.0.46, typecheck, build và Playwright Chrome qua. Đã thử đăng nhập bằng tài khoản giả, liên hệ, nháp, xem trước 360/390/768/1440 px, mã riêng, hẹn giờ Việt Nam, tải lại, thu hồi, lịch sử riêng và đăng xuất. | DY-11 tệp riêng tư. Android vẫn tạm dừng. Chưa thử CI MySQL 8.4, Flutter, Safari, máy thật, trình đọc màn hình hay email thật. |
| 30/12/2026 | Tích hợp DY-01 đến DY-10 | Giữ đủ lịch sử các nhánh và quy tắc làm việc từ origin/dev. Test định danh, typecheck, build và Playwright với fixture qua cục bộ. | Kiểm tra CI trên dev sau push. DY-11 là mốc phát triển kế tiếp. Android tiếp tục tạm dừng. |
| 31/12/2026 | DY-11 API và web qua cục bộ | V010, OpenAPI 24 đường dẫn, Maven 17/17 với MySQL 8.0.46, profile Railway qua TLS cục bộ, typecheck, build, Playwright khách và người gửi 360/390/768/1440 px. Đã thử lỗi lưu, EXIF, WAV, tải chéo và thu hồi. | Cloudinary và clamd mô phỏng, chưa chạy trên Railway, thiết bị thật hoặc trình đọc màn hình. Android DY-12/13 tạm dừng. Tiếp theo DY-14. |
| 31/12/2026 | DY-14 API hỗ trợ và báo cáo web qua cục bộ | CI DY-11 xanh. V011, OpenAPI 28 đường dẫn, Maven 19/19 MySQL 8.0.46, typecheck, build và Playwright khách, người gửi qua. Thử 11 lịch cùng giờ, hạn mức 10, chặn hỗ trợ đọc thư và hủy thông báo. | Chưa cấp vai trò thật. Android vẫn dừng. Có thể diễn tập AT-10 độc lập trước khi đủ điều kiện beta DY-15. |
| 31/12/2026 | DY-15 một phần, AT-10 cục bộ | CI DY-14 xanh. RestoreDrillTest qua 1/1 MySQL 8.0.46. Đọc đúng thư hợp lệ, chặn REVOKED và PAUSED ngay cả với token còn hạn, kiểm tra nhật ký, không gửi email. Đã kiểm tra dọn hai schema thử. | Chờ CI MySQL 8.4, thử khôi phục khóa và tệp trên staging khi được cấp môi trường. DY-12/13 vẫn tạm dừng, chưa đủ điều kiện beta. |
| 31/12/2026 | DY-15 kiểm tra tích hợp và mở rộng AT-10 | Railway MySQL 9.7.4 TLS 1.3 đã chạy và validate 11 migration, 21 bảng. API cục bộ đọc đúng lịch sử và /health 200. Cloudinary raw authenticated thử ảnh giả .enc, đọc và giải mã khớp, xóa rồi kiểm tra NotFound. Maven 20/20 gồm Playwright và phục hồi ảnh giả qua kho mô phỏng. | Chưa cấu hình clamd để thử tải lên toàn luồng, chưa diễn tập khôi phục dịch vụ thật. Chưa triển khai ứng dụng. Android vẫn tạm dừng. |
| 31/12/2026 | DY-11 tạm bỏ quét khi phát triển cục bộ | Maven 21/21 có Playwright và phục hồi. Nạp .env, xác nhận API giới hạn ở 127.0.0.1, xử lý PNG không có clamd, /health 200. Railway áp dụng riêng V012 và validate 12/12, vẫn 21 bảng. | Chỉ dùng tệp giả tin cậy. Bật lại quét trước khi chia sẻ ứng dụng. Chưa triển khai ứng dụng hoặc tiếp tục Android. |
| 31/12/2026 | DY-10 web người gửi | Typecheck, build, Playwright và OwnerApiTest 9/9 qua. Thử thêm, sửa, xóa liên hệ, chọn OTP và xác nhận xóa nháp. | OTP cần dịch vụ gửi email. Tiếp theo giao diện hỗ trợ. |
| 31/12/2026 | DY-14 giao diện hỗ trợ | Typecheck, build, Playwright và OwnerApiTest 9/9. Tài khoản hỗ trợ đăng nhập ở /letters, chỉ thấy báo cáo và xác nhận tạm dừng, không thấy nội dung hoặc địa chỉ. | Chưa cấp quyền thật. Tiếp theo dịch vụ email. |
| 31/12/2026 | DY-03/06/07 SMTP | V013, Maven 24/24 MySQL local, typecheck, build, Playwright. SMTP thật nhận một email thử về chính địa chỉ gửi. Đã kiểm tra từ chối thiếu STARTTLS, retry và hủy thông báo bằng dữ liệu giả. | Chưa xác nhận thư vào inbox hoặc chạy worker trên hosting. Tiếp theo xuất và xóa tài khoản. |
| 31/12/2026 | DY-15 dữ liệu cá nhân | OpenAPI 30 đường dẫn, typecheck, build và Playwright tải ZIP. OwnerApiTest qua 12/12 sau sửa định vị nút nháp. Railway đã validate 13 migration. | Chỉ xóa tài khoản giả trên MySQL local. Chưa thử xóa bản sao trên kho thật. |
| 31/12/2026 | DY-11 tệp lớn | 26/26 Maven, build, typecheck, Playwright tải và phát WAV 5 MiB qua các phần 3 MiB. OpenAPI đã kiểm tra. | Tối đa 6 lượt đồng thời mỗi API, một lượt mỗi chủ thư, hết hạn 3 phút. Giữ phần mã hóa trong RAM, cần một instance. Chưa chạy trên Vercel. |
| 31/12/2026 | DY-15 chạy thử | API health ok, web 200, phiên thiếu 401, mã giả 404. Chrome 360/390/768/1440 và CSS zoom 200% không tràn ngang ở hai trang đầu. | Đã chuẩn bị Vercel, chưa deploy. Cần API HTTPS trước khi công khai. |
| 31/12/2026 | DY-20 R2 | 27/27 test, MySQL và Playwright, đóng gói riêng thành công. Profile r2 dùng cho tệp mới, khóa cũ tiếp tục dùng Cloudinary. | Chưa có khóa R2 để thử thật. Không chuyển dữ liệu cũ. |
| 31/12/2026 | DY-21 Gmail API | Test Gmail mô phỏng thành công, giới hạn tốc độ, lỗi máy chủ và mất kết nối. | Chọn gmail hoặc smtp. Chưa có OAuth để gửi qua Gmail API thật. |
| 31/12/2026 | DY-22 Cron | Maven 29/29 gồm MySQL, phục hồi, E2E và HTTP Cron. Node 2/2, Wrangler dry-run, YAML hợp lệ. | Chưa cài secret và lịch thật. |
| 31/12/2026 | DY-23 Render | Schema Blueprint hợp lệ, RenderProfileTest qua trên MySQL TLS tạm với profile railway,gmail,r2,cron,release-worker và khóa giả. Docker build trong CI. | Cần tài khoản và khóa để triển khai. Chưa bật tải tệp trên môi trường công khai. |
