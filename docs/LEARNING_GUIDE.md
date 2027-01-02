# Learning Guide

Tài liệu học gắn với dự án CUN. Thuật ngữ kỹ thuật giữ tiếng Anh. Mỗi khái niệm trả lời: là gì, vì sao CUN cần,
hoạt động ra sao, dùng ở đâu, lỗi thường gặp, đánh đổi, thực tế và cách trả lời phỏng vấn.

> Các câu trả lời phỏng vấn mô tả **thiết kế**. Chỉ nói "em đã làm" sau khi milestone tương ứng có code và test.

## Lộ trình

| Milestone | Học gì | Tự kiểm tra: bạn làm được khi không nhìn tài liệu? |
|---|---|---|
| M1 | OOP trong Java, IoC/DI, auto-configuration, Maven, Docker, CI | Giải thích một request đi từ nginx đến controller; tự tạo một bean và test nó |
| M2 | Spring Security, session, CSRF, reset mật khẩu, JPA cơ bản | Vẽ luồng login; giải thích vì sao thiếu CSRF token bị 403 và vì sao chỉ lưu hash của reset token |
| M3 | Quan hệ JPA, N+1, index, phân quyền theo dữ liệu, state machine kiểm duyệt, design tokens | Tìm và sửa một lỗi N+1; đọc được `EXPLAIN` |
| M4 | Transaction, isolation, lock | Viết test làm lộ lỗi oversell rồi sửa |
| M5 | Idempotency, state machine, thiết kế transaction | Bảo vệ thiết kế checkout trước câu hỏi "nếu mất mạng ở bước này?" |
| M6 | Webhook, HMAC, ports and adapters | Nêu 4 thời điểm IPN có thể đến và kết quả của từng trường hợp |
| M7 | Truy vấn báo cáo, audit | Tính tay một báo cáo và đối chiếu |
| M8 | Load test, profiling, OWASP | Trình bày một cải thiện có số đo trước và sau |
| M9 | Triển khai, backup, vận hành | Tự rollback và restore |

**Cách học với AI:** tự phác thảo trước, để AI phản biện, rồi giải thích lại bằng lời của mình. Ở mỗi milestone, hãy tự viết
ít nhất một phần cốt lõi. Gợi ý: câu lệnh giữ hàng ở M4 và state machine ở M5.

---

## 1. Dependency Injection và IoC (M1)

- **Là gì:** class không tự `new` thứ nó cần mà nhận qua constructor. IoC là việc giao quyền tạo và nối object cho Spring.
- **Vì sao CUN cần:** `order` cần `PaymentGateway`; lúc chạy là VNPay, lúc test là bản giả.
- **Hoạt động:** Spring quét các bean, dựng đồ thị phụ thuộc, tạo object theo thứ tự rồi truyền vào constructor.
- **Dùng ở đâu:** mọi service, `Clock` (để test hết hạn thanh toán), `ImageStorage`.
- **Lỗi thường gặp:** field injection (`@Autowired` trên field) làm khó test và che giấu class có quá nhiều phụ thuộc; giữ state thay đổi trong bean singleton gây lỗi khi nhiều request chạy song song.
- **Đánh đổi:** dễ thay thế và test, nhưng luồng tạo object khó thấy hơn.
- **Thực tế:** là nền tảng của hầu hết ứng dụng Spring; constructor injection là chuẩn.
- **Phỏng vấn:** "DI giúp em tách nghiệp vụ khỏi hạ tầng. Ví dụ order chỉ biết interface PaymentGateway, nên em test được luồng thanh toán mà không cần gọi VNPay."

## 2. Modular Monolith (M1)

- **Là gì:** một ứng dụng, một lần deploy, nhưng bên trong chia module có ranh giới được kiểm tra tự động.
- **Vì sao CUN cần:** checkout phải ghi order, tồn kho và payment cùng lúc. Với microservices, việc này cần saga và xử lý bù trừ; với monolith chỉ cần một transaction.
- **Hoạt động:** mỗi module công khai một API nhỏ, phần còn lại nằm trong `internal`. Spring Modulith làm build thất bại nếu có vòng lặp hoặc truy cập trái phép.
- **Dùng ở đâu:** toàn bộ backend. Ví dụ `payment` không biết `order`; nó phát `PaymentSucceeded` và `order` lắng nghe.
- **Lỗi thường gặp:** chia package nhưng vẫn gọi repository của nhau; đưa mọi thứ vào `common`.
- **Đánh đổi:** đơn giản và nhất quán, nhưng không scale riêng từng phần và một lỗi nặng có thể ảnh hưởng cả hệ thống.
- **Thực tế:** thường là điểm khởi đầu hợp lý khi team nhỏ và ranh giới nghiệp vụ chưa ổn định.
- **Phỏng vấn:** "Em chọn modular monolith vì một người phát triển và checkout cần ACID. Em chỉ tách service khi có bằng chứng cần scale hoặc deploy độc lập."

## 3. Entity, DTO và N+1 (M2–M3)

- **Là gì:** entity ánh xạ bảng; DTO là dữ liệu qua API. N+1 là 1 truy vấn lấy danh sách rồi thêm N truy vấn cho từng phần tử.
- **Vì sao CUN cần:** trả entity `UserAccount` có thể lộ `password_hash`; trang 20 sản phẩm có thể thành 41 truy vấn.
- **Hoạt động:** quan hệ lazy chỉ truy vấn khi được truy cập. Cách xử lý: `JOIN FETCH`, `@EntityGraph`, batch fetching hoặc DTO projection.
- **Dùng ở đâu:** danh sách sản phẩm, lịch sử đơn hàng.
- **Lỗi thường gặp:** đổi sang `EAGER` để chữa N+1; join fetch collection cùng phân trang khiến Hibernate phân trang trong bộ nhớ.
- **Đánh đổi:** DTO thêm code mapping nhưng tách API khỏi database.
- **Thực tế:** một trong những nguyên nhân chậm phổ biến nhất ở ứng dụng JPA; cần đếm truy vấn trong test.
- **Phỏng vấn:** "Em phát hiện N+1 bằng cách đếm truy vấn trong integration test, rồi chọn projection cho màn hình danh sách."

## 4. Session, JWT và CSRF (M2)

- **Là gì:** session lưu trạng thái đăng nhập ở server, trình duyệt chỉ giữ ID. JWT chứa thông tin đã ký ở phía client. CSRF là việc trang khác lợi dụng cookie của bạn để gửi request.
- **Vì sao CUN cần:** admin khóa tài khoản phải có hiệu lực ngay. Session xóa được ngay; JWT vẫn dùng được đến khi hết hạn nếu không có thêm danh sách thu hồi.
- **Hoạt động:** cookie `HttpOnly` nên JavaScript không đọc được. Request thay đổi dữ liệu phải kèm CSRF token trong header, thứ mà trang khác không đọc được.
- **Dùng ở đâu:** toàn bộ đăng nhập. IPN không dùng session mà xác thực bằng chữ ký.
- **Lỗi thường gặp:** tắt CSRF "cho chạy được"; lưu JWT trong `localStorage`; nghĩ rằng JWT được mã hóa, trong khi thường chỉ được ký.
- **Đánh đổi:** session cần nơi lưu chung khi chạy nhiều server; JWT hợp với mobile hoặc nhiều API.
- **Thực tế:** cả hai đều phổ biến; chọn theo loại client và nhu cầu thu hồi.
- **Phỏng vấn:** "Em không mặc định dùng JWT. Client duy nhất là SPA cùng origin nên session cookie đơn giản hơn và thu hồi được ngay. Nếu có mobile app em sẽ xem lại."

## 5. Authentication, role và ownership (M2–M3)

- **Là gì:** authentication hỏi "bạn là ai"; role hỏi "loại người dùng này được làm gì"; ownership hỏi "bản ghi này có phải của bạn không".
- **Vì sao CUN cần:** mọi seller có cùng role, nên role không ngăn được Seller A sửa hàng của Seller B.
- **Hoạt động:** thêm chủ sở hữu vào điều kiện truy vấn: `findByIdAndShopId(id, shopIdFromSession)`.
- **Dùng ở đâu:** mọi endpoint `/seller`, `/orders`, `/me`.
- **Lỗi thường gặp:** chỉ ẩn nút ở frontend; nhận `shopId` từ request; dựa vào UUID khó đoán thay cho kiểm tra quyền.
- **Đánh đổi:** trả 404 che giấu sự tồn tại của dữ liệu, nhưng khó debug hơn 403.
- **Thực tế:** Broken Access Control là nhóm rủi ro đứng đầu OWASP Top 10.
- **Phỏng vấn:** "Role là chưa đủ với marketplace. Em đưa ownership vào truy vấn và có test tự động dùng seller B truy cập dữ liệu seller A."

## 6. Transaction, isolation và chống oversell (M4)

- **Là gì:** transaction gom nhiều thay đổi thành một: thành công hết hoặc không gì cả. Isolation quy định các transaction song song thấy gì của nhau.
- **Vì sao CUN cần:** còn 1 sản phẩm, hai người cùng đọc "còn 1" và cùng mua. Đây là lỗi *lost update*; chỉ thêm `@Transactional` **không** sửa được ở READ COMMITTED.
- **Hoạt động:** `UPDATE ... SET reserved = reserved + q WHERE on_hand - reserved >= q`. Lệnh thứ hai chờ lệnh đầu commit, sau đó PostgreSQL kiểm tra lại điều kiện trên dữ liệu mới; kết quả 0 dòng nghĩa là hết hàng.

| Cách | Khi nào hợp |
|---|---|
| Atomic update (CUN dùng cho kho) | Điều kiện đơn giản, tranh chấp cao |
| Optimistic lock, `@Version` (CUN dùng cho sửa sản phẩm) | Ít tranh chấp, có thể yêu cầu người dùng thử lại |
| Pessimistic lock, `SELECT FOR UPDATE` (CUN dùng cho đổi trạng thái) | Cần đọc, xét nhiều luật rồi mới ghi |

- **Lỗi thường gặp:** gọi method `@Transactional` từ trong cùng class nên proxy không can thiệp; checked exception mặc định không rollback; khóa theo thứ tự khác nhau gây deadlock; gọi API ngoài trong transaction.
- **Đánh đổi:** khóa càng chặt càng an toàn nhưng càng giảm khả năng chạy song song.
- **Thực tế:** giữ hàng, đặt vé và trừ số dư đều là cùng một bài toán.
- **Phỏng vấn:** "Em đẩy kiểm tra và cập nhật vào một câu SQL, thêm CHECK constraint làm lớp chặn cuối, sắp thứ tự khóa theo variant ID để tránh deadlock, và chứng minh bằng test 50 luồng mua 10 sản phẩm."

## 7. Idempotency (M5–M6)

- **Là gì:** gửi cùng một yêu cầu nhiều lần cho cùng kết quả như một lần.
- **Vì sao CUN cần:** người dùng bấm hai lần, mạng timeout rồi gửi lại, VNPay gửi lại IPN.
- **Hoạt động:** client tạo key; unique constraint `(customer_id, idempotency_key)` cho phép đúng một request thắng; request còn lại nhận về đơn đã tạo.
- **Dùng ở đâu:** `POST /checkout` dùng key; IPN dùng mã tham chiếu và trạng thái attempt.
- **Lỗi thường gặp:** kiểm tra "đã có chưa" rồi mới insert mà không có unique constraint; tạo key mới mỗi lần retry; chỉ disable nút ở frontend.
- **Đánh đổi:** thêm cột và cách xử lý khi cùng key nhưng khác nội dung.
- **Thực tế:** Stripe và nhiều API thanh toán dùng `Idempotency-Key`.
- **Phỏng vấn:** "Timeout không cho biết server đã xử lý hay chưa. Idempotency key giúp client retry an toàn, còn database mới là nơi đảm bảo."

## 8. Webhook thanh toán (M6)

- **Là gì:** server của cổng thanh toán gọi server của mình để báo kết quả (VNPay gọi là IPN).
- **Vì sao CUN cần:** khách có thể đóng trình duyệt sau khi trả tiền, và URL trả về trình duyệt không đáng tin để cập nhật đơn.
- **Hoạt động:** kiểm tra chữ ký HMAC, mã tham chiếu và số tiền; khóa payment; cập nhật nếu chưa xử lý; trả mã để VNPay dừng gửi lại, và chỉ trả sau khi commit.
- **Dùng ở đâu:** `GET /payments/vnpay/ipn`.
- **Lỗi thường gặp:** đánh dấu đã trả tiền từ trang return; không so số tiền; quên VNPay nhân số tiền với 100; bỏ qua trường hợp tiền đến sau khi đơn hết hạn.
- **Đánh đổi:** trạng thái cuối có thể đến trễ, nên giao diện phải có bước "đang xác nhận".
- **Thực tế:** mọi tích hợp thanh toán đều phải chấp nhận webhook đến trễ, trùng hoặc sai thứ tự.
- **Phỏng vấn:** "Em chỉ tin IPN đã xác thực. Nếu tiền đến sau khi đơn hết hạn, em không hồi sinh đơn vì hàng có thể đã bán, mà ghi nhận một khoản cần hoàn."

## 9. State machine và snapshot (M5)

- **Là gì:** state machine liệt kê các chuyển trạng thái hợp lệ. Snapshot là sao chép dữ liệu tại thời điểm mua.
- **Vì sao CUN cần:** không thể giao đơn đã hủy; seller đổi giá hôm nay không được làm đổi hóa đơn hôm qua.
- **Hoạt động:** entity có hành vi như `ship(...)` tự kiểm tra trạng thái, thay cho `setStatus(...)`.
- **Dùng ở đâu:** `seller_order`, `shop`, `order_item`.
- **Lỗi thường gặp:** `if` rải rác ở nhiều service; `order_item` chỉ lưu `product_id` rồi join lấy giá hiện tại.
- **Đánh đổi:** snapshot lặp dữ liệu, nhưng đây là dữ liệu lịch sử chứ không phải dư thừa sai chuẩn hóa.
- **Thực tế:** hóa đơn, hợp đồng, vận đơn đều lưu giá trị tại thời điểm phát sinh.
- **Phỏng vấn:** "Giá trong catalog là giá hiện tại, giá trong order là sự kiện đã xảy ra. Hai khái niệm khác nhau nên em lưu riêng."

## 10. Optimistic locking và content revision (M3)

- **Là gì:** `version` trả lời "bản tôi đang giữ còn mới không"; `content_revision` trả lời "đây là nội dung nào".
- **Vì sao CUN cần:** admin mở màn hình duyệt lúc 9:00, seller sửa ảnh lúc 9:01, admin bấm duyệt lúc 9:02. Không được duyệt nhầm ảnh mới.
- **Hoạt động:** `UPDATE ... WHERE status = 'PENDING_REVIEW' AND content_revision = 7`; 0 dòng nghĩa là nội dung đã đổi.
- **Dùng ở đâu:** [PRODUCT_MODERATION.md](PRODUCT_MODERATION.md#5-concurrency).
- **Lỗi thường gặp:** đọc trạng thái, kiểm tra trong Java rồi mới ghi; nghĩ rằng sửa bảng con sẽ tự tăng `@Version` của bảng cha; viết UPDATE trực tiếp mà quên tăng `version`.
- **Đánh đổi:** thêm hai cột và phải phân loại mọi thay đổi.
- **Thực tế:** hệ thống duyệt nội dung, hợp đồng và pull request đều gắn phê duyệt với một phiên bản cụ thể.
- **Phỏng vấn:** "Phê duyệt phải gắn với đúng nội dung đã xem. Giống như GitHub có thể hủy approval khi có commit mới."

## 11. Local transaction và hệ thống bên ngoài (M5–M6)

- **Là gì:** ACID chỉ có hiệu lực trong một database. Với VNPay chỉ có *eventual consistency*: hai bên khớp nhau sau một thời gian, nhờ thông báo và đối soát.
- **Vì sao CUN cần:** không thể rollback tiền khách đã trả, cũng không thể bắt VNPay chờ database của mình commit.
- **Hoạt động:** ghi ý định trước (`payment_attempt`), thanh toán diễn ra ngoài transaction, rồi áp dụng kết quả trong một transaction khác. Thiếu kết quả thì chủ động hỏi lại.
- **Dùng ở đâu:** [CHECKOUT_AND_PAYMENT.md](CHECKOUT_AND_PAYMENT.md), nhất là bảng tình huống lỗi.
- **Lỗi thường gặp:** gọi API ngoài trong `@Transactional` làm giữ khóa và connection; trả `00` cho VNPay trước khi commit; nghĩ rằng webhook chắc chắn sẽ đến.
- **Đánh đổi:** phải định nghĩa nhiều trạng thái trung gian, nhưng không cần message broker hay saga framework.
- **Thực tế:** mọi hệ thống thanh toán đều có bước reconciliation.
- **Phỏng vấn:** "Em tách rõ phần ACID và phần không ACID. VNPay chỉ gọi lại IPN tối đa 10 lần, cách nhau 5 phút, nên em thêm job truy vấn để không mất giao dịch nếu hệ thống ngừng lâu hơn."

## 12. Reset mật khẩu an toàn (M2)

- **Là gì:** cấp quyền đổi mật khẩu tạm thời qua email bằng token ngẫu nhiên.
- **Vì sao CUN cần:** reset token có sức mạnh tương đương mật khẩu, nên thường là đường tấn công dễ nhất.
- **Hoạt động:** gửi token cho người dùng nhưng chỉ lưu SHA-256; một câu UPDATE có điều kiện bảo đảm token chỉ dùng được một lần.
- **Dùng ở đâu:** [SECURITY.md](SECURITY.md#password-reset-fr-id-05).
- **Lỗi thường gặp:** báo "email không tồn tại"; lưu token nguyên bản; không hủy session cũ; tạo link từ header `Host`.
- **Đánh đổi:** thông báo chung chung kém tiện hơn khi người dùng gõ sai email.
- **Thực tế:** đây là yêu cầu cơ bản trong hướng dẫn của OWASP.
- **Phỏng vấn:** "Mật khẩu cần bcrypt vì con người chọn chuỗi dễ đoán. Token 256-bit ngẫu nhiên thì không đoán được nên SHA-256 là đủ."

## 13. Design tokens (M1–M3)

- **Là gì:** đặt tên theo mục đích (`color-error`) thay vì theo giá trị (`#DC2626`).
- **Vì sao CUN cần:** ba khu vực dùng chung một nhận diện, và bảng màu có những cặp không đủ tương phản cho chữ nhỏ.
- **Hoạt động:** CSS variables giữ giá trị, component chỉ dùng tên.
- **Dùng ở đâu:** [DESIGN_SYSTEM.md](DESIGN_SYSTEM.md).
- **Lỗi thường gặp:** đặt tên `red-button`; viết mã màu trong component; chỉ dùng màu để báo trạng thái.
- **Đánh đổi:** thêm một lớp đặt tên, nhưng đổi giao diện ở một nơi.
- **Thực tế:** là cầu nối phổ biến giữa designer và developer.
- **Phỏng vấn:** "Đỏ thương hiệu và đỏ báo lỗi trùng nhau, nên em tách token và luôn kèm icon với chữ cho lỗi."

## 14. Chiến lược test (M1–M8)

- **Là gì:** nhiều test nhanh ở mức nhỏ, ít test chậm ở mức toàn hệ thống.
- **Vì sao CUN cần:** lỗi nguy hiểm nhất nằm ở concurrency và SQL, là nơi mock không phát hiện được.
- **Hoạt động:** Testcontainers chạy PostgreSQL thật trong Docker cho mỗi lần test.
- **Dùng ở đâu:** xem [TESTING_STRATEGY.md](TESTING_STRATEGY.md).
- **Lỗi thường gặp:** mock repository rồi tin rằng truy vấn đúng; dùng H2 thay PostgreSQL; chạy theo % coverage; `@Transactional` trên test khiến dữ liệu không commit nên không kiểm tra được concurrency.
- **Đánh đổi:** test với database thật chậm hơn nhưng đáng tin hơn.
- **Thực tế:** CI chặn merge khi test thất bại.
- **Phỏng vấn:** "Coverage cho biết dòng nào đã chạy, không cho biết luật nào được bảo vệ. Em ưu tiên kịch bản rủi ro cao như oversell và IPN trùng."

## 15. Bộ khung Spring Boot (M1-03)

Phần này đi theo code thật trong [backend/](../backend/README.md). Hãy mở file tương ứng khi đọc.

### Từ mã nguồn đến chương trình chạy

- **JVM, JDK, Maven:** JDK chứa trình biên dịch `javac` và JVM. `javac` đổi `.java` thành bytecode, JVM chạy bytecode đó. Maven không biên dịch thay `javac`; nó tải thư viện rồi gọi các bước theo thứ tự: `compile` → `test` → `package` → `verify`.
- **Maven Wrapper và Maven cài sẵn:** `mvnw.cmd` tự tải đúng Maven 3.9.16 ghi trong [maven-wrapper.properties](../backend/.mvn/wrapper/maven-wrapper.properties) và so SHA-256 trước khi dùng. Maven cài toàn máy thì mỗi người một phiên bản, dễ gặp lỗi "máy tôi chạy được".
- **POM và quản lý phiên bản:** [pom.xml](../backend/pom.xml) kế thừa `spring-boot-starter-parent`. Parent này chứa bảng phiên bản đã được thử cùng nhau, nên các starter không ghi `<version>`. Chỉ Spotless phải tự ghi vì Spring Boot không quản lý nó.
- **Lỗi thường gặp:** ghi đè một phiên bản do Boot quản lý "cho mới" rồi gặp `NoSuchMethodError` lúc chạy.

### Bên trong ứng dụng

- **ApplicationContext:** "thùng chứa" mọi object do Spring quản lý. `SpringApplication.run(...)` trong [CunApplication](../backend/src/main/java/com/cun/ecommerce/CunApplication.java) tạo ra nó.
- **Bean:** một object nằm trong thùng chứa đó. `securityFilterChain` là bean đầu tiên CUN tự viết.
- **Dependency Injection:** method `securityFilterChain(HttpSecurity http)` không tự tạo `HttpSecurity`; Spring truyền vào. Xem thêm mục 1.
- **Auto-configuration:** Boot nhìn thư viện có mặt rồi tự tạo bean. Có `starter-webmvc` nên có Tomcat ở port 8080. Mặt trái: có `starter-security` nên Boot cũng tự tạo user kèm mật khẩu ngẫu nhiên in ra log. CUN tắt phần này bằng `exclude`.

### Bảo mật mặc định

- **Filter chain:** mỗi request đi qua một chuỗi filter **trước** khi tới controller. Với CUN, thứ tự đáng nhớ là CSRF rồi mới tới phân quyền. Vì vậy `POST` thiếu token nhận 403, còn `GET` nhận 401.
- **Deny by default:** [SecurityConfiguration](../backend/src/main/java/com/cun/ecommerce/config/SecurityConfiguration.java) liệt kê những gì được phép rồi kết thúc bằng `anyRequest().denyAll()`. Quên khai báo một endpoint mới thì nó bị chặn, không bị lộ.
- **Bẫy đã gặp:** khi có lỗi 400, Tomcat chuyển nội bộ sang `/error`. Nếu chặn cả bước này, client nhận 401 sai sự thật. Vì vậy có dòng `dispatcherTypeMatchers(ERROR)`.
- **Actuator:** cung cấp endpoint vận hành. `health` cho biết ứng dụng còn sống; `env` hay `heapdump` có thể lộ secret nên không được mở.

### Hai loại test

| | Unit test | Test với ApplicationContext |
|---|---|---|
| Chạy gì | Một class, không có Spring | Cả ứng dụng, ở đây kèm Tomcat thật |
| Tốc độ | Mili giây | Vài giây |
| Bắt được | Sai logic | Sai cấu hình, sai cách nối các phần |

M1-03 chưa có logic nên chưa có unit test. [SecurityBaselineTests](../backend/src/test/java/com/cun/ecommerce/config/SecurityBaselineTests.java) dùng server thật vì lỗi `/error` ở trên chỉ xuất hiện khi có servlet container.

**Test có đáng tin không?** Hãy cố ý làm hỏng code: đổi `denyAll()` thành `permitAll()` rồi chạy `.\mvnw.cmd test`. Test phải đỏ. Nhớ hoàn tác.

- **Đánh đổi:** auto-configuration giúp bắt đầu nhanh nhưng phải biết nó đã tạo gì; muốn xem, chạy với `--debug`.
- **Phỏng vấn:** "Em bắt đầu bằng chặn tất cả rồi mới mở từng endpoint. Em có test chứng minh kể cả khi ai đó cấu hình nhầm để lộ mọi Actuator endpoint thì filter chain vẫn trả 401."

**Tự kiểm tra:** vì sao `POST` không có token nhận 403 mà không phải 401? Nếu bỏ `starter-actuator`, request tới health sẽ nhận mã gì, và vì sao?

## 16. Database nền (M1-04)

Phần này đi theo code thật trong [infrastructure/](../infrastructure/README.md) và [backend/](../backend/README.md).

### Từ Java đến một dòng dữ liệu

Một truy vấn đi qua các lớp: **JPA/Hibernate → DataSource (pool) → JDBC driver → PostgreSQL**.

- **DBMS và database quan hệ:** PostgreSQL là DBMS, tức chương trình quản lý dữ liệu. "Quan hệ" nghĩa là dữ liệu nằm trong bảng, nối với nhau bằng khóa và được constraint bảo vệ.
- **JDBC:** bộ interface chuẩn để Java nói chuyện với database. `org.postgresql:postgresql` là driver hiện thực nó.
- **DataSource:** nơi ứng dụng xin connection. Địa chỉ và user nằm trong [application.yml](../backend/src/main/resources/application.yml).
- **Connection pooling:** mở connection tốn thời gian, nên HikariCP giữ sẵn một số connection để dùng lại. `connection-timeout: 5000` nghĩa là chờ tối đa 5 giây rồi báo lỗi.
- **ORM, JPA, Hibernate:** ORM ánh xạ object với dòng trong bảng. JPA là chuẩn, Hibernate là thư viện hiện thực chuẩn đó. CUN chưa có entity nào; entity đầu tiên đến ở M2.

### Quyền trong database

- **Schema và ownership:** schema là "thư mục" chứa bảng. CUN dùng schema `cun`, chủ là `cun_migration`. Chỉ chủ mới sửa hoặc xóa được bảng.
- **DDL và DML:** DDL đổi cấu trúc (`CREATE`, `ALTER`, `DROP`); DML đổi dữ liệu (`INSERT`, `UPDATE`, `DELETE`). Đây chính là đường ranh giữa hai role của CUN.
- **Role và privilege:** `cun_migration` làm DDL, `cun_app` chỉ làm DML được cho phép. Xem [create-roles.sh](../infrastructure/postgres/create-roles.sh).
- **Least privilege:** chỉ cấp đúng quyền cần dùng. Nếu code có lỗ hổng SQL injection, kẻ tấn công cũng chỉ có quyền của `cun_app`: không xóa được bảng, không sửa được audit log.
- **Default privileges:** quyền tự gắn cho bảng tạo **sau này**, và chỉ cho bảng do đúng role đã khai báo tạo ra. CUN mặc định chỉ cho đọc; muốn ghi thì từng migration phải cấp.

### Flyway

- **Versioned migration:** mỗi thay đổi schema là một file SQL có số, chạy đúng một lần theo thứ tự. File đầu tiên: [V1__application_privileges.sql](../backend/src/main/resources/db/migration/V1__application_privileges.sql).
- **Schema history:** bảng `flyway_schema_history` ghi file nào đã chạy kèm checksum. Sửa file cũ thì checksum lệch và ứng dụng không khởi động. Vì vậy phải viết migration mới, giống như không sửa lại commit đã merge.
- **Hibernate `validate`:** so entity với bảng khi khởi động, sai thì dừng. `update` tiện lúc đầu nhưng tự đổi schema mà không ai review, và không bao giờ xóa cột thừa.

### Docker named volume

Container có thể bị xóa bất cứ lúc nào; volume `<project>_db-data` thì ở lại. `down` giữ dữ liệu, `down --volumes` **xóa hết**, nên CUN dùng [script reset có xác nhận](../infrastructure/README.md#empty-the-database).

### Bẫy đã gặp thật

| Bẫy | Bài học |
|---|---|
| Từ PostgreSQL 18, volume phải gắn ở `/var/lib/postgresql` | Đọc tài liệu của đúng phiên bản image, đừng chép cấu hình cũ |
| Thiếu biến mật khẩu, Spring Boot dùng luôn chuỗi `${CUN_DB_APP_PASSWORD}` làm mật khẩu | Kiểm tra cấu hình bắt buộc ngay khi khởi động: [DatabaseConfiguration](../backend/src/main/java/com/cun/ecommerce/config/DatabaseConfiguration.java) |
| Profile `dev` từng nạp cả file `.env`, nên ứng dụng biết luôn mật khẩu superuser dù không dùng | Nạp cả file là nạp mọi thứ trong đó. Tách file theo **người đọc**: `.env` cho Compose, `.env.backend` cho cả hai |
| Script test vẫn báo đạt khi `docker restart` hỏng | Luôn kiểm tra exit code, và chứng minh bằng ID container chứ không chỉ bằng dữ liệu |
| Đổi mật khẩu trong file cấu hình nhưng container vẫn dùng giá trị cũ | Compose không nhận ra secret đổi giá trị; cần `--force-recreate` |

- **Đánh đổi:** phải nhớ cấp quyền ở mỗi migration. Đổi lại, quên thì lỗi hiện ngay khi test, còn cấp thừa quyền thì không ai biết.
- **Phỏng vấn:** "Ứng dụng của em không kết nối bằng superuser. Em tách role chạy migration và role chạy ứng dụng, rồi có test trên PostgreSQL thật chứng minh role ứng dụng không tạo được bảng và không sửa được lịch sử Flyway."

**Có ngay bây giờ:** kết nối, role, quyền, migration đầu tiên. **Chưa có:** entity và repository (M2), transaction và lock (M4), Testcontainers (đã có từ M1-10, [mục 20](#20-kiểm-thử-tự-động-m1-10)).

**Tự kiểm tra:** ở M2, bảng `audit_log` cần câu `GRANT` nào? Vì sao `GRANT ... ON ALL TABLES` trong V1 sẽ không giúp gì cho bảng tạo ở V2?

### Bảo vệ database khi chạy test

Bộ test quyền có câu `DROP SCHEMA cun CASCADE`. Nó phải bị từ chối, và chính việc bị từ chối là điều cần chứng minh. Nhưng nếu quyền bị cấu hình sai thì câu đó **thành công**. Khi thử trên database tạm, chỉ một lệnh `GRANT` sai đã đủ làm mất toàn bộ dữ liệu.

- **Test isolation:** mỗi lần chạy test có môi trường riêng, không đụng tới dữ liệu của người khác hay của lần chạy khác. CUN tạo container, mật khẩu, cổng và volume mới cho mỗi lần rồi xóa đi.
- **Fail-open và fail-closed:** khi không chắc chắn, fail-open cho đi tiếp, fail-closed thì dừng. Thiếu mã, mã sai hay không đọc được mã đều bị từ chối. Cửa thoát hiểm nên fail-open; thứ có thể xóa dữ liệu phải fail-closed.
- **Vì sao tên database và username không đủ?** Database phát triển, database test và production đều tên `cun`, đều có `cun_app`. `localhost` cũng có thể là đường hầm tới máy khác. Biến kiểu `IS_TEST=true` chỉ nói lên ý định của **người chạy**, không nói gì về **database**. Mã ngẫu nhiên nằm trong chính database thì chỉ database vừa tạo mới có.
- **Vì sao kiểm tra trước Flyway?** Spring khởi động theo thứ tự: tạo `DataSource`, tạo `Flyway`, chạy migration, rồi test mới bắt đầu. Kiểm tra trong `@BeforeEach` là quá muộn vì schema đã bị đổi. [TestDatabaseGuard](../backend/src/test/java/com/cun/fixture/TestDatabaseGuard.java) là một `BeanPostProcessor`: Spring đưa cho nó từng bean vừa tạo xong, trước khi bean khác kịp dùng.
- **Vì sao hỏi `DataSource` thay vì đọc cấu hình?** Có nhiều cách đổi địa chỉ: `SPRING_DATASOURCE_URL`, `SPRING_FLYWAY_URL`, hay thiết lập riêng của Hikari. Đọc từng cách thì sẽ có lúc sót. Hỏi object cuối cùng thì luôn biết nó thật sự nối tới đâu. Test cũng phải theo quy tắc này: từng có test tự nối bằng `spring.datasource.url`, và khi Hikari dùng địa chỉ khác thì test ghi nhầm sang database chưa được xác minh.
- **Khi quyền bị sai:** guard không dựa vào quyền của `cun_app`. Dù `cun_app` lỡ có quyền xóa, test vẫn không bao giờ chạm tới database không có mã. Đây là *defense in depth*: hai lớp độc lập, một lớp hỏng thì còn lớp kia.
- **Đánh đổi:** test phải lấy địa chỉ từ `TestDatabase`. Từ M1-10, `mvnw verify` tự tạo database có dấu, không cần script nữa.

**Tự kiểm tra:** vì sao mã phải được ghi qua `docker compose exec` vào container, thay vì qua `localhost:<cổng>`?

## 17. Lỗi, request ID và log (M1-05)

Phần này đi theo code thật trong [common/](../backend/src/main/java/com/cun/ecommerce/common/) và [config/](../backend/src/main/java/com/cun/ecommerce/config/).

### Đường đi của một request

```mermaid
flowchart TB
    client([Client]) --> tomcat[Tomcat]
    tomcat --> rid[RequestIdFilter<br/>gắn ID, đo thời gian]
    rid --> sec[Spring Security filter chain]
    sec -->|bị chặn: 401, 403| sph[SecurityProblemHandler]
    sec -->|được phép| ds[DispatcherServlet]
    ds --> ctl[Controller]
    ctl -->|exception| adv[GlobalExceptionHandler]
    ds -->|sai method, sai kiểu, JSON hỏng| adv
    sec -->|URL đáng ngờ: 400| err[ProblemErrorController<br/>ở /error]
    rid -->|exception trong filter: 500| err
    sph --> pro[Problems<br/>một nơi tạo body]
    adv --> pro
    err --> pro
```

Ba cửa ra nhưng chỉ một nơi tạo body, nên client luôn nhận cùng một định dạng.

### Các lớp xử lý

**1. Servlet Filter**
- **Là gì:** đoạn code bọc quanh mọi request, chạy trước và sau phần còn lại.
- **Trong CUN:** [RequestIdFilter](../backend/src/main/java/com/cun/ecommerce/common/RequestIdFilter.java) là filter ngoài cùng (`HIGHEST_PRECEDENCE`), nên request bị Security chặn cũng có ID.
- **Lỗi hay gặp:** quên rằng filter chạy lại khi có error dispatch hoặc async dispatch, dẫn tới log hai lần hoặc mất ID.
- **Phỏng vấn:** "Filter thuộc servlet container, chạy trước Spring MVC. Em dùng nó cho việc áp dụng với mọi request."

**2. Spring Security filter chain**
- **Là gì:** một filter lớn chứa nhiều filter nhỏ: CSRF, xác thực, phân quyền.
- **Trong CUN:** [SecurityConfiguration](../backend/src/main/java/com/cun/ecommerce/config/SecurityConfiguration.java). Thứ tự là CSRF rồi mới tới phân quyền, nên `POST` thiếu token nhận 403 chứ không phải 401.
- **Lỗi hay gặp:** mở `permitAll()` cho một endpoint chỉ để test. CUN cho test một chain riêng ở [ErrorEndpoints](../backend/src/test/java/com/cun/fixture/ErrorEndpoints.java).
- **Phỏng vấn:** "Request bị chặn ở đây không bao giờ tới controller."

**3. DispatcherServlet**
- **Là gì:** cửa vào của Spring MVC. Nó tìm controller, chuyển JSON thành object, gọi method, rồi chuyển kết quả thành JSON.
- **Trong CUN:** lỗi 405, 406, 415 và JSON hỏng sinh ra ở đây, trước khi code trong controller chạy.
- **Lỗi hay gặp:** tưởng rằng mọi lỗi đều đến từ code trong controller.
- **Phỏng vấn:** "Đây là front controller: một servlet nhận tất cả rồi phân việc."

**4. ControllerAdvice**
- **Là gì:** nơi tập trung xử lý exception của mọi controller.
- **Trong CUN:** [GlobalExceptionHandler](../backend/src/main/java/com/cun/ecommerce/common/GlobalExceptionHandler.java) kế thừa `ResponseEntityExceptionHandler`. Lớp cha biết sẵn status và header của từng exception; CUN chỉ thay body.
- **Lỗi hay gặp:** bắt `Exception` rồi trả `error.getMessage()`. Message có thể chứa câu SQL.
- **Phỏng vấn:** "Controller chỉ ném lỗi. Một nơi dịch lỗi sang HTTP, nên định dạng không lệch nhau."

**5. Vì sao ControllerAdvice không bắt được mọi lỗi Security?**
- **Lý do:** advice nằm **bên trong** DispatcherServlet, còn Security chạy **trước** đó. Lỗi ở filter chưa bao giờ đi vào vùng của advice.
- **Chiều ngược lại cũng có bẫy:** `AccessDeniedException` ném từ controller (ví dụ `@PreAuthorize` ở M2) sẽ bị handler `Exception` biến thành 500. Vì vậy `leaveToSpringSecurity` ném lại để Security quyết định 401 hay 403.
- **Phỏng vấn:** "Em có test cho cả hai chiều: lỗi trong filter và lỗi phân quyền trong controller."

**6. AuthenticationEntryPoint và AccessDeniedHandler**
- **Là gì:** entry point trả lời khi **chưa biết bạn là ai** (401); denied handler trả lời khi **biết rồi nhưng không cho** (403), và cả khi CSRF sai.
- **Trong CUN:** [SecurityProblemHandler](../backend/src/main/java/com/cun/ecommerce/config/SecurityProblemHandler.java) làm cả hai. CSRF có mã riêng, vì frontend có thể lấy token mới rồi thử lại; thiếu quyền thì thử lại vô ích.
- **Lỗi hay gặp:** gửi lý do từ chối cho client, giúp kẻ tấn công dò đường.

### Nội dung của lỗi

**7. Chọn status nào?**

| Mã | Nghĩa | Ví dụ |
|---|---|---|
| 400 | Request sai | Số lượng là 0, JSON thiếu dấu ngoặc |
| 401 | Chưa đăng nhập | Session hết hạn |
| 403 | Không được phép | Khách gọi API của admin |
| 404 | Không có, **hoặc** của người khác | Xem đơn hàng của người khác |
| 405 | Địa chỉ đúng, method sai | `POST` vào địa chỉ chỉ có `GET` |
| 409 | Request đúng nhưng xung đột trạng thái | Hết hàng lúc thanh toán |
| 415 | Sai định dạng body | Gửi XML |
| 500 | Lỗi của server | Bug |

- **Lỗi hay gặp:** trả 200 kèm `"success": false`. Cache, proxy và công cụ giám sát đều hiểu là thành công.
- **Phỏng vấn:** "4xx là client phải sửa, 5xx là chúng ta phải sửa. Vì vậy em chỉ ghi stack trace cho 5xx."

**8. RFC 9457**
- **Là gì:** chuẩn định dạng lỗi cho HTTP API, kiểu `application/problem+json`. Spring có sẵn `ProblemDetail`.
- **Trong CUN:** [Problems](../backend/src/main/java/com/cun/ecommerce/common/Problems.java) thêm `code` và `requestId`.
- **Lỗi hay gặp:** để `instance` chứa query string, trong đó có thể có token.

**9. Exception và error code**
- **Khác nhau:** exception là chuyện nội bộ của Java, đổi tên lúc nào cũng được. Code như `VALIDATION_FAILED` là lời hứa với client, không được đổi.
- **Trong CUN:** [ErrorCode](../backend/src/main/java/com/cun/ecommerce/common/ErrorCode.java) chỉ có lỗi kỹ thuật chung. `OUT_OF_STOCK` sẽ đến cùng module của nó.
- **Lỗi hay gặp:** frontend so sánh câu chữ `detail`; sửa một lỗi chính tả là hỏng giao diện.

**10. Bean Validation**
- **Là gì:** khai báo quy tắc bằng annotation (`@NotBlank`, `@Min`); `@Valid` yêu cầu Spring kiểm tra.
- **Trong CUN:** mọi lỗi được trả cùng lúc, sắp theo tên field. [FieldViolation](../backend/src/main/java/com/cun/ecommerce/common/FieldViolation.java) không trả lại giá trị sai, vì giá trị đó có thể là mật khẩu.
- **Lỗi hay gặp:** quên `@Valid` thì annotation không có tác dụng gì và cũng không báo lỗi. Validation cũng không thay được constraint trong database.

### Log

**11. MDC và vì sao phải dọn**
- **Là gì:** một "ngăn chứa" gắn với thread. Đặt request ID vào đó thì mọi dòng log của thread tự có ID.
- **Bẫy:** Tomcat dùng lại thread. Không dọn thì request sau mang ID của request trước, và log nói dối. `try (MDC.putCloseable(...))` dọn cả khi có exception.
- **Giới hạn:** thread do bạn tự tạo không có ID này.
- **Phân biệt:** *request ID* cho một request vào một hệ thống; *correlation ID* cho một việc gồm nhiều request; *trace ID* cho một request đi qua nhiều service, kèm thời gian từng chặng. CUN là monolith nên request ID là đủ.
- **Phỏng vấn:** "Client được gửi ID, nhưng em giới hạn ký tự và độ dài. Nếu nhận cả ký tự xuống dòng thì có thể giả mạo dòng log."

**12. Structured log và console log**
- **Khác nhau:** log chữ để người đọc; log JSON để máy tìm, ví dụ `status >= 500`. Stack trace nhiều dòng vẫn nằm gọn trong một object.
- **Trong CUN:** mặc định là JSON, profile `dev` là chữ. Chọn JSON làm mặc định để khi deploy quên cấu hình thì vẫn đúng.
- **Lỗi hay gặp:** nối chuỗi giá trị vào câu log rồi sau này phải tách ra bằng regex.

**13. Logs, metrics, traces**
- **Logs:** chuyện gì đã xảy ra với request này. **Metrics:** bao nhiêu request lỗi trong 5 phút qua. **Traces:** request chậm ở chặng nào.
- **Trong CUN:** đã có logs. Chưa có metrics và traces.

**14. Vì sao không log mật khẩu, không gửi stack trace?** (xem thêm phần *Log exception an toàn* ở dưới)
- **Log** được sao chép tới nhiều nơi, giữ lâu và nhiều người đọc được. Mật khẩu vào log coi như đã lộ.
- **Stack trace** cho kẻ tấn công biết thư viện, phiên bản và cấu trúc code. Client chỉ cần `requestId`; người vận hành dùng nó để tìm chi tiết.

### Test

**15. Test lỗi mà không tự lừa mình**

| Bẫy đã gặp thật | Bài học |
|---|---|
| Mọi test đều xanh, nhưng khi chạy thật Tomcat vẫn ghi `?token=...` vào log với URL chứa ký tự lạ | Chạy thật và gửi request xấu. HTTP client trong test lịch sự quá, không chịu gửi những request đó |
| `?q=%FF` là lỗi của client nhưng trả 500 | Handler cho `Exception` che giấu việc phân loại sai |
| Test log JSON đạt khi chạy một mình, hỏng khi chạy cùng test khác | Log chỉ được cấu hình một lần cho mỗi tiến trình |
| Chain giả trong test tạo session, chain thật thì không | Đồ giả phải giống thật ở điểm đang kiểm tra |

- **So sánh cả body**, không chỉ `code`. Nếu ai đó thêm field `trace`, chỉ cách này phát hiện được.
- **Cố ý phá code:** bỏ dọn MDC, trả `error.getMessage()`, tắt CSRF. Test nào vẫn xanh thì test đó chưa kiểm tra gì.

- **Đánh đổi:** mỗi request có một dòng log, tốn chỗ hơn nhưng luôn trả lời được "request này có tới server không?".

### Log exception an toàn (M1-05.1)

Bản đầu của M1-05 trả response sạch, nhưng `log.error("Request failed", error)` vẫn ghi nguyên câu SQL kèm token vào log. Review đã phát hiện điều này.

**Response an toàn khác log an toàn thế nào?**
- Response đi tới **một** client không đáng tin. Log đi tới **nhiều** nơi: file, hệ thống tìm kiếm, bản sao lưu, màn hình của nhiều người, và được giữ lâu.
- Hai đường này độc lập. Che ở response không che gì ở log, nên phải test riêng từng đường.

**Vì sao message có thể chứa secret?**
- Message do người viết code hoặc thư viện ghép từ dữ liệu lúc chạy. PostgreSQL viết `Key (email)=(an@example.com) already exists`; thư viện JSON trích đoạn body bị lỗi.
- Không có cách nào nhìn một chuỗi mà biết chắc nó có nhạy cảm hay không. Vì vậy CUN bỏ hẳn message, không dùng regex để tìm và che. Regex chỉ bắt được dạng mà ai đó đã nghĩ tới.

**Bên trong một `Throwable`**

| Phần | Là gì | Đến từ | Ghi log? |
|---|---|---|---|
| Class | Loại lỗi | Code | Có |
| Stack frames | Class, method, số dòng đã đi qua | Code | Có |
| Message | Câu mô tả | **Dữ liệu lúc chạy** | Không |
| Cause | Lỗi gốc, cũng là một `Throwable` đầy đủ | — | Chép lại theo cùng quy tắc |
| Suppressed | Lỗi phụ, ví dụ khi đóng tài nguyên trong `try-with-resources` | — | Chép lại theo cùng quy tắc |

Đây là một **cây**: che message ở gốc mà quên cause thì vẫn lộ. [LoggableException](../backend/src/main/java/com/cun/ecommerce/common/LoggableException.java) đi hết cây đó.

**Cân bằng với việc tìm lỗi**
- Giữ mọi thứ đến từ code: loại lỗi, dòng code, chuỗi nguyên nhân. Thêm SQLState, vì `23505` cho biết là trùng dữ liệu mà không nói dữ liệu nào.
- Mất: giá trị cụ thể đã gây lỗi. Dùng request ID để biết request nào, rồi tái hiện bằng test.

**Vì sao Gitleaks không thay được test này?**
- Gitleaks đọc **file trong Git**. Token của khách chỉ tồn tại lúc chương trình chạy và chưa bao giờ nằm trong Git.
- Test đặt một secret giả vào exception, chạy ứng dụng thật, rồi tìm nó trong log.

**Bài học từ chính test cũ:** test đã thấy secret trong log, và tôi thêm một ngoại lệ cho nó thay vì sửa. Ngoại lệ trong một test bảo mật thường chính là chỗ có lỗi.

**Còn những đường khác:** Spring và Tomcat cũng tự ghi exception mà chúng nhận được, ví dụ khi response đã gửi dở. Sửa hai câu `log.error` là chưa đủ; phải thử từng đường rồi đọc log.

- **Phỏng vấn:** "Em không cố lọc secret khỏi message, em không ghi message. Em chỉ giữ phần đến từ code. Em cũng biết giới hạn: thư viện vẫn có thể tự ghi log, nên cơ chế này không bảo vệ được tất cả."

**Tự kiểm tra:** nếu ai đó viết `log.warn("Login failed for {}", email)` trong một service, cơ chế này có che được không? Vì sao?

### Khi lỗi xảy ra lúc response đã gửi một phần

HTTP gửi theo thứ tự: status, header, rồi body. Tomcat giữ body trong bộ đệm khoảng 8 KB. Khi bộ đệm đầy hoặc code gọi flush, phần đầu được gửi đi: response đã **committed**.

| Lỗi xảy ra | Server còn làm được gì |
|---|---|
| Trước khi committed | Xoá bộ đệm, trả 500 với Problem Details |
| Sau khi committed | Status 200 đã đi rồi, không sửa được. Chỉ còn cách **đóng kết nối** |

**Vì sao đóng kết nối là một tín hiệu?** Khi chưa biết độ dài, server gửi body thành từng đoạn (chunked) và kết thúc bằng một đoạn rỗng `0`. Thiếu đoạn này, client biết dữ liệu chưa đủ và báo lỗi. Bản trước của CUN bắt lỗi xong rồi để Tomcat kết thúc bình thường, nên đoạn `0` vẫn được gửi: client nhận một nửa dữ liệu mà tưởng là đủ.

**Cách làm:** `GlobalExceptionHandler` ghi log rồi đánh dấu request. `RequestIdFilter` thấy dấu đó khi request đi ra và ném `CloseNowException`, tín hiệu để Tomcat đóng kết nối. Lỗi trong filter dùng chung đường này.

**Bài học từ test:** test cũ chỉ kiểm tra body bằng `"part"`, tức là nó **xác nhận lỗi** như hành vi đúng. Hãy hỏi "client hiểu điều gì?", không chỉ "body chứa gì?".

- **Phỏng vấn:** "Sau khi response committed, em không đổi được status. Em ghi log và đóng kết nối, để client không nhầm dữ liệu dở dang với kết quả hoàn chỉnh."

**Tự kiểm tra:** vì sao một API trả danh sách có phân trang ít gặp trường hợp này hơn API xuất toàn bộ dữ liệu?

### Câu hỏi cuối mục

**Tự kiểm tra:** ở M2, đăng nhập sai mật khẩu nên trả mã nào, và `detail` không được tiết lộ điều gì? Nếu dùng `@Async` để gửi email, dòng log của nó có request ID không, vì sao?

## 18. Ranh giới module và architecture test (M1-06)

Mục 2 giải thích vì sao CUN chọn Modular Monolith. Mục này nói về cách **giữ** các ranh giới đó.

> Các module nghiệp vụ trong ví dụ mới chỉ có trong thiết kế. Code thật hiện có `common` và `config`; các class `CatalogApi`, `CartService`... là ví dụ trong test.

### 18.1 Modular Monolith là gì?

- **Là gì:** Một ứng dụng, deploy một lần, bên trong chia module có ranh giới được kiểm tra.
- **Ở CUN:** thiết kế có 9 module nghiệp vụ và 2 module kỹ thuật. Code hiện mới có `common` và `config`.
- **Lỗi thường gặp:** Chia package rồi gọi đó là module, dù không gì ngăn gọi xuyên qua nhau.
- **Xem:** [ARCHITECTURE §3](ARCHITECTURE.md#3-backend-modules)
- **Phỏng vấn:** "Một lần deploy, một database, nhưng mỗi module chỉ lộ một API nhỏ và build sẽ đỏ nếu ai vượt ranh giới."

### 18.2 Khác Traditional Monolith thế nào?

- **Là gì:** Traditional Monolith cũng deploy một lần, nhưng mọi class gọi được mọi class.
- **Ở CUN:** nếu `cart` gọi thẳng repository của `catalog`, build thất bại. Ở monolith truyền thống, nó chạy bình thường.
- **Lỗi thường gặp:** Nghĩ rằng monolith luôn là code rối. Vấn đề là thiếu ranh giới, không phải deploy chung.
- **Xem:** fixture [internalaccess](../backend/src/test/java/com/cun/fixture/modules/internalaccess)
- **Phỏng vấn:** "Khác biệt không ở cách deploy mà ở việc ranh giới có được cưỡng chế hay không."

### 18.3 Khác Microservices thế nào?

- **Là gì:** Microservices tách thành nhiều tiến trình, thường mỗi service một database, gọi nhau qua mạng.
- **Ở CUN:** checkout (M5) ghi order, tồn kho và payment trong **một** transaction. Với microservices, việc này cần saga và bù trừ.
- **Lỗi thường gặp:** Chọn microservices để "code sạch hơn". Ranh giới xấu qua mạng còn khó sửa hơn.
- **Xem:** [ADR-0002](adr/0002-modular-monolith.md), [ARCHITECTURE §8](ARCHITECTURE.md#8-when-to-change-direction)
- **Phỏng vấn:** "Microservices mua khả năng scale và deploy riêng, trả bằng mạng, vận hành và nhất quán dữ liệu. CUN chưa cần thứ đó."

### 18.4 Package-by-layer và package-by-feature

- **Là gì:** By-layer gom theo loại kỹ thuật (`controller`, `service`); by-feature gom theo nghiệp vụ (`catalog`, `order`).
- **Ở CUN:** CUN chia theo nghiệp vụ trước, rồi mới chia tầng **bên trong** `internal`.
- **Lỗi thường gặp:** By-layer buộc mọi class phải `public`, nên không giấu được gì.
- **Xem:** [Inside a module](ARCHITECTURE.md#inside-a-module)
- **Phỏng vấn:** "Sửa một tính năng thì em sửa trong một package, không đi qua bốn package."

### 18.5 Module boundary

- **Là gì:** Đường phân chia: bên ngoài được dùng gì, bên trong giữ kín gì.
- **Ở CUN:** package gốc của module là phần công khai, mọi package con là phần kín.
- **Lỗi thường gặp:** Tưởng chỉ package tên `internal` mới kín. Modulith coi **mọi** package con là kín; tên `internal` là để người đọc hiểu.
- **Xem:** [ModuleArchitectureTests](../backend/src/test/java/com/cun/ecommerce/ModuleArchitectureTests.java)
- **Phỏng vấn:** "Ranh giới tốt cho phép em thay bên trong mà module khác không cần biết."

### 18.6 Encapsulation

- **Là gì:** Giấu chi tiết để bất biến chỉ được thay đổi ở một chỗ.
- **Ở CUN:** chỉ `inventory` được đổi tồn kho, bằng thao tác atomic của nó (M4).
- **Lỗi thường gặp:** Có getter và setter cho mọi field rồi coi là đã đóng gói.
- **Xem:** [Communication rules](ARCHITECTURE.md#communication-rules)
- **Phỏng vấn:** "Encapsulation ở mức class bảo vệ field; ở mức module bảo vệ entity, repository và bảng."

### 18.7 Public API và internal implementation

- **Là gì:** API là lời hứa với module khác; internal là cách thực hiện.
- **Ở CUN:** `CatalogApi` sẽ trả `ProductSnapshot` (record), không trả entity `Product`.
- **Lỗi thường gặp:** Để API trả về entity. Bên gọi có thể sửa entity trong transaction và Hibernate lưu luôn thay đổi đó.
- **Xem:** fixture [leakingapi](../backend/src/test/java/com/cun/fixture/modules/leakingapi)
- **Phỏng vấn:** "API của em chỉ có interface, record và event. Entity không ra khỏi module."

### 18.8 Dependency direction

- **Là gì:** Mũi tên từ bên dùng tới bên được dùng. Bên được dùng không biết ai dùng mình.
- **Ở CUN:** `order` → `payment`. Khi trả tiền xong, `payment` phát event chứ không gọi `order`.
- **Lỗi thường gặp:** Thêm một lời gọi ngược "cho nhanh".
- **Xem:** fixture [forbidden](../backend/src/test/java/com/cun/fixture/modules/forbidden)
- **Phỏng vấn:** "Phần ít thay đổi và dùng chung nằm dưới. Khi bên dưới cần báo lên trên, em dùng event."

### 18.9 Circular dependency

- **Là gì:** A cần B và B cần A, trực tiếp hoặc qua module khác.
- **Ở CUN:** lọc "còn hàng" sẽ khiến `catalog` gọi `inventory`, trong khi `inventory` đã dùng `catalog`. Vì vậy MVP không có bộ lọc này.
- **Lỗi thường gặp:** Chữa bằng `@Lazy`. Ứng dụng khởi động được nhưng thiết kế vẫn vòng.
- **Xem:** fixture [cycle](../backend/src/test/java/com/cun/fixture/modules/cycle)
- **Phỏng vấn:** "Có vòng thì hai module thực chất là một: không hiểu, test hay tách riêng được."

### 18.10 Coupling và cohesion

- **Là gì:** Coupling: mức phụ thuộc giữa các module. Cohesion: mức liên quan của những thứ trong một module.
- **Ở CUN:** đăng nhập và tài khoản cùng nằm trong `identity` vì chúng thay đổi cùng nhau.
- **Lỗi thường gặp:** Giảm coupling bằng cách gộp tất cả vào một module, khiến cohesion thấp.
- **Xem:** [ARCHITECTURE §3](ARCHITECTURE.md#3-backend-modules)
- **Phỏng vấn:** "Em gom thứ thay đổi cùng nhau và tách thứ thay đổi vì lý do khác nhau."

### 18.11 Bounded Context

- **Là gì:** Phạm vi mà một từ có đúng một nghĩa (Domain-Driven Design).
- **Ở CUN:** "sản phẩm" ở `catalog` là nội dung đang bán; ở `order` là bản chụp tên và giá lúc mua.
- **Lỗi thường gặp:** Dùng một class `Product` cho mọi nơi, hoặc cho rằng mỗi module luôn đúng bằng một bounded context.
- **Xem:** [DATABASE_DESIGN](DATABASE_DESIGN.md)
- **Phỏng vấn:** "Đơn hàng giữ snapshot, vì sản phẩm trong đơn không phải là sản phẩm đang bán."

### 18.12 Shared kernel và `common`

- **Là gì:** Phần nhỏ mà mọi module cùng dùng và cùng chịu ảnh hưởng khi nó đổi.
- **Ở CUN:** `common` có lỗi chuẩn và request ID. Nó không phụ thuộc module nào.
- **Lỗi thường gặp:** Đưa `OrderDto` hay `PriceCalculator` vào `common` vì "hai nơi cùng cần". Mọi module dính nhau qua đó.
- **Xem:** [Conventions](ARCHITECTURE.md#conventions)
- **Phỏng vấn:** "Chỉ vào common khi ít nhất hai module cần **và** nó không có nghĩa nghiệp vụ."

### 18.13 Spring Modulith phát hiện module thế nào?

- **Là gì:** Mỗi package ngay dưới package của `CunApplication` là một module. Nó đọc file `.class` bằng ArchUnit, không chạy ứng dụng.
- **Ở CUN:** thấy `common` và `config`. Class nằm cạnh `CunApplication` không thuộc module nào, nên có test riêng cấm việc đó.
- **Lỗi thường gặp:** Tạo package mới mà không biết mình vừa tạo module mới. CUN từ chối module không có trong bảng.
- **Xem:** [ModuleRules](../backend/src/test/java/com/cun/ecommerce/ModuleRules.java)
- **Phỏng vấn:** "Quy ước là package cấp một. Modulith kiểm tra vòng và internal; bảng phụ thuộc cho phép em tự kiểm tra thêm."

### 18.14 Architecture testing là gì?

- **Là gì:** Test cấu trúc code thay vì kết quả tính toán.
- **Ở CUN:** `mvnw verify` đọc bảng trong ARCHITECTURE.md rồi so với code thật.
- **Lỗi thường gặp:** Chỉ thấy test xanh rồi tin. Test không tìm thấy module nào cũng xanh; vì thế có fixture sai cho từng luật.
- **Xem:** [ModuleArchitectureTests](../backend/src/test/java/com/cun/ecommerce/ModuleArchitectureTests.java)
- **Phỏng vấn:** "Tài liệu kiến trúc sẽ lỗi thời; test kiến trúc thì làm build đỏ."

### 18.15 Khác unit test và integration test thế nào?

- **Là gì:** Unit test hỏi "tính đúng không", integration test hỏi "các phần chạy cùng nhau đúng không", architecture test hỏi "ai được biết ai".
- **Ở CUN:** architecture test không khởi động Spring hay PostgreSQL; test migration thì cần PostgreSQL thật.
- **Lỗi thường gặp:** Dùng loại này thay loại kia. Kiến trúc đúng vẫn có thể tính sai tiền.
- **Xem:** [TESTING_STRATEGY](TESTING_STRATEGY.md#1-levels)
- **Phỏng vấn:** "Ba loại trả lời ba câu hỏi khác nhau, nên em cần cả ba."

### 18.16 Vì sao Java `public` không phải public API của module?

- **Là gì:** `public` nghĩa là mọi package nhìn thấy. Java không có khái niệm "chỉ các package trong module này" nếu không dùng Java modules.
- **Ở CUN:** class trong `internal.persistence` phải `public` để `internal.application` dùng được, nhưng vẫn kín với module khác.
- **Lỗi thường gặp:** Thấy IDE cho import nên nghĩ là được phép.
- **Xem:** `ProductRepository` trong fixture [valid](../backend/src/test/java/com/cun/fixture/modules/valid)
- **Phỏng vấn:** "Compiler kiểm tra public; build kiểm tra ranh giới module. Hai luật khác nhau."

### 18.17 Giới hạn với database

- **Là gì:** Modulith chỉ đọc class. Nó không hiểu SQL, reflection hay hằng số đã được compiler chép sang.
- **Ở CUN:** mọi module dùng chung user `cun_app`, nên một câu SQL trong `order` vẫn đọc được bảng của `catalog`.
- **Lỗi thường gặp:** Tuyên bố "module đã cô lập hoàn toàn".
- **Xem:** [Checked by the build](ARCHITECTURE.md#checked-by-the-build)
- **Phỏng vấn:** "Em đã thử và biết nó không thấy SQL. Phần đó dựa vào quy ước và review; nếu cần mạnh hơn thì tách schema và quyền."

### 18.18 Khi nào tách thành Microservices?

- **Là gì:** Khi có bằng chứng: cần scale riêng, deploy riêng, hoặc một team riêng sở hữu.
- **Ở CUN:** ứng viên là xử lý ảnh hoặc tìm kiếm, không phải `order`, `inventory` và `payment` vì chúng cần chung transaction.
- **Lỗi thường gặp:** Tách vì "sau này sẽ lớn". Ranh giới module sạch đã giữ sẵn lựa chọn đó.
- **Xem:** [ARCHITECTURE §8](ARCHITECTURE.md#8-when-to-change-direction)
- **Phỏng vấn:** "Em tách một module, không tách cả hệ thống, và chỉ khi có số đo."

### 18.19 Gọi trực tiếp và application event

- **Là gì:** Gọi trực tiếp khi cần câu trả lời. Event khi bên dưới báo cho bên trên mà không biết ai nghe.
- **Ở CUN:** theo thiết kế, `order` gọi `inventory` để giữ hàng; `payment` phát `PaymentSucceeded` và `order` nghe. Chưa phần nào có code.
- **Lỗi thường gặp:** Tưởng event luôn bất đồng bộ. Event của Spring mặc định chạy **ngay, cùng thread và cùng transaction**.
- **Xem:** [Communication rules](ARCHITECTURE.md#communication-rules)
- **Phỏng vấn:** "Event đảo chiều phụ thuộc. Nó không tự làm hệ thống bất đồng bộ."

### 18.20 Vì sao chưa cần message broker hay distributed transaction?

- **Là gì:** Broker (Kafka, RabbitMQ) chuyển tin giữa các tiến trình; distributed transaction giữ nhất quán giữa nhiều database.
- **Ở CUN:** chỉ có một tiến trình và một database, nên một transaction PostgreSQL là đủ.
- **Lỗi thường gặp:** Thêm Kafka để "chuẩn bị cho tương lai", rồi phải xử lý tin trùng, tin mất và thứ tự tin.
- **Xem:** [TECH_STACK](TECH_STACK.md#optional-technologies-not-included)
- **Phỏng vấn:** "Em thêm hạ tầng khi có vấn đề mà nó giải quyết. VNPay là hệ thống ngoài, và em xử lý bằng idempotency, không bằng distributed transaction."

### Bài học từ lần làm này

- Modulith một mình **chấp nhận** việc `payment` gọi `OrderApi`: không có vòng, không chạm `internal`. Nó không biết thiết kế của CUN. Vì vậy test đọc thêm bảng trong ARCHITECTURE.md.
- Modulith cũng chấp nhận một API trả về entity nếu bên gọi chỉ chuyển tiếp object đó. Điều này chỉ lộ ra khi thử phá luật, không phải khi đọc tài liệu.

**Tự kiểm tra:** ở M2, `identity` cần ghi audit. Class nào của `audit` được đặt ở package gốc, class nào trong `internal`? Nếu `audit` muốn biết tên người dùng từ `identity`, điều gì xảy ra, và bạn sẽ sửa thế nào?

## 19. Nền tảng React (M1-07)

Mục này dùng code thật trong [frontend/](../frontend/README.md). Chỗ nào ghi "sau này" là phần **chưa có code**.

> Đường đi của trang `/status`: `main.tsx` → `App.tsx` (providers) → `router.tsx` → `StatusPage` → `useQuery(healthQuery)` → `getJson` → Vite proxy → Spring Boot.

### 19.1 React SPA là gì?

- **Là gì:** Server chỉ gửi một file HTML gần như rỗng và JavaScript. JavaScript tự vẽ và đổi trang trong trình duyệt.
- **Ở CUN:** `index.html` chỉ có `<div id="root">`; React vẽ phần còn lại.
- **Lỗi thường gặp:** Quên rằng tải lại `/status` là hỏi **server** đường dẫn đó. Server phải trả `index.html` cho đường dẫn lạ, nếu không sẽ là 404.
- **Xem:** [main.tsx](../frontend/src/main.tsx)
- **Phỏng vấn:** "SPA chuyển trang không tải lại, đổi lại lần tải đầu nặng hơn và SEO khó hơn."

### 19.2 Khác Next.js thế nào?

- **Là gì:** Next.js là framework có server Node.js, có thể vẽ HTML sẵn trên server. React SPA build ra file tĩnh.
- **Ở CUN:** Spring Boot đã là backend. Thêm server Node.js nghĩa là thêm một hệ thống phải vận hành.
- **Lỗi thường gặp:** Nói "Next.js tốt hơn" mà không nói tốt hơn cho việc gì.
- **Xem:** [ADR-0003](adr/0003-separate-frontend.md)
- **Phỏng vấn:** "Next.js hợp khi SEO là sống còn. Em chọn SPA vì trọng tâm là backend Java, và em biết cái giá là SEO."

### 19.3 Vite hoạt động như thế nào?

- **Là gì:** Khi dev, trình duyệt xin file nào thì Vite biên dịch file đó. Khi build, Vite gộp và nén tất cả.
- **Ở CUN:** `npm run dev` ở cổng 5173; `npm run build` tạo `dist/`.
- **Lỗi thường gặp:** Tưởng Vite kiểm tra kiểu. Nó chỉ **xoá** kiểu TypeScript, nên script `build` chạy `tsc` trước.
- **Xem:** [package.json](../frontend/package.json)
- **Phỏng vấn:** "Vite nhanh khi dev vì không gộp cả dự án trước. Kiểm tra kiểu là việc riêng của `tsc`."

### 19.4 TypeScript strict mode

- **Là gì:** Nhóm kiểm tra chặt, quan trọng nhất là buộc xử lý `null` và `undefined`.
- **Ở CUN:** bật thêm `noUncheckedIndexedAccess`: `list[0]` có thể là `undefined`.
- **Lỗi thường gặp:** Viết `body as Health` với dữ liệu từ mạng. `as` không kiểm tra gì khi chạy. CUN nhận `unknown` rồi kiểm tra bằng `parseHealth`.
- **Xem:** [tsconfig.json](../frontend/tsconfig.json), [health.ts](../frontend/src/features/status/api/health.ts)
- **Phỏng vấn:** "Kiểu biến mất khi chạy, nên dữ liệu từ ngoài phải được kiểm tra thật."

### 19.5 Component composition

- **Là gì:** Ghép component nhỏ thành component lớn, thay vì kế thừa.
- **Ở CUN:** `PageLayout` nhận `children`, nên trang trạng thái, trang 404 và trang lỗi dùng chung một khung.
- **Lỗi thường gặp:** Một component có 20 props bật tắt mọi thứ.
- **Xem:** [PageLayout.tsx](../frontend/src/app/layouts/PageLayout.tsx)
- **Phỏng vấn:** "Em truyền nội dung qua `children` thay vì thêm một prop cho mỗi biến thể."

### 19.6 Props và state

- **Là gì:** Props do cha truyền vào và chỉ đọc. State do component tự giữ; đổi state thì React vẽ lại.
- **Ở CUN:** `StatusMessage` chỉ có props. Kết quả kiểm tra nằm trong TanStack Query.
- **Lỗi thường gặp:** Chép dữ liệu tính được vào state. `StatusPage` tính `message` ngay khi vẽ, nên không bao giờ lệch.
- **Xem:** [StatusPage.tsx](../frontend/src/features/status/pages/StatusPage.tsx)
- **Phỏng vấn:** "Cái gì tính được từ props hay state khác thì em không lưu thành state."

### 19.7 React hooks

- **Là gì:** Hàm `use...` cho component dùng khả năng của React. Phải gọi ở đầu component, cùng thứ tự mỗi lần vẽ.
- **Ở CUN:** mới dùng `useQuery`. ESLint kiểm tra luật của hooks.
- **Lỗi thường gặp:** Gọi hook trong `if`; dùng `useEffect` để tải dữ liệu rồi tự xử lý huỷ, lỗi và thứ tự trả lời.
- **Xem:** [eslint.config.js](../frontend/eslint.config.js)
- **Phỏng vấn:** "React nhớ hook theo thứ tự gọi, nên không được gọi có điều kiện. `useEffect` là để đồng bộ với bên ngoài React."

### 19.8 Application providers

- **Là gì:** Component bọc ngoài, cung cấp một thứ dùng chung cho mọi component bên trong qua Context.
- **Ở CUN:** `QueryClientProvider` cung cấp cache, `RouterProvider` cung cấp địa chỉ hiện tại.
- **Lỗi thường gặp:** Tạo `new QueryClient()` bên trong component: mỗi lần vẽ lại sẽ mất cache.
- **Xem:** [App.tsx](../frontend/src/app/App.tsx)
- **Phỏng vấn:** "Provider dành cho thứ cả ứng dụng cần, không phải để tránh truyền props hai cấp."

### 19.9 Client state và server state

- **Là gì:** Client state do trình duyệt sở hữu (menu đang mở). Server state là **bản sao** của dữ liệu ở server và có thể đã cũ.
- **Ở CUN:** tình trạng backend là server state. Sau này giỏ hàng cũng vậy, vì server giữ bản thật. Bộ lọc sẽ nằm trên URL.
- **Chọn gì:** một component cần thì `useState`; muốn chia sẻ link thì URL; dữ liệu server thì TanStack Query. Redux hay Zustand chỉ đáng thêm khi nhiều vùng xa nhau cùng **sửa** một client state phức tạp. CUN chưa có trường hợp đó.
- **Lỗi thường gặp:** Chép dữ liệu server vào store toàn cục rồi phải tự đồng bộ.
- **Xem:** [ARCHITECTURE §6](ARCHITECTURE.md#6-frontend)
- **Phỏng vấn:** "Phần lớn thứ người ta để trong Redux là server state, và nó cần cache chứ không cần store."

### 19.10 TanStack Query

- **Là gì:** Thư viện giữ server state: cache theo key, gộp request trùng, tải lại, và cho biết đang tải hay lỗi.
- **Ở CUN:** `healthQuery` có key `['health']`. Quay lại tab thì tự kiểm tra lại.
- **Lỗi thường gặp:** Hai điều đã gặp ở đây. Mặc định thử lại 3 lần nên lỗi hiện chậm: trang này đặt `retry: false`. Khi trình duyệt offline, query **chờ im lặng**: đặt `networkMode: 'always'`. Ngoài ra, khi lỗi thì `data` vẫn giữ kết quả tốt cũ, nên phải xét `error` trước.
- **Xem:** [health.ts](../frontend/src/features/status/api/health.ts)
- **Phỏng vấn:** "Nó không phải thư viện gọi HTTP. Nó quản lý vòng đời của dữ liệu đã lấy về."

### 19.11 React Router

- **Là gì:** Nối địa chỉ với component, và đổi địa chỉ mà không tải lại trang.
- **Ở CUN:** `/` chuyển tới `/status`; `*` là trang 404; `errorElement` bắt lỗi khi vẽ trang.
- **Lỗi thường gặp:** Dùng `<a href>` trong ứng dụng: cả trang tải lại. Chuyển hướng thiếu `replace`: nút Back bị kẹt. Nghĩ rằng ẩn route là bảo mật; backend mới là nơi quyết định.
- **Xem:** [router.tsx](../frontend/src/app/router.tsx)
- **Phỏng vấn:** "Route guard chỉ để tiện dùng. Ai cũng gọi thẳng API được, nên quyền phải kiểm tra ở server."

### 19.12 Same-origin policy

- **Là gì:** Origin gồm giao thức, tên miền và cổng. JavaScript của origin này không đọc được phản hồi của origin khác, trừ khi được phép.
- **Ở CUN:** `localhost:5173` và `localhost:8080` là **hai** origin.
- **Lỗi thường gặp:** Nghĩ rằng nó chặn **gửi** request. Nhiều request vẫn được gửi, chỉ không đọc được kết quả; vì thế vẫn cần CSRF.
- **Xem:** [ARCHITECTURE §1](ARCHITECTURE.md#1-shape)
- **Phỏng vấn:** "Same-origin policy bảo vệ việc đọc. CSRF token bảo vệ việc ghi."

### 19.13 Vite proxy và CORS

- **Là gì:** CORS là cách server cho phép origin khác. Proxy làm cho trình duyệt chỉ thấy một origin nên không cần cho phép ai.
- **Ở CUN:** Vite chuyển `/api` tới cổng 8080. Sau này nginx làm việc đó.
- **Lỗi thường gặp:** Mở CORS `*` ở backend để "chạy được khi dev". Một lỗi khác: khi backend tắt, **proxy** trả lời 500, nên nhận được phản hồi chưa chắc là backend còn sống. `client.ts` phân biệt nhờ backend luôn gửi `X-Request-ID`.
- **Xem:** [vite.config.ts](../frontend/vite.config.ts), [client.ts](../frontend/src/shared/api/client.ts)
- **Phỏng vấn:** "Em dùng proxy để môi trường dev giống production, thay vì nới bảo mật."

### 19.14 Session cookie và CSRF

- **Là gì:** Trình duyệt tự gửi cookie, kể cả khi trang khác gây ra request. CSRF token chứng minh request đến từ trang của mình.
- **Ở CUN:** cookie `XSRF-TOKEN` **đã** xuất hiện, do Spring Security. Sau này (M2-08) client đọc nó và gửi header `X-XSRF-TOKEN`; cookie session thì `HttpOnly`, JavaScript không đọc được.
- **Lỗi thường gặp:** Để token đăng nhập trong `localStorage`: một lỗi XSS là mất.
- **Xem:** [SECURITY.md](SECURITY.md#1-authentication)
- **Phỏng vấn:** "Cookie CSRF cố ý đọc được bằng JavaScript; trang khác origin không đọc được nên không gửi đúng header."

### 19.15 RFC 9457 ở frontend

- **Là gì:** Dạng JSON chung cho lỗi. Frontend quyết định theo `code`, không theo câu chữ.
- **Ở CUN:** `ApiError` giữ `kind`, `status`, `code`, `requestId` và **không** giữ nội dung phản hồi. Health là ngoại lệ: 503 với `{"status":"DOWN"}` là câu trả lời bình thường, còn 503 với `UP` là phản hồi sai hợp đồng.
- **Lỗi thường gặp:** `response.json()` ngay lập tức. Nếu proxy trả HTML thì lỗi parse che mất lỗi thật. `fetch` cũng **không** báo lỗi khi gặp 500.
- **Xem:** [client.ts](../frontend/src/shared/api/client.ts), mục 17
- **Phỏng vấn:** "Em phân ba loại: không tới được, lỗi đúng định dạng, và phản hồi sai hợp đồng."

### 19.16 Design tokens trong code

- **Là gì:** Mục 13 nói về ý tưởng. Ở đây chúng là CSS variables trong `@theme` của Tailwind.
- **Ở CUN:** `--color-action` sinh ra class `bg-action`. Bảng màu mặc định của Tailwind bị xoá, nên `bg-red-500` không có tác dụng.
- **Lỗi thường gặp:** Có token nhưng không gì ngăn viết `#DC2626`. ESLint chặn việc đó.
- **Xem:** [theme.css](../frontend/src/shared/theme/theme.css)
- **Phỏng vấn:** "Quy ước chỉ sống lâu khi có công cụ kiểm tra."

### 19.17 Design system và component library

- **Là gì:** Design system là luật: màu, chữ, khi nào dùng nút đỏ. Component library là code làm theo luật đó.
- **Ở CUN:** luật ở DESIGN_SYSTEM.md; code mới có `Button` và `StatusMessage`.
- **Lỗi thường gặp:** Xây 40 component trước khi có màn hình cần chúng.
- **Xem:** [DESIGN_SYSTEM.md](DESIGN_SYSTEM.md#4-component-inventory)
- **Phỏng vấn:** "Nút mua là đỏ đặc, nút xoá là viền với chữ đỏ. Đó là luật, component chỉ thực hiện nó."

### 19.18 Responsive design

- **Là gì:** Một giao diện thích ứng với độ rộng, viết cho điện thoại trước rồi thêm cho màn hình rộng.
- **Ở CUN:** `p-4 sm:p-6`. Cỡ chữ `h1` tự nhỏ lại trên điện thoại vì chính token thay đổi.
- **Lỗi thường gặp:** Chỉ nhìn 375 px. Một chuỗi dài liền nhau, như request ID 64 ký tự, sẽ làm trang cuộn ngang nếu thiếu `break-all`.
- **Xem:** [UI_UX_GUIDELINES §6](UI_UX_GUIDELINES.md#6-responsive-strategy)
- **Phỏng vấn:** "Em đo xem trang có cuộn ngang không ở nhiều độ rộng, không chỉ xem có media query."

### 19.19 Accessibility

- **Là gì:** Người dùng bàn phím, trình đọc màn hình hay mắt kém vẫn dùng được.
- **Ở CUN:** `role="status"` để trình đọc màn hình đọc kết quả mới; icon luôn đi kèm chữ; nút cao 44 px.
- **Lỗi thường gặp:** Đặt `disabled` khi đang tải: nút mất focus và người dùng bàn phím bị lạc. CUN dùng `aria-disabled` và bỏ qua cú bấm. Lỗi thật đã gặp: hiệu ứng chuyển màu làm viền focus hiện từ **trắng**, gần như vô hình lúc đầu.
- **Xem:** [Button.tsx](../frontend/src/shared/ui/Button.tsx)
- **Phỏng vấn:** "Công cụ tự động chỉ tìm được một phần, nên em tự đi hết trang bằng bàn phím."

### 19.20 Production build và static assets

- **Là gì:** `dist/` gồm HTML, JS, CSS và font. Tên file có hash nội dung, nên cache rất lâu vẫn an toàn.
- **Ở CUN:** font tách theo bộ chữ; trình duyệt chỉ tải bộ cần cho tiếng Việt.
- **Lỗi thường gặp:** Đặt secret vào biến `VITE_...`. Mọi thứ trong `dist/` đều công khai. Cũng đừng cache lâu `index.html`, vì nó trỏ tới tên file mới.
- **Xem:** [frontend/README.md](../frontend/README.md)
- **Phỏng vấn:** "Frontend không giữ được bí mật. Cái gì bí mật phải ở backend."

### Kiểm tra phản hồi khi chạy (M1-07, sau review)

Bản đầu tiên của `client.ts` coi mọi object có `code` là lỗi hợp lệ, đưa `code` vào message, và báo "đang hoạt động" khi nhận **503 cùng `UP`**. TypeScript không cảnh báo gì.

- **Type safety khác runtime validation thế nào?** TypeScript kiểm tra code của mình lúc viết, rồi bị xoá. Runtime validation kiểm tra dữ liệu thật lúc chạy. Dữ liệu từ mạng vào là `unknown`; chỉ hàm kiểm tra mới được đổi nó thành kiểu cụ thể.
- **Vì sao không tin response chỉ vì nó là JSON?** JSON chỉ nói về cú pháp. Proxy, bản backend cũ hay một lỗi lập trình đều có thể trả JSON đúng cú pháp mà sai ý nghĩa. Vì thế CUN kiểm tra cả `Content-Type`, đủ trường, và định dạng của `code`.
- **Vì sao kiểm tra cả HTTP status và body?** Chúng do hai nơi khác nhau ghi ra, và proxy có thể đổi status. Khi chúng mâu thuẫn, không biết bên nào đúng, nên kết quả là "không như mong đợi" chứ không chọn một bên.
- **Bảo vệ thông tin nhạy cảm thế nào?** `ApiError` có message cố định và chỉ giữ giá trị đã kiểm tra. Đừng gắn body hay `detail` vào lỗi "để dễ debug": lỗi đi vào console, công cụ theo dõi lỗi và ảnh chụp màn hình. Muốn debug thì dùng request ID để tìm trong log của backend.
- **Lỗi thường gặp:** kiểm tra quá chặt đến mức `code` nghiệp vụ mới cũng bị từ chối. CUN kiểm tra **định dạng** của `code`, không kiểm tra danh sách.
- **Phỏng vấn:** "TypeScript bảo vệ em khỏi lỗi của em. Runtime validation bảo vệ em khỏi dữ liệu của người khác."

**Tự kiểm tra:** tắt PostgreSQL rồi bấm "Kiểm tra lại"; sau đó tắt cả backend và bấm lần nữa. Vì sao hai thông báo khác nhau, dù cả hai lần trình duyệt đều nhận mã 5xx? Dòng code nào quyết định?

## 20. Kiểm thử tự động (M1-10)

Mục này dùng test thật trong [backend/](../backend/README.md#tests-with-postgresql) và [frontend/](../frontend/README.md#tests). E2E và CI là phần **chưa có code**.

> Câu hỏi nên tự đặt cho mọi test: "Nếu code sai thì test này có đỏ không?" Chưa thấy nó đỏ thì chưa biết.

### 20.1 Unit test

- **Là gì:** Kiểm tra một phần nhỏ, không Spring, không mạng, chạy trong vài mili giây.
- **Ở CUN:** `LoggableExceptionTests` tạo một exception chứa secret và kiểm tra bản ghi log không có nó. 4 test mất khoảng 0,01 giây.
- **Lỗi thường gặp:** Mock mọi thứ xung quanh, rồi chỉ kiểm tra được là mock đã được gọi.
- **Xem:** [LoggableExceptionTests](../backend/src/test/java/com/cun/ecommerce/common/LoggableExceptionTests.java)
- **Phỏng vấn:** "Luật nghiệp vụ thuần như tính hoa hồng thì em viết unit test, vì nhanh và chỉ đúng chỗ sai."

### 20.2 Integration test

- **Là gì:** Kiểm tra nhiều phần thật ghép với nhau, ví dụ Spring, Flyway, Hibernate và PostgreSQL.
- **Ở CUN:** `DatabaseFoundationTests` khởi động cả ứng dụng, rồi thử `DROP SCHEMA cun CASCADE` bằng `cun_app` và chờ PostgreSQL từ chối.
- **Lỗi thường gặp:** Dùng nó cho mọi thứ. Bộ test chậm dần, và khi đỏ thì khó biết sai ở đâu.
- **Xem:** [DatabaseFoundationTests](../backend/src/test/java/com/cun/ecommerce/DatabaseFoundationTests.java)
- **Phỏng vấn:** "Quyền trong database không thể unit test, vì chính PostgreSQL là bên quyết định."

### 20.3 E2E test

- **Là gì:** Điều khiển trình duyệt thật đi qua cả hệ thống như người dùng.
- **Ở CUN:** chưa có; dự kiến Playwright. Hiện dùng danh sách kiểm tra tay trên trình duyệt.
- **Lỗi thường gặp:** Viết hàng trăm E2E cho từng thông báo lỗi. Chúng chậm và hay đỏ vì lý do không liên quan.
- **Xem:** [Browser checklist](TESTING_STRATEGY.md#browser-checklist)
- **Phỏng vấn:** "Em chỉ dành E2E cho vài hành trình quan trọng, như mua hàng từ hai shop."

### 20.4 Test pyramid

- **Là gì:** Nhiều test nhỏ và nhanh ở đáy, ít test lớn và chậm ở đỉnh.
- **Ở CUN:** 133 test nhanh, 69 test có PostgreSQL, 18 kiểm tra Compose. Số lượng không phải mục tiêu: 69 test kia nhiều vì có 19 câu SQL bị cấm, chạy theo hai cấu hình.
- **Lỗi thường gặp:** Coi hình tháp là luật. Với CUN, rủi ro lớn nằm ở SQL và concurrency, nên tầng giữa dày là hợp lý.
- **Xem:** [TESTING_STRATEGY §4](TESTING_STRATEGY.md#4-implemented-test-suites)
- **Phỏng vấn:** "Em chọn tầng thấp nhất mà vẫn bắt được lỗi đó."

### 20.5 Test isolation

- **Là gì:** Test không để lại gì cho test sau, và không phụ thuộc thứ tự chạy.
- **Ở CUN:** frontend tạo `QueryClient` mới cho mỗi test. Backend dùng chung một database, nên test tạo bảng `fixture` phải xoá nó trong `finally`.
- **Lỗi thường gặp:** Test chỉ xanh khi chạy cả bộ, vì test trước đã chuẩn bị dữ liệu giúp nó.
- **Xem:** [setup.test.tsx](../frontend/test/setup.test.tsx) kiểm tra chính việc dọn dẹp.
- **Phỏng vấn:** "Em viết hai test liền nhau: test đầu cố ý để lại rác, test sau kiểm tra rác đã biến mất."

### 20.6 Fixtures

- **Là gì:** Dữ liệu và công cụ chuẩn bị sẵn cho test.
- **Ở CUN:** `com.cun.fixture`, `control-database.sql`, và hàm `answer()` tạo phản hồi giống backend.
- **Lỗi thường gặp:** Một fixture khổng lồ dùng cho mọi test: không ai dám sửa, và đọc test không hiểu dữ liệu từ đâu ra.
- **Xem:** [server.ts](../frontend/test/server.ts)
- **Phỏng vấn:** "Điều quan trọng với test thì viết ngay trong test. Phần còn lại mới đưa vào fixture."

### 20.7 Testcontainers

- **Là gì:** Thư viện cho code Java khởi động container thật, đợi nó sẵn sàng và xoá đi khi xong.
- **Ở CUN:** `TestDatabase` đọc image từ `database.yaml` và dùng lại đúng script tạo role. Có một mô tả duy nhất, nên test không thể lệch với môi trường thật.
- **Lỗi thường gặp:** Tự động bỏ qua test khi không có Docker. Build xanh mà database chưa từng được kiểm tra. CUN chọn đỏ.
- **Xem:** [TestDatabase](../backend/src/test/java/com/cun/fixture/TestDatabase.java)
- **Phỏng vấn:** "Người mới chỉ cần Docker và một lệnh, không phải cài PostgreSQL hay tạo user bằng tay."

### 20.8 Vì sao PostgreSQL thật, không phải H2?

- **Là gì:** H2 là database trong bộ nhớ, viết bằng Java, chỉ gần giống PostgreSQL.
- **Ở CUN:** test dựa vào mã lỗi `42501`, `pg_roles`, `COPY ... TO PROGRAM`, và sau này là `FOR UPDATE` cùng partial index. H2 khác hoặc không có.
- **Lỗi thường gặp:** "H2 nhanh hơn". Container ở đây sẵn sàng sau khoảng 2,5 giây, một lần cho cả bộ test.
- **Xem:** [ADR 0008](adr/0008-testing-strategy.md)
- **Phỏng vấn:** "Test xanh trên H2 chỉ chứng minh code chạy được trên H2."

### 20.9 Container lifecycle

- **Là gì:** Khi nào container được tạo, dùng chung và xoá.
- **Ở CUN:** một container cho cả lần chạy. Container phụ tên Ryuk xoá nó, kể cả khi tiến trình test bị tắt ngang.
- **Lỗi thường gặp:** Mỗi class một container trên máy 16 GB RAM; hoặc bật `reuse` rồi thừa hưởng dữ liệu của lần trước.
- **Xem:** [PostgreSQL in tests](TESTING_STRATEGY.md#postgresql-in-tests)
- **Phỏng vấn:** "Dùng chung thì nhanh nhưng test phải tự dọn. Em chấp nhận vì số test ghi dữ liệu còn ít."

### 20.10 Dynamic database configuration

- **Là gì:** Cổng và mật khẩu chỉ biết sau khi container chạy, nên phải đưa vào Spring lúc đó.
- **Ở CUN:** `@DynamicPropertySource` gọi `TestDatabase.register`. Giá trị này thắng biến `CUN_DB_*` của cửa sổ lệnh.
- **Lỗi thường gặp:** Đặt cổng cố định 5432, đụng database phát triển. Hoặc tin rằng cấu hình đúng là đủ: `SPRING_DATASOURCE_URL` vẫn có thể đổi địa chỉ, nên guard hỏi **chính kết nối**.
- **Xem:** [TestDatabaseGuard](../backend/src/test/java/com/cun/fixture/TestDatabaseGuard.java)
- **Phỏng vấn:** "Cấu hình nói test muốn nối đi đâu. Guard kiểm tra nó đã nối tới đâu."

### 20.11 Surefire và Failsafe

- **Là gì:** Hai plugin Maven. Surefire chạy ở bước `test`. Failsafe chạy sau khi đóng gói JAR, và chỉ báo đỏ ở bước `verify` để còn kịp dọn dẹp.
- **Ở CUN:** `mvnw test` chạy test không có tag `database`; `mvnw verify` chạy thêm nhóm có tag.
- **Lỗi thường gặp:** Gọi `mvnw integration-test`: test đỏ mà build vẫn xanh, vì bước `verify` chưa chạy.
- **Xem:** [pom.xml](../backend/pom.xml)
- **Phỏng vấn:** "Tách hai nhóm để có phản hồi nhanh khi đang code, và vẫn có một lệnh kiểm tra tất cả."

### 20.12 JUnit lifecycle

- **Là gì:** JUnit tạo object mới cho mỗi test. `@BeforeEach` chạy trước từng test, `@AfterAll` chạy một lần sau cả class.
- **Ở CUN:** `@AfterAll` kiểm tra log của PostgreSQL xem có ai ghi vào database đối chứng không, kể cả khi một test trong class đã đỏ.
- **Lỗi thường gặp:** Đặt kiểm tra an toàn trong `@BeforeEach`. Lúc đó Spring đã khởi động và Flyway đã ghi xong.
- **Xem:** [TestDatabaseIdentityTests](../backend/src/test/java/com/cun/ecommerce/TestDatabaseIdentityTests.java)
- **Phỏng vấn:** "Spring context được tạo trước `@BeforeEach`, nên thứ phải chặn sớm thì đặt trong context."

### 20.13 Vitest

- **Là gì:** Công cụ chạy test dùng chung cấu hình với Vite, nên hiểu TypeScript và JSX giống lúc build.
- **Ở CUN:** `npm test` chạy lại khi sửa file; `npm run test:run` chạy một lần và trả exit code cho CI.
- **Lỗi thường gặp:** Tưởng Vitest kiểm tra kiểu. Nó chỉ bỏ kiểu đi; `tsc` mới kiểm tra. Trong lần này MSW 3 đã đổi tên một option, và chỉ `tsc` báo.
- **Xem:** [vite.config.ts](../frontend/vite.config.ts)
- **Phỏng vấn:** "Test và build dùng cùng cách biên dịch, nên ít khi test xanh mà build hỏng."

### 20.14 React Testing Library

- **Là gì:** Dựng component rồi tìm phần tử như người dùng: theo vai trò, nhãn, chữ.
- **Ở CUN:** `getByRole('button', { name: 'Kiểm tra lại' })`. Nếu ai đó thay nút bằng `<div>`, test đỏ.
- **Lỗi thường gặp:** Tìm theo class CSS hoặc kiểm tra state bên trong: đổi cách viết là đỏ dù người dùng không thấy gì khác.
- **Xem:** [Button.test.tsx](../frontend/src/shared/ui/Button.test.tsx)
- **Phỏng vấn:** "Tìm theo role vừa ổn định vừa kiểm tra luôn một phần accessibility."

### 20.15 MSW

- **Là gì:** Mock Service Worker chặn request ở tầng mạng và trả lời thay backend. Trong Node nó không cần service worker.
- **Ở CUN:** không có câu trả lời mặc định. Request không được khai báo sẽ làm test đỏ.
- **Lỗi thường gặp:** Chỉ dựa vào `onUnhandledFrame: 'error'`. Client của CUN biến mọi lỗi `fetch` thành "không kết nối được", nên lỗi đó bị nuốt. Vì thế `setup.ts` ghi lại request lạ và báo ở cuối test.
- **Xem:** [setup.ts](../frontend/test/setup.ts)
- **Phỏng vấn:** "Test xanh với MSW chứng minh frontend xử lý đúng câu trả lời đó, không chứng minh backend trả lời như vậy."

### 20.16 Mock, stub và fake

- **Là gì:** Stub trả giá trị có sẵn. Mock còn kiểm tra nó được gọi thế nào. Fake là bản chạy thật nhưng đơn giản.
- **Ở CUN:** `answer()` của MSW là stub; `vi.fn()` trong test của `Button` là mock; `ConnectionCounter` đứng ở cổng của database và đếm kết nối là một fake nhỏ.
- **Lỗi thường gặp:** Mock thứ mình không hiểu rõ, rồi test theo tưởng tượng về nó.
- **Xem:** [ConnectionCounter](../backend/src/test/java/com/cun/fixture/ConnectionCounter.java)
- **Phỏng vấn:** "Em chỉ mock ở ranh giới thật, như cổng thanh toán, không mock class của chính mình."

### 20.17 Network-level mocking

- **Là gì:** Thay câu trả lời ở mạng, thay vì thay hàm `getJson`.
- **Ở CUN:** `client.ts` thật vẫn chạy trong test của `StatusPage`: đọc header, kiểm tra `Content-Type`, tạo `ApiError`.
- **Lỗi thường gặp:** Dùng mock để "chứng minh" kết nối đứt giữa chừng. Mock chưa từng có kết nối. CUN mở một server thật, gửi một nửa rồi cắt socket.
- **Xem:** [test/transport](../frontend/test/transport/client.test.ts)
- **Phỏng vấn:** "Mock ở tầng càng thấp thì càng nhiều code thật được kiểm tra."

### 20.18 Regression testing

- **Là gì:** Mỗi lỗi đã sửa để lại một test, để nó không quay lại.
- **Ở CUN:** 503 cùng `UP`, lỗi chỉ có `code`, và test từng ghi nhầm vào database đối chứng đều là lỗi thật từ các lần review.
- **Lỗi thường gặp:** Viết test sau khi sửa mà không thử với code cũ, nên không biết nó có bắt được lỗi không.
- **Xem:** [client.test.ts](../frontend/src/shared/api/client.test.ts)
- **Phỏng vấn:** "Em chạy test mới trên code cũ trước. Nó phải đỏ thì em mới tin."

### 20.19 Fault injection và mutation testing

- **Là gì:** Fault injection làm hỏng **môi trường**, như Docker trả lỗi. Mutation testing làm hỏng **code** để xem test có phát hiện không.
- **Ở CUN:** `test-database-failures.ps1` giả lệnh `docker` hỏng theo 10 cách. Khi làm M1-10, code được sửa sai có chủ đích trên bản sao, mỗi lần một chỗ.
- **Lỗi thường gặp:** Thấy đỏ là tin. Lần chạy đầu ở đây, mọi ca đều "đỏ" sau 2 giây, vì Maven nhận sai tham số và chưa chạy test nào. Ca đối chứng *phải xanh* đã làm lộ điều đó.
- **Xem:** [Break it on purpose](TESTING_STRATEGY.md#break-it-on-purpose)
- **Phỏng vấn:** "Thí nghiệm nào cũng cần đối chứng: một ca phải đỏ và một ca phải xanh."

### 20.20 Code coverage và giới hạn

- **Là gì:** Line coverage đếm dòng đã chạy; branch coverage đếm nhánh `if` đã đi.
- **Ở CUN:** chưa đo, dự kiến ở M8, và không dùng làm điều kiện merge.
- **Lỗi thường gặp:** Viết test không có assertion để đạt 80%. Coverage cũng không thấy nhánh **còn thiếu**, như quên kiểm tra quyền sở hữu.
- **Xem:** [TESTING_STRATEGY §3](TESTING_STRATEGY.md#3-quality-gates)
- **Phỏng vấn:** "Coverage thấp cho biết chỗ chưa được test. Coverage cao không cho biết gì chắc chắn."

### 20.21 Flaky test

- **Là gì:** Test lúc xanh lúc đỏ dù code không đổi.
- **Ở CUN:** không chờ bằng `sleep` rồi hy vọng. Test đợi đúng điều kiện: container trả lời health check, nút trở lại "Kiểm tra lại". Trạng thái "đang tải" được giữ lại cho đến khi test cho phép trả lời.
- **Lỗi thường gặp:** Tự động chạy lại đến khi xanh. Lỗi concurrency thật cũng trông y như vậy.
- **Xem:** [StatusPage.test.tsx](../frontend/src/features/status/pages/StatusPage.test.tsx)
- **Phỏng vấn:** "Em coi flaky test là một lỗi phải tìm nguyên nhân, không phải là chuyện xui."

### 20.22 CI quality gates

- **Là gì:** Máy chủ chạy lại các lệnh kiểm tra và chặn merge khi có lệnh đỏ.
- **Ở CUN:** M1-08 sẽ làm. M1-10 chuẩn bị sẵn: `mvnw verify` và `npm run test:run` chạy được từ một bản clone sạch và trả exit code.
- **Lỗi thường gặp:** CI chạy lệnh khác với máy của developer, nên "máy em chạy được".
- **Xem:** [TESTING_STRATEGY §3](TESTING_STRATEGY.md#3-quality-gates)
- **Phỏng vấn:** "Gate chỉ có giá trị nếu nó thất bại khi không kiểm tra được, thay vì bỏ qua."

### Bài học từ lần làm này

- **Assertion cũng có thể làm lộ secret.** `assertThat(settings).hasSize(5)` in cả map, gồm mật khẩu của database tạm, khi thất bại. Kiểm tra "không có mật khẩu trong log" của `test-database.ps1` đã bắt được. Bản sửa chỉ so tên biến.
- **`target/` giữ file đã xoá.** Xoá migration `V1` mà build vẫn xanh, vì Maven còn bản cũ. CI không gặp vì luôn bắt đầu từ thư mục sạch.

**Tự kiểm tra:** xoá dòng `server.resetHandlers()` trong `setup.ts` rồi chạy test. Test nào đỏ? Vì sao các test khác vẫn xanh, và điều đó nói gì về việc "tất cả đều xanh"?

## 21. Container và nginx (M1-11)

Mục này dùng file thật: [backend/Dockerfile](../backend/Dockerfile), [frontend/Dockerfile](../frontend/Dockerfile), [infrastructure/](../infrastructure/README.md).

> **Nền tảng local khác production.** M1-11 chứng minh CUN chạy được từ image trên một máy có Docker. Production còn cần HTTPS, domain, backup, monitoring, quét image và cách cập nhật
> có kiểm soát. Các phần đó thuộc M1-08 và M9; đừng nói "em đã deploy production".

### 21.1 Docker image và container

- **Là gì:** Image là gói chỉ đọc gồm chương trình và mọi thứ nó cần. Container là một lần chạy của image đó, có process và lớp ghi riêng.
- **Ở CUN:** image `backend` 275 MB; `docker compose down` xoá container nhưng image vẫn còn.
- **Lỗi thường gặp:** Sửa file bên trong container đang chạy. Thay đổi mất khi container được thay.
- **Xem:** [app.yaml](../infrastructure/app.yaml)
- **Phỏng vấn:** "Image giống class, container giống object: một image tạo được nhiều container."

### 21.2 Dockerfile

- **Là gì:** Công thức dạng văn bản để tạo image, chạy từ trên xuống.
- **Ở CUN:** mỗi ứng dụng một file, nằm cạnh code của nó.
- **Lỗi thường gặp:** Dùng tag `latest`. Hôm sau build ra một image khác mà không ai đổi gì.
- **Xem:** [backend/Dockerfile](../backend/Dockerfile)
- **Phỏng vấn:** "Em ghi phiên bản chính xác của base image, cùng Java với máy phát triển."

### 21.3 Image layers

- **Là gì:** Mỗi lệnh `COPY` hoặc `RUN` tạo một lớp. Lớp không đổi thì được dùng lại, và mọi lớp phía sau một lớp đã đổi phải làm lại.
- **Ở CUN:** thư viện của Spring nằm ở lớp riêng, trước lớp code. Sửa một class thì chỉ lớp cuối, rất nhỏ, thay đổi.
- **Lỗi thường gặp:** `COPY` một secret rồi `RUN rm` nó. Lớp trước vẫn còn giữ secret.
- **Xem:** các lệnh `COPY --from=build` trong [backend/Dockerfile](../backend/Dockerfile)
- **Phỏng vấn:** "Xoá ở lớp sau chỉ che đi, không xoá khỏi image."

### 21.4 Multi-stage build

- **Là gì:** Một Dockerfile có nhiều `FROM`. Giai đoạn đầu có công cụ build, image cuối chỉ nhận kết quả.
- **Ở CUN:** frontend build bằng Node, nhưng image cuối 19 MB chỉ có nginx và file tĩnh.
- **Lỗi thường gặp:** Để JDK, Maven, `node_modules` lại trong image chạy thật: nặng hơn và nhiều lỗ hổng hơn.
- **Xem:** [frontend/Dockerfile](../frontend/Dockerfile)
- **Phỏng vấn:** "Công cụ build không có mặt lúc chạy, nên kẻ tấn công cũng không dùng được chúng."

### 21.5 Build context

- **Là gì:** Các file được gửi cho Docker khi build. `COPY` chỉ thấy những file này.
- **Ở CUN:** context là `backend/` và `frontend/`. Cấu hình nginx ở thư mục khác nên được đưa vào bằng `additional_contexts`.
- **Lỗi thường gặp:** Lấy cả gốc repository làm context, gửi luôn `.git` và `.env`.
- **Xem:** `build` trong [app.yaml](../infrastructure/app.yaml)
- **Phỏng vấn:** "Context càng nhỏ thì build càng nhanh và càng ít thứ có thể lọt vào image."

### 21.6 .dockerignore

- **Là gì:** Danh sách file không được gửi vào build context.
- **Ở CUN:** chặn tất cả bằng `*`, rồi cho phép theo loại file, ví dụ `src/**/*.ts`.
- **Lỗi thường gặp:** Cho phép cả thư mục `src`. Một `.env` bị bỏ quên bên trong vẫn lọt vào. CUN từng mắc đúng lỗi này.
- **Xem:** [backend/.dockerignore](../backend/.dockerignore)
- **Phỏng vấn:** "Em dùng allowlist, vì quên một dòng thì build hỏng chứ không lộ secret."

### 21.7 Docker Compose

- **Là gì:** Mô tả nhiều container cùng network, volume và secret trong YAML, rồi chạy bằng một lệnh.
- **Ở CUN:** `compose.yaml` ghép `database.yaml` và `app.yaml`. Khi lập trình chỉ chạy `db`.
- **Lỗi thường gặp:** Coi Compose là hệ thống production nhiều máy. Nó chỉ quản lý một máy.
- **Xem:** [compose.yaml](../infrastructure/compose.yaml)
- **Phỏng vấn:** "Một modular monolith trên một máy chủ thì Compose là đủ, chưa cần Kubernetes."

### 21.8 Docker network

- **Là gì:** Mạng ảo. Chỉ container cùng network mới kết nối được với nhau.
- **Ở CUN:** `web` nối nginx và backend; `data` nối backend và database. Nginx không tới được database.
- **Lỗi thường gặp:** Để mọi thứ trong network mặc định, nên thành phần ngoài cùng cũng thấy database.
- **Xem:** `networks` trong [app.yaml](../infrastructure/app.yaml)
- **Phỏng vấn:** "Nếu nginx bị chiếm, kẻ tấn công vẫn chưa có đường đến PostgreSQL."

### 21.9 Port publishing và expose

- **Là gì:** `ports` mở cổng trên máy host. `EXPOSE` chỉ là ghi chú trong image, không mở gì cả.
- **Ở CUN:** `127.0.0.1:8088:8080` cho nginx. Backend không có `ports`, nên máy host không gọi thẳng được.
- **Lỗi thường gặp:** Viết `5432:5432`. Docker mở cổng trên mọi địa chỉ mạng của máy.
- **Xem:** `ports` trong [app.yaml](../infrastructure/app.yaml)
- **Phỏng vấn:** "Container cùng network gọi nhau không cần publish port."

### 21.10 Docker volume

- **Là gì:** Nơi lưu dữ liệu do Docker quản lý, sống lâu hơn container.
- **Ở CUN:** `db-data` giữ dữ liệu PostgreSQL. `down` giữ nó; `down --volumes` xoá nó.
- **Lỗi thường gặp:** Coi volume là backup. Lệnh xoá nhầm hoặc hỏng đĩa vẫn làm mất dữ liệu.
- **Xem:** [database.yaml](../infrastructure/database.yaml)
- **Phỏng vấn:** "Test của em xoá mọi container, tạo lại rồi đọc đúng dòng dữ liệu cũ."

### 21.11 Bind mount

- **Là gì:** Đưa một thư mục hoặc file của máy host vào container.
- **Ở CUN:** `db` dùng bind mount cho script khởi tạo. Cấu hình nginx thì được chép vào image, để image tự đủ khi sang máy khác.
- **Lỗi thường gặp:** Bind mount code vào container production. Khi đó image không còn quyết định thứ gì đang chạy.
- **Xem:** [database.yaml](../infrastructure/database.yaml)
- **Phỏng vấn:** "Bind mount tiện khi phát triển; bản phát hành thì mọi thứ nằm trong image."

### 21.12 Container DNS

- **Là gì:** Docker có name server ở `127.0.0.11`, đổi tên service thành địa chỉ IP hiện tại.
- **Ở CUN:** backend gọi `db`, nginx gọi `backend`. IP có thể đổi khi container được thay, nên nginx hỏi lại nhờ `resolve`.
- **Lỗi thường gặp:** Dùng `localhost` trong container. Nó chỉ chính container đó.
- **Xem:** `resolver` trong [nginx.conf](../infrastructure/nginx/nginx.conf)
- **Phỏng vấn:** "Mặc định nginx chỉ phân giải tên lúc khởi động, nên có thể gọi mãi vào IP cũ."

### 21.13 ENTRYPOINT và CMD

- **Là gì:** `ENTRYPOINT` là chương trình luôn chạy; `CMD` là tham số mặc định, dễ thay.
- **Ở CUN:** `ENTRYPOINT ["java", …]` dạng mảng, không qua shell, nên Java là process 1.
- **Lỗi thường gặp:** Viết dạng chuỗi. Shell thành process 1 và có thể không chuyển tín hiệu dừng cho Java.
- **Xem:** cuối [backend/Dockerfile](../backend/Dockerfile)
- **Phỏng vấn:** "Nếu buộc phải có script, em kết thúc nó bằng `exec`."

### 21.14 Biến môi trường và secret file

- **Là gì:** Hai cách đưa cấu hình vào container. Biến môi trường hiện trong `docker inspect`; secret file thì không.
- **Ở CUN:** host và port là biến. Mật khẩu là file trong `/run/secrets`, Spring đọc bằng `configtree`. Backend không nhận mật khẩu của `cun_admin`.
- **Lỗi thường gặp:** Truyền mật khẩu bằng build `ARG`. Nó nằm lại trong lịch sử image.
- **Xem:** `secrets` trong [app.yaml](../infrastructure/app.yaml)
- **Phỏng vấn:** "Cùng một image chạy ở mọi môi trường, chỉ cấu hình bên ngoài khác nhau."

### 21.15 Non-root container

- **Là gì:** Process trong container chạy bằng user thường.
- **Ở CUN:** backend dùng UID 10001, nginx dùng user `nginx`. File chương trình thuộc root nên ứng dụng không tự sửa mình được.
- **Lỗi thường gặp:** Cho rằng container đã đủ cách ly nên chạy root cũng được.
- **Xem:** `USER` trong hai Dockerfile, `cap_drop` trong [app.yaml](../infrastructure/app.yaml)
- **Phỏng vấn:** "Đó là least privilege: một lỗ hổng trong ứng dụng không cho ngay quyền root."

### 21.16 Nginx

- **Là gì:** Web server nhẹ, phục vụ file tĩnh và chuyển tiếp request.
- **Ở CUN:** một file cấu hình viết đầy đủ, không sửa file mặc định. Lúc rảnh dùng khoảng 4 MB RAM.
- **Lỗi thường gặp:** Chép cấu hình trên mạng, rồi không giải thích được từng dòng.
- **Xem:** [nginx.conf](../infrastructure/nginx/nginx.conf)
- **Phỏng vấn:** "Nginx là cửa duy nhất, nên routing, cache và log của lớp ngoài nằm ở một chỗ."

### 21.17 Reverse proxy

- **Là gì:** Server đứng trước backend, nhận request thay và chuyển câu trả lời về.
- **Ở CUN:** `/api` đi tới backend và giữ nguyên path, status, body, cookie. Nginx ghi đè `X-Forwarded-For`, vì ai cũng gửi header giả được.
- **Lỗi thường gặp:** Tin `X-Forwarded-For` của client. Kẻ tấn công tự chọn IP để vượt rate limit.
- **Xem:** `location` của `/api` trong [nginx.conf](../infrastructure/nginx/nginx.conf)
- **Phỏng vấn:** "Trust boundary nằm ở proxy: chỉ giá trị do nginx đặt mới đáng tin, và chỉ nginx gọi được backend."

**Proxy buffering.** Nginx đọc câu trả lời vào bộ đệm rồi mới gửi. Nếu backend đứt giữa chừng, byte đã gửi không thu lại được và status 200 cũng vậy. Nginx chỉ có thể đóng kết nối mà không gửi
dấu kết thúc, để client biết câu trả lời thiếu.

### 21.18 Static file serving

- **Là gì:** Trả file có sẵn trên đĩa, không chạy code.
- **Ở CUN:** file trong `/assets/` có hash trong tên nên được cache một năm. `index.html` thì luôn phải hỏi lại, vì nó chứa tên các file mới.
- **Lỗi thường gặp:** Cache `index.html` lâu. Người dùng kẹt ở bản cũ và gọi những file không còn tồn tại.
- **Xem:** `location ^~ /assets/` trong [nginx.conf](../infrastructure/nginx/nginx.conf)
- **Phỏng vấn:** "Nội dung đổi thì tên đổi, nên không cần xoá cache."

### 21.19 SPA fallback

- **Là gì:** Trả `index.html` cho các địa chỉ do JavaScript xử lý.
- **Ở CUN:** mở thẳng `/status` hoặc F5 vẫn chạy. Nhưng `/missing.js` trả 404, và `/api` không bao giờ rơi vào fallback.
- **Lỗi thường gặp:** Fallback cho mọi thứ. Trình duyệt nhận HTML thay cho JavaScript và báo `Unexpected token '<'`.
- **Xem:** `try_files` trong [nginx.conf](../infrastructure/nginx/nginx.conf)
- **Phỏng vấn:** "Trang không tồn tại vẫn trả 200, React mới hiện not found. Đó là đánh đổi của SPA."

### 21.20 Same-origin architecture

- **Là gì:** Frontend và API có cùng scheme, host và port.
- **Ở CUN:** cả hai ở `localhost:8088`. Frontend gọi `/api/...`, không cần CORS, và session cookie hoạt động tự nhiên.
- **Lỗi thường gặp:** Tách hai origin rồi mở CORS `*` cho xong.
- **Xem:** [ARCHITECTURE](ARCHITECTURE.md#7-deployment)
- **Phỏng vấn:** "Same origin bớt cấu hình, nhưng không thay CSRF token."

### 21.21 Health check và readiness

- **Là gì:** *Running* là process còn sống. *Healthy* là lệnh kiểm tra thành công. *Ready* là phục vụ được request thật.
- **Ở CUN:** backend healthy khi `/api/actuator/health` trả 200, tức database cũng trả lời. Nginx healthy chỉ cần trang mở được.
- **Lỗi thường gặp:** Dùng readiness để khởi động lại container. Database chết thì backend bị restart liên tục mà không giúp gì.
- **Xem:** `HEALTHCHECK` trong [backend/Dockerfile](../backend/Dockerfile)
- **Phỏng vấn:** "Compose của em chỉ chờ health, không restart theo nó, nên một endpoint là đủ lúc này."

### 21.22 Startup dependency

- **Là gì:** Thứ tự khởi động giữa các service.
- **Ở CUN:** backend chờ `db` healthy, vì Flyway cần database. Nginx không chờ backend healthy, vì trang vẫn hữu ích khi API chưa sẵn sàng.
- **Lỗi thường gặp:** Chỉ dựa vào thứ tự lúc khởi động. Database vẫn có thể mất kết nối sau đó.
- **Xem:** `depends_on` trong [app.yaml](../infrastructure/app.yaml)
- **Phỏng vấn:** "`depends_on` chỉ giúp lúc khởi động; phục hồi về sau là việc của connection pool."

### 21.23 Graceful shutdown

- **Là gì:** Khi nhận tín hiệu dừng, ứng dụng ngừng nhận việc mới và làm xong việc đang dở.
- **Ở CUN:** Spring chờ tối đa 30 giây, Compose cho 35 giây rồi mới buộc dừng. Exit code 143 nghĩa là dừng theo SIGTERM.
- **Lỗi thường gặp:** Để thời gian mặc định 10 giây của Docker ngắn hơn thời gian ứng dụng cần.
- **Xem:** `stop_grace_period` trong [app.yaml](../infrastructure/app.yaml)
- **Phỏng vấn:** "Kể cả vậy, mất điện vẫn xảy ra, nên checkout phải dựa vào transaction và idempotency."

### 21.24 Quản lý tài nguyên container

- **Là gì:** Giới hạn RAM và CPU, để một container không làm cả máy hết bộ nhớ.
- **Ở CUN:** backend tối đa 1 GB, heap tối đa một nửa. Phần còn lại cho metaspace, thread và bộ đệm. Lúc rảnh dùng khoảng 225 MB.
- **Lỗi thường gặp:** Đặt heap bằng đúng giới hạn container. Linux giết process, và log Java không có lỗi nào.
- **Xem:** `mem_limit` trong [app.yaml](../infrastructure/app.yaml)
- **Phỏng vấn:** "Con số hiện tại là lúc không tải. M8 mới đo dưới tải rồi điều chỉnh."

### 21.25 Immutable deployment artifact

- **Là gì:** Bản phát hành không bị sửa sau khi build. Muốn đổi thì build bản mới.
- **Ở CUN:** test chạy trước, image build từ cùng commit. Quay lại bản cũ là chạy lại image cũ, nhưng migration database không tự lùi.
- **Lỗi thường gặp:** Build lại riêng cho từng môi trường. Bản đã test không phải là bản được chạy.
- **Xem:** [TESTING_STRATEGY](TESTING_STRATEGY.md#4-implemented-test-suites)
- **Phỏng vấn:** "Build một lần, chạy ở mọi nơi, chỉ thay cấu hình."

### 21.26 Vì sao multi-stage build không giữ secret khỏi lớp trung gian?

Multi-stage chỉ quyết định thứ gì được **chép sang image cuối**. Build stage vẫn nhận cả build context, và BuildKit giữ các lớp của nó trong cache. File cũng có thể đi vòng: Maven đóng gói mọi thứ trong
`src/main/resources` vào JAR, rồi JAR được chép sang image cuối. Vì vậy phải chặn từ build context.

- **Phỏng vấn:** "Multi-stage làm image nhỏ và ít công cụ hơn. Giữ secret bên ngoài là việc của build context và secret mount."

### 21.27 .gitignore khác .dockerignore thế nào?

| | `.gitignore` | `.dockerignore` |
|---|---|---|
| Quyết định | File nào Git không theo dõi | File nào không được gửi cho Docker |
| Khi thiếu | Secret có thể lên GitHub | Secret có thể vào image hoặc cache |

Docker không đọc `.gitignore`. Một `.env` bị Git bỏ qua vẫn nằm trên đĩa, nên vẫn được gửi đi nếu `.dockerignore` cho phép.

- **Phỏng vấn:** "Hai file bảo vệ hai đường ra khác nhau, nên cần cả hai."

### 21.28 Vì sao chỉ soi image cuối lại tạo cảm giác an toàn sai?

Bản đầu của M1-11 tìm file tên `.env` trong image cuối và không thấy gì. Thực tế file đó nằm trong build stage, trong cache và **bên trong JAR**, nơi lệnh `find` không nhìn vào. Bản sửa đặt một giá trị giả (canary)
vào nhiều chỗ rồi tìm giá trị đó ở từng nơi. Nó cũng đặt một file đối chứng `/tmp/control`: nếu không tìm thấy file này thì phép tìm đã hỏng.

- **Phỏng vấn:** "Không tìm thấy chỉ có nghĩa khi em chứng minh được là phép tìm hoạt động."

### 21.29 Một lệnh shell gộp nhiều thao tác tạo test xanh giả thế nào?

```sh
touch /app/x /srv/cun/x /etc/x 2>/dev/null && echo writable
```

`touch` trả lỗi nếu **một** đường dẫn thất bại, dù các đường dẫn khác đã ghi được. Backend không có `/srv/cun`, nên lệnh luôn lỗi và `writable` không bao giờ được in, kể cả khi chạy bằng root. Bản sửa thử từng
đường dẫn riêng, báo đường dẫn không tồn tại, và có thư mục **phải** ghi được (`/tmp`) làm đối chứng.

- **Phỏng vấn:** "Với mỗi kiểm tra bảo mật, em phá đúng một chỗ và xem nó có đỏ không."

### 21.30 Developer còn chịu trách nhiệm gì?

- Không viết secret vào code hay file cấu hình được commit. `.dockerignore` chỉ xem tên file, không xem nội dung.
- Chạy secret scanning, và nhớ rằng nó chỉ nhận ra các mẫu đã biết.
- Khi thêm một dòng vào `.dockerignore`, chỉ cho phép đúng loại file cần.
- Nếu secret từng lọt vào build context, hãy **thay secret đó**. Xoá image không xoá cache hay bản đã đẩy đi nơi khác.
- **Xem:** [SECURITY §6](SECURITY.md#6-implemented-baseline), [test-stack-failures.ps1](../scripts/test-stack-failures.ps1)

### Bài học từ lần làm này

- **Test đỏ một lần trong chín lần vẫn là lỗi thật.** Sau khi thay backend, đôi khi nginx trả 502 rất lâu. Khi tên `backend` tạm vắng, Docker hỏi tiếp DNS bên ngoài, và nginx chờ câu trả lời
  đó tới 30 giây. Hai dòng đã sửa: `valid=1s` (không nhớ lâu câu "không có") và `resolver_timeout 2s`. Đo lại 10 lần với IP mới, chậm nhất là 3,4 giây. Tăng thời gian chờ của test thì chỉ che lỗi.
- **Một trường log sai còn tệ hơn không có.** `$request_completion` từng được dùng để báo câu trả lời bị cắt. Thử thật thì nó vẫn ghi `OK`, nên trường đó đã bị bỏ.

**Tự kiểm tra:** chạy cả hệ thống, dừng `db`, rồi dừng `backend`. Ở mỗi bước, trang còn mở được không, API trả mã nào, và ai tạo ra câu trả lời đó: Spring hay nginx?

## 22. CI với GitHub Actions (M1-08)

Mục này dùng file thật: [ci.yml](../.github/workflows/ci.yml), [.github/scripts](../.github/scripts), [dependabot.yml](../.github/dependabot.yml).

### 22.1 CI, Continuous Delivery và Continuous Deployment

- **Là gì:** CI tự kiểm tra mỗi thay đổi. Continuous Delivery luôn có sẵn bản phát hành, người bấm nút đưa lên. Continuous Deployment tự đưa lên luôn.
- **Ở CUN:** chỉ có CI. Workflow không đẩy image và không triển khai gì.
- **Lỗi thường gặp:** Nói "có CI/CD" khi mới có CI.
- **Xem:** [ci.yml](../.github/workflows/ci.yml)
- **Phỏng vấn:** "Dự án em có CI đầy đủ; CD để ở M9 vì chưa có môi trường production."

### 22.2 Workflow, job, step và action

- **Là gì:** Workflow là một file YAML. Nó gồm nhiều job, mỗi job chạy trên một máy riêng. Job gồm nhiều step chạy lần lượt. Action là step đóng gói sẵn để dùng lại.
- **Ở CUN:** một workflow, tám job; chỉ dùng ba action, đều của GitHub.
- **Lỗi thường gặp:** Tưởng file tạo ở job này có sẵn ở job kia. Mỗi job là một máy mới.
- **Xem:** [ci.yml](../.github/workflows/ci.yml)
- **Phỏng vấn:** "Job cách ly nhau, step thì chia sẻ cùng ổ đĩa."

### 22.3 GitHub-hosted và self-hosted runner

- **Là gì:** Runner là máy chạy job. GitHub-hosted là máy mới tinh cho mỗi job; self-hosted là máy của mình.
- **Ở CUN:** dùng `ubuntu-24.04` của GitHub, nên máy cá nhân không phải chạy phần nặng.
- **Lỗi thường gặp:** Gắn self-hosted runner vào repo public: người lạ mở PR là chạy được mã trên máy mình.
- **Xem:** [ci.yml](../.github/workflows/ci.yml)
- **Phỏng vấn:** "Repo public thì em không dùng self-hosted runner."

### 22.4 Cấu hình workflow bằng YAML

- **Là gì:** `on` là khi nào chạy, `permissions` là quyền, `jobs` là làm gì, `concurrency` là huỷ lần chạy cũ.
- **Ở CUN:** PR mới đẩy thêm commit thì lần chạy cũ bị huỷ; lần chạy của `main` thì không.
- **Lỗi thường gặp:** Đưa thẳng tiêu đề PR vào `run:`. Tiêu đề có thể chứa lệnh shell. Hãy truyền qua `env`.
- **Xem:** [ci.yml](../.github/workflows/ci.yml)
- **Phỏng vấn:** "Dữ liệu từ PR là dữ liệu không tin cậy, em không ghép vào lệnh shell."

### 22.5 Phụ thuộc và chạy song song giữa các job

- **Là gì:** Job không có `needs` thì chạy cùng lúc. `needs` bắt job chờ job khác thành công.
- **Ở CUN:** năm job chạy ngay; `Images` và `Complete system` chờ backend và frontend.
- **Lỗi thường gặp:** Nối mọi job thành một hàng, nên chậm và chỉ thấy một lỗi mỗi lần.
- **Xem:** [sơ đồ CI](DEVELOPMENT_WORKFLOW.md#ci)
- **Phỏng vấn:** "Việc rẻ chạy trước và song song; build image chỉ khi test đã xanh."

### 22.6 Quality gate

- **Là gì:** Là điều kiện bắt buộc để một thay đổi được nhận.
- **Ở CUN:** ngoài việc test phải xanh, CI còn đếm test: ít nhất 133, 69 và 83, không test nào bị bỏ qua.
- **Lỗi thường gặp:** Chỉ nhìn màu xanh. Build vẫn xanh khi không có test nào chạy.
- **Xem:** [check-tests.ps1](../.github/scripts/check-tests.ps1)
- **Phỏng vấn:** "Em kiểm tra cả số lượng test, vì không chạy test cũng ra màu xanh."

### 22.7 Required status check

- **Là gì:** Là check mà GitHub đòi phải đạt trước khi cho merge.
- **Ở CUN:** chỉ bắt buộc `CI gate`, từ 2026-12-26. Nó tự đọc kết quả của cả bảy job.
- **Lỗi thường gặp:** Bắt buộc một job có `needs`. Khi job trước hỏng, job đó thành *skipped*, và GitHub coi skipped là đạt.
- **Xem:** [Required check](DEVELOPMENT_WORKFLOW.md#required-check)
- **Phỏng vấn:** "Em có một job tổng chạy với `if: always()`, vì skipped được tính là đạt."

### 22.8 Ruleset

- **Là gì:** Là bộ luật của GitHub cho một nhánh: phải qua PR, cấm force push, cấm xoá.
- **Ở CUN:** check bắt buộc chỉ được thêm vào ruleset của `main` sau khi M1-08 đã merge và chạy xanh trên `main`.
- **Lỗi thường gặp:** Bắt buộc một tên check chưa từng chạy. Mọi PR sẽ chờ mãi.
- **Xem:** [Required check](DEVELOPMENT_WORKFLOW.md#required-check)
- **Phỏng vấn:** "Em bật luật sau khi check đã tồn tại, để không tự khoá mình."

### 22.9 Quyền của GITHUB_TOKEN

- **Là gì:** Mỗi lần chạy có một token tạm để gọi GitHub.
- **Ở CUN:** `contents: read` cho cả workflow, và `persist-credentials: false` để token không nằm lại trong thư mục Git.
- **Lỗi thường gặp:** Để quyền ghi "cho tiện". Một thư viện độc hại chạy trong build sẽ dùng được quyền đó.
- **Xem:** [ci.yml](../.github/workflows/ci.yml)
- **Phỏng vấn:** "Token chỉ đọc, nên build bị chiếm cũng không sửa được repo."

### 22.10 Ghim action theo SHA

- **Là gì:** Tag có thể bị dời sang commit khác, SHA thì không.
- **Ở CUN:** mọi action ghim SHA 40 ký tự, tên phiên bản ghi trong comment.
- **Lỗi thường gặp:** Dùng `@v7` hay `@main` và nghĩ là cố định.
- **Xem:** [ci.yml](../.github/workflows/ci.yml)
- **Phỏng vấn:** "Ghim SHA để mã chạy hôm nay đúng là mã đã xem."

### 22.11 Tấn công supply chain

- **Là gì:** Kẻ tấn công không vào thẳng dự án mà vào công cụ hoặc thư viện dự án dùng.
- **Ở CUN:** tháng 3/2026 chính Trivy bị: 76 tag của `trivy-action` bị dời sang mã lấy cắp secret. Vì vậy CUN tải file chạy và so checksum.
- **Lỗi thường gặp:** Tin công cụ bảo mật vì nó là công cụ bảo mật.
- **Xem:** [install-tool.sh](../.github/scripts/install-tool.sh), [advisory](https://github.com/aquasecurity/trivy/security/advisories/GHSA-69fq-xp46-6x23)
- **Phỏng vấn:** "Sự cố Trivy là lý do em không dùng action của bên thứ ba."

### 22.12 Quét dependency

- **Là gì:** So danh sách thư viện và phiên bản với cơ sở dữ liệu lỗ hổng đã biết.
- **Ở CUN:** Trivy đọc các file JAR mà Maven tải về và `package-lock.json`.
- **Lỗi thường gặp:** Coi "0 lỗ hổng" là an toàn. Có thể máy quét không đọc được gì, nên script đòi phải thấy tên vài gói biết trước.
- **Xem:** [scan-vulnerabilities.sh](../.github/scripts/scan-vulnerabilities.sh)
- **Phỏng vấn:** "Em phân biệt quét sạch với quét hỏng: hai mã thoát khác nhau."

### 22.13 CVE, CVSS và mức độ nghiêm trọng

- **Là gì:** CVE là mã số của một lỗ hổng. CVSS là điểm 0 đến 10. Mức độ là critical, high, medium, low.
- **Ở CUN:** chặn critical và high đã có bản sửa.
- **Lỗi thường gặp:** Chỉ nhìn điểm. `gosu` có 30 CVE mức high và critical, nhưng không gọi tới đoạn mã nào bị lỗi.
- **Xem:** [chính sách](TESTING_STRATEGY.md#vulnerabilities)
- **Phỏng vấn:** "Điểm nói lỗi nặng ra sao, không nói mình có bị ảnh hưởng không."

### 22.14 Dependency trực tiếp và bắc cầu

- **Là gì:** Trực tiếp là thứ mình khai báo. Bắc cầu là thứ mà thư viện của mình kéo theo.
- **Ở CUN:** HttpClient có lỗ hổng nằm trong `docker-java`, do Testcontainers kéo vào; CUN không hề khai báo nó.
- **Lỗi thường gặp:** Ép phiên bản thư viện bắc cầu mà không test.
- **Xem:** [ngoại lệ của thư viện test](../.github/trivy/test-libraries.yaml)
- **Phỏng vấn:** "Em nâng thư viện trực tiếp; chưa có bản sửa thì ghi ngoại lệ có ngày hết hạn."

### 22.15 Quét secret

- **Là gì:** Tìm mật khẩu, khoá và token trong mã.
- **Ở CUN:** Gitleaks quét cả lịch sử, vì secret đã xoá vẫn nằm trong commit cũ.
- **Lỗi thường gặp:** Xoá secret bằng commit mới rồi coi là xong. Phải thu hồi secret đó.
- **Xem:** [scan-secrets.sh](../.github/scripts/scan-secrets.sh)
- **Phỏng vấn:** "Lộ secret thì việc đầu tiên là thu hồi, không phải sửa lịch sử Git."

### 22.16 Quét image

- **Là gì:** Image chứa cả hệ điều hành, không chỉ mã của mình.
- **Ở CUN:** image đầu tiên có nhiều lỗi high của Alpine dù mã CUN không đổi. `apk upgrade` trong Dockerfile đã sửa.
- **Lỗi thường gặp:** Chỉ quét một lần. Image cũ không đổi, nhưng mỗi ngày có thêm lỗ hổng được công bố.
- **Xem:** [backend/Dockerfile](../backend/Dockerfile)
- **Phỏng vấn:** "Base image cũng là dependency và cũng cần cập nhật."

### 22.17 Dependabot

- **Là gì:** Bot của GitHub mở PR nâng phiên bản.
- **Ở CUN:** mỗi thứ Hai, gom các bản nhỏ vào một PR, chờ 7 ngày sau khi phát hành, không tự merge.
- **Lỗi thường gặp:** Tin rằng nó thấy hết. Nó không thấy image PostgreSQL trong `database.yaml`, Trivy và Gitleaks.
- **Xem:** [Dependabot](DEVELOPMENT_WORKFLOW.md#dependabot)
- **Phỏng vấn:** "Em ghi rõ những gì Dependabot không thấy để cập nhật tay."

### 22.18 Cache dependency

- **Là gì:** Giữ thư viện đã tải để lần sau nhanh hơn.
- **Ở CUN:** cache Maven và npm theo nội dung `pom.xml` và `package-lock.json`. Không cache image hay báo cáo.
- **Lỗi thường gặp:** Cache cả kết quả build hoặc file có mật khẩu.
- **Xem:** [ci.yml](../.github/workflows/ci.yml)
- **Phỏng vấn:** "Cache chỉ để nhanh; xoá cache thì kết quả phải y nguyên."

### 22.19 Testcontainers trong CI

- **Là gì:** Test tự tạo PostgreSQL thật bằng Docker của runner.
- **Ở CUN:** cùng lệnh `mvnw verify` như ở máy cá nhân. Không có Docker thì build đỏ, không bỏ qua.
- **Lỗi thường gặp:** Dùng H2 trong CI cho nhanh, rồi lỗi chỉ hiện ở PostgreSQL thật.
- **Xem:** [mục 20](#20-kiểm-thử-tự-động-m1-10)
- **Phỏng vấn:** "CI và máy em chạy cùng một lệnh và cùng loại database."

### 22.20 Tìm nguyên nhân khi CI đỏ

- **Là gì:** Mở job đỏ, đọc step đỏ đầu tiên, chạy lại đúng lệnh đó ở máy mình.
- **Ở CUN:** mỗi step là một lệnh có trong tài liệu, nên chạy lại được.
- **Lỗi thường gặp:** Bấm chạy lại tới khi xanh.
- **Xem:** [When a check is red](DEVELOPMENT_WORKFLOW.md#ci)
- **Phỏng vấn:** "Em chỉ chạy lại khi lỗi là do mạng; còn lại em tìm nguyên nhân."

### 22.21 Vì sao CI xanh chưa phải là an toàn cho production

- **Là gì:** CI chỉ trả lời những câu đã được hỏi.
- **Ở CUN:** chưa có HTTPS, backup, monitoring, test tải hay kiểm tra phân quyền, vì các phần đó chưa được xây.
- **Lỗi thường gặp:** Nói "đã bảo mật" vì máy quét không báo gì.
- **Xem:** [SECURITY §6](SECURITY.md#6-implemented-baseline)
- **Phỏng vấn:** "Máy quét chỉ biết lỗ hổng đã công bố, không biết lỗi logic của em."

### 22.22 Trình bày CI của CUN khi phỏng vấn

- **Là gì:** Kể theo thứ tự: vấn đề, cách làm, bằng chứng, giới hạn.
- **Ở CUN:** bảy job và một cổng tổng; mỗi cổng đã được làm cho đỏ thật trên GitHub trước khi được tin.
- **Lỗi thường gặp:** Liệt kê tên công cụ mà không nói nó chặn được gì.
- **Xem:** [CI](DEVELOPMENT_WORKFLOW.md#ci)
- **Phỏng vấn:** "Em cố tình làm hỏng từng cổng để chứng minh nó biết đỏ, rồi mới đề nghị bắt buộc."

### 22.23 Phát hiện lỗ hổng khác với khai thác được

- **Là gì:** Máy quét so tên và phiên bản. Khai thác được là khi chương trình thật sự chạy đoạn mã lỗi, và kẻ tấn công chạm tới được.
- **Ở CUN:** Trivy báo 30 CVE cho `gosu`. 29 CVE nằm ở package không có trong file; CVE còn lại ở package `os`, nhưng các hàm bị lỗi không có mặt.
- **Lỗi thường gặp:** Coi "công cụ không thấy" là "an toàn tuyệt đối". `govulncheck` chỉ biết lỗi đã công bố, và có thể bỏ sót lời gọi qua reflection.
- **Xem:** [bằng chứng cho gosu](VULNERABILITY_EXCEPTIONS.md#gosu)
- **Phỏng vấn:** "Em dùng ba cách độc lập và một chương trình đối chứng, vì kết quả 0 chỉ có nghĩa khi công cụ biết báo khác 0."

### 22.24 Danh tính của artifact

- **Là gì:** Tên và tag có thể trỏ sang nội dung khác. Checksum SHA-256 thì gắn với đúng một file.
- **Ở CUN:** ngoại lệ của `gosu` chỉ có hiệu lực với đúng file đã phân tích. Thử thay bằng `gosu` 1.19, cũng build bằng Go 1.24.6: trước đây CI cho qua, giờ CI từ chối.
- **Lỗi thường gặp:** CI báo checksum khác thì chép luôn checksum mới. Làm vậy là bỏ qua bước đánh giá.
- **Xem:** [postgres-image.sha256](../.github/trivy/postgres-image.sha256), [scan-vulnerabilities.sh](../.github/scripts/scan-vulnerabilities.sh)
- **Phỏng vấn:** "Kết quả phân tích thuộc về một file cụ thể, không thuộc về cái tên của nó."

### 22.25 Chấp nhận rủi ro có thời hạn

- **Là gì:** Quyết định có chủ, có lý do và có ngày hết hạn, rằng tạm thời chưa sửa.
- **Ở CUN:** 34 ngoại lệ. Thư viện gốc đã có bản sửa, nhưng `gosu`, image PostgreSQL và `docker-java` chưa phát hành bản chứa bản sửa đó. Tất cả phải đánh giá lại trước M9.
- **Lỗi thường gặp:** Nói "chưa có bản sửa" khi thực ra chỉ là chưa có artifact chứa bản sửa. Hoặc cứ dời ngày hết hạn.
- **Xem:** [VULNERABILITY_EXCEPTIONS](VULNERABILITY_EXCEPTIONS.md)
- **Phỏng vấn:** "Thư viện chỉ dùng khi test có rủi ro khác thư viện chạy trên server, nhưng em vẫn ghi lại và đặt hạn."

### Bài học từ lần làm này

- **Công cụ quét cũng có thể hỏng.** Lần đầu Trivy đọc `pom.xml`, Maven Central trả lỗi 429 vì quá nhiều yêu cầu. Quét các file JAR mà Maven đã tải thì ổn định hơn, và đúng phiên bản thật.
- **Ngoại lệ phải hẹp và có hạn.** Trivy chấp nhận ngoại lệ không có ngày hết hạn, và bỏ qua tên trường viết sai. Script của CUN tự đếm và báo lỗi trong cả hai trường hợp.
- **Phép thử lỗi cũng phải được kiểm tra.** Để giả "không có Docker", lần đầu đặt `DOCKER_HOST` sai. Job vẫn xanh, vì Testcontainers tự tìm lại Docker mặc định và chạy đủ 69 test. Phải dừng hẳn Docker thì mới
  chứng minh được là build đỏ.

**Tự kiểm tra:** `Backend` đỏ thì `Images` hiện trạng thái gì, và vì sao chỉ bắt buộc `Images` thì PR vẫn merge được?

## 23. Nghiệm thu nền tảng (M1-09)

Mục này tổng kết M1. Bằng chứng nằm trong [M1_COMPLETION_REPORT](M1_COMPLETION_REPORT.md).

### 23.1 Môi trường phát triển lặp lại được

- **Là gì:** Người khác, máy khác, làm theo cùng các bước và nhận cùng kết quả.
- **Ở CUN:** phiên bản Java, Node.js, Maven và thư viện đều được ghi trong repo; script kích hoạt chỉ đổi cửa sổ hiện tại.
- **Lỗi thường gặp:** Ghi "cần Java 21" nhưng không ghi bản nào, và không kiểm tra.
- **Xem:** [DEVELOPMENT_ENVIRONMENT](DEVELOPMENT_ENVIRONMENT.md)
- **Phỏng vấn:** "Người mới clone về là chạy được, và điều đó đã được thử, không chỉ được viết ra."

### 23.2 Kiểm tra bằng bản clone mới

- **Là gì:** Lấy code từ GitHub về một thư mục trống rồi chỉ làm theo tài liệu.
- **Ở CUN:** clone sang ổ khác, cache Maven và npm trống. Đây là repo mới, chưa phải hệ điều hành mới.
- **Lỗi thường gặp:** Chép kèm file `.env` hay `node_modules` cho nhanh, nên không chứng minh được gì.
- **Xem:** [báo cáo §7](M1_COMPLETION_REPORT.md#7-fresh-clone)
- **Phỏng vấn:** "Em nói rõ phép thử chứng minh điều gì và chưa chứng minh điều gì."

### 23.3 Clean build

- **Là gì:** Build lại từ đầu, không dùng kết quả cũ.
- **Ở CUN:** `mvnw clean verify` và `npm ci`. `npm ci` xoá `node_modules` và cài đúng theo lock file.
- **Lỗi thường gặp:** Dùng `npm install` trong CI, rồi lock file bị đổi mà không ai biết.
- **Xem:** [backend](../backend/README.md), [frontend](../frontend/README.md)
- **Phỏng vấn:** "File class cũ trong `target` có thể che một lỗi biên dịch."

### 23.4 Configuration drift

- **Là gì:** Cấu hình thật dần khác với điều tài liệu nói.
- **Ở CUN:** tài liệu còn ghi check bắt buộc "chưa bật" khi nó đã bật; dung lượng image cũng đã khác.
- **Lỗi thường gặp:** Chỉ sửa code mà quên tài liệu sở hữu thông tin đó.
- **Xem:** [Required check](DEVELOPMENT_WORKFLOW.md#required-check)
- **Phỏng vấn:** "Mỗi thông tin chỉ nằm ở một nơi, nên em biết phải sửa ở đâu."

### 23.5 Phụ thuộc ẩn vào máy

- **Là gì:** Thứ có sẵn trên máy mình mà tài liệu không nhắc tới.
- **Ở CUN:** mọi bản sao từng dùng tên project Compose `cun`, nên bản thứ hai dùng chung volume với bản đầu và bị sai mật khẩu. Đã sửa, xem [mục 24](#24-danh-tính-của-workspace-m1-091).
- **Lỗi thường gặp:** Thấy "máy em chạy được" là đủ.
- **Xem:** [Which copy owns which data](../infrastructure/README.md#which-copy-owns-which-data)
- **Phỏng vấn:** "CI không thấy lỗi này, vì máy CI không bao giờ có bản sao thứ nhất."

### 23.6 Nghiệm thu tích hợp

- **Là gì:** Kiểm tra các phần khi chạy cùng nhau, theo cách người dùng thấy.
- **Ở CUN:** mở trang thật qua nginx, tắt database rồi tắt backend, xem trang báo gì và có phục hồi không.
- **Lỗi thường gặp:** Mọi unit test xanh rồi kết luận hệ thống chạy.
- **Xem:** [Browser checklist](TESTING_STRATEGY.md#browser-checklist)
- **Phỏng vấn:** "Em thử cả lúc hỏng và lúc phục hồi, không chỉ lúc chạy tốt."

### 23.7 Definition of Done

- **Là gì:** Danh sách điều kiện chung để một việc được gọi là xong.
- **Ở CUN:** có test, tài liệu, review và merge. M1-09 vẫn là IN REVIEW cho tới khi được merge.
- **Lỗi thường gặp:** Coi "code xong" là "xong".
- **Xem:** [Definition of Done](DEVELOPMENT_WORKFLOW.md#definition-of-done)
- **Phỏng vấn:** "Xong nghĩa là người khác kiểm tra được, không phải em thấy ổn."

### 23.8 Quality gate và branch protection

- **Là gì:** Gate trả lời đạt hay không; branch protection bắt buộc phải nghe câu trả lời đó.
- **Ở CUN:** PR thử có một test sai: GitHub báo `BLOCKED`. Sửa test xong thì hết chặn.
- **Lỗi thường gặp:** Có CI nhưng không bắt buộc, nên PR đỏ vẫn merge được.
- **Xem:** [báo cáo §10](M1_COMPLETION_REPORT.md#10-github-actions-and-branch-protection)
- **Phỏng vấn:** "Em chứng minh luật chặn được thật, rồi mới tin nó."

### 23.9 Risk acceptance và technical debt

- **Là gì:** Chấp nhận rủi ro là quyết định có chủ và có hạn. Nợ kỹ thuật là phần chưa làm tốt mà mình biết và ghi lại.
- **Ở CUN:** 34 ngoại lệ bảo mật có ngày hết hạn; kiểm tra trình duyệt còn làm tay tới M8.
- **Lỗi thường gặp:** Không ghi lại, rồi nợ trở thành bất ngờ.
- **Xem:** [báo cáo §14](M1_COMPLETION_REPORT.md#14-technical-debt)
- **Phỏng vấn:** "Em nói được khoản nợ nào, hậu quả gì và khi nào trả."

### 23.10 Sẵn sàng làm nền khác với sẵn sàng production

- **Là gì:** Nền tốt giúp phát triển an toàn. Production còn phải phục vụ người thật.
- **Ở CUN:** M1 chưa có HTTPS, backup, monitoring, giới hạn truy cập hay test tải.
- **Lỗi thường gặp:** Gọi project là "production-ready" vì CI xanh và chạy bằng Docker.
- **Xem:** [báo cáo §13](M1_COMPLETION_REPORT.md#13-known-limitations)
- **Phỏng vấn:** "Hệ thống của em sẵn sàng để xây tính năng, chưa sẵn sàng cho khách hàng."

### Bài học từ lần làm này

- **Test đỏ một lần cũng phải tìm hiểu.** Sau khi database chạy lại, trang vẫn báo lỗi ở một lần thử. Chạy lại nhiều lần cho thấy lần bấm đầu tiên đôi khi vẫn lỗi, và script chỉ bấm một lần rồi chờ. Nguyên nhân sâu trong connection pool chưa được chứng minh, nên báo cáo ghi đúng như vậy.
- **Cổng mở ra đâu cũng quan trọng.** Khi chạy `spring-boot:run`, backend từng nghe trên mọi địa chỉ mạng. Giờ profile `dev` chỉ nghe trên máy này, và có test giữ điều đó.

**Tự kiểm tra:** vì sao trước đây bản clone thứ hai có thể làm mất dữ liệu của bản đầu, dù hai thư mục hoàn toàn khác nhau?

## 24. Danh tính của workspace (M1-09.1)

### 24.1 Tên project Compose

- **Là gì:** Compose nhận ra container, network và volume qua tên project, không qua thư mục.
- **Ở CUN:** trước đây file ghi cứng `name: cun`. Hai bản clone cùng tên nên dùng chung mọi thứ.
- **Lỗi thường gặp:** Nghĩ rằng hai thư mục khác nhau thì database cũng khác nhau.
- **Xem:** [compose.yaml](../infrastructure/compose.yaml)
- **Phỏng vấn:** "Thư mục tách code, còn tên project mới tách dữ liệu."

### 24.2 Danh tính lưu trong file, không trong biến môi trường

- **Là gì:** Biến của terminal mất khi đóng cửa sổ. File thì còn.
- **Ở CUN:** `init-workspace.ps1` ghi tên ngẫu nhiên vào `.env` và tạo file danh tính. Git bỏ qua cả hai, nên bản clone mới chưa có danh tính.
- **Lỗi thường gặp:** Ghi "nhớ đặt biến này" trong tài liệu rồi coi là đã sửa xong.
- **Xem:** [Which copy owns which data](../infrastructure/README.md#which-copy-owns-which-data)
- **Phỏng vấn:** "Em không dựa vào trí nhớ của người dùng để bảo vệ dữ liệu."

### 24.3 Fail safe

- **Là gì:** Thiếu thông tin thì dừng, không đoán.
- **Ở CUN:** `${CUN_PROJECT:?...}` làm Compose dừng khi chưa có danh tính. Không có giá trị mặc định, vì giá trị mặc định chính là lỗi cũ.
- **Lỗi thường gặp:** Dùng `${CUN_PROJECT:-cun}` cho tiện.
- **Xem:** [test-workspaces.ps1](../scripts/test-workspaces.ps1)
- **Phỏng vấn:** "Với thao tác có thể mất dữ liệu, em chọn báo lỗi thay vì đoán."

### 24.4 Thứ tự ưu tiên của cấu hình

- **Là gì:** Compose lấy tên theo thứ tự: `-p`, biến `COMPOSE_PROJECT_NAME`, rồi mới tới `name:` trong file.
- **Ở CUN:** Compose phải tìm thấy file `.env.workspace-<tên>`. Tên lạ thì không có file, nên bị từ chối.
- **Lỗi thường gặp:** Chỉ kiểm tra bằng `config`. Lệnh đó báo lỗi đúng, nhưng `down` với `COMPOSE_PROJECT_NAME` lại bỏ qua lỗi và xoá thật.
- **Xem:** [SECURITY §6](SECURITY.md#6-implemented-baseline)
- **Phỏng vấn:** "Em thử lệnh nguy hiểm thật trên tài nguyên tạm, và nhờ vậy thấy một lỗ hổng mà lệnh chỉ đọc không cho thấy."

### 24.5 Quyền sở hữu volume và reset an toàn

- **Là gì:** Trước khi xoá phải biết chính xác xoá cái gì và nó thuộc về ai.
- **Ở CUN:** `reset-database.ps1` so nhãn của volume, thư mục của container và danh tính, rồi bắt gõ tên project.
- **Lỗi thường gặp:** Thấy `password authentication failed` thì xoá volume. Có thể đó là dữ liệu của bản khác.
- **Xem:** [Empty the database](../infrastructure/README.md#empty-the-database)
- **Phỏng vấn:** "Script của em ngăn nhầm lẫn, không ngăn người cố ý xoá. Em nói rõ giới hạn đó."

### Bài học từ lần làm này

- **Tài liệu không phải là lớp bảo vệ.** M1-09 chỉ hướng dẫn đặt biến môi trường. Mở terminal mới là quay lại lỗi cũ.
- **Test phải chạy trên tài nguyên có thể mất.** Lần chạy đầu, test thật sự xoá mất volume của "bản kia". Đó là volume tạm, nên chỉ mất một phép thử.

**Tự kiểm tra:** vì sao CUN không dùng `cun` làm tên mặc định khi `.env` chưa có `CUN_PROJECT`?

## 25. Tài khoản và phiên đăng nhập (chuẩn bị M2)

**Chưa có gì trong bảng này chạy thật**, trừ dòng ghi "đã có". Kế hoạch: [M2_PLAN.md](M2_PLAN.md). Nền tảng: [phần 4](#4-session-jwt-và-csrf-m2), [phần 5](#5-authentication-role-và-ownership-m2m3), [phần 12](#12-reset-mật-khẩu-an-toàn-m2).

| Khái niệm | Nói ngắn gọn | Dùng ở CUN | Trạng thái |
|---|---|---|---|
| Authentication và authorization | Bạn là ai; bạn được làm gì | Login xác định tài khoản; role và chủ sở hữu quyết định quyền | M2-03, M2-04 |
| Security filter chain | Chuỗi bộ lọc chạy trước controller | Từ chối mọi request chưa được liệt kê | Đã có; luật theo role ở M2-04 |
| Session phía server | Trình duyệt chỉ giữ một mã ngẫu nhiên | Khoá tài khoản có hiệu lực ngay | M2-03 |
| Spring Session JDBC | Lưu session trong PostgreSQL | Deploy lại không làm mất đăng nhập, không cần Redis | M2-03 |
| Session fixation | Kẻ xấu đặt sẵn mã session cho nạn nhân | Đổi mã khi đăng nhập | M2-03 |
| CSRF và CORS | CSRF: trang lạ mượn cookie của bạn để gửi lệnh. CORS: trang lạ có được **đọc** câu trả lời không | Token CSRF trên mọi lệnh thay đổi; CORS tắt vì cùng origin | CSRF đã có; làm mới token ở M2-03 |
| Băm mật khẩu | Hàm chậm có chủ đích, mỗi mật khẩu một salt | bcrypt, đề xuất cost 12 (244 ms trên máy của bạn) | M2-02 |
| RBAC | Quyền theo vai trò | CUSTOMER, SELLER, ADMIN | M2-04 |
| Phân quyền theo đối tượng | Đúng role vẫn chưa đủ | Câu truy vấn địa chỉ luôn kèm chủ sở hữu; của người khác thì 404 | M2-06 |
| Account enumeration | Dò xem email nào có tài khoản | Lỗi login và phản hồi reset giống nhau | M2-03, M2-05 |
| Rate limiting | Giới hạn số lần thử | nginx theo IP, PostgreSQL theo tài khoản | M2-02, M2-03 |
| Vòng đời token | Tạo, lưu hash, dùng một lần, hết hạn | Liên kết reset 30 phút | M2-05 |
| Transaction khi chạy song song | Kiểm tra và thay đổi phải là một bước | Đếm lần thử, dùng token, chọn địa chỉ mặc định | M2-02 đến M2-06 |
| Audit log | Ai đã làm gì, không sửa được | Ghi cùng transaction với hành động | M2-04 |
| Bảo vệ dữ liệu cá nhân | Không ghi thứ không cần | Log chỉ có ID tài khoản | Một phần đã có; M2-01, M2-07 |
| Vòng đời JPA entity | new, managed, detached, removed | Entity chỉ sống trong transaction vì `open-in-view` tắt; ra ngoài thì đổi thành DTO | M2-01 |

### Bốn điều chỉ thấy khi thử thật

1. **"Cùng transaction" chưa chắc đúng.** Thư viện session tự mở transaction riêng. Transaction chính bị huỷ, nhưng session vẫn đã xoá. Vì vậy CUN đề xuất một số phiên bản trên tài khoản.
2. **Transaction lồng có thể tự làm nghẽn.** Tám yêu cầu, bốn kết nối: mỗi yêu cầu giữ một kết nối và chờ thêm một. Cả tám đều lỗi.
3. **Dữ liệu cá nhân có thể rò ở nơi bạn không viết log.** Hibernate và chính PostgreSQL đều in email khi trùng khoá.
4. **Hai chuỗi trông giống nhau có thể khác nhau.** Chữ "ậ" có hai cách mã hoá Unicode, nên phải chuẩn hoá mật khẩu trước khi băm.

5. **Một quy tắc đúng có thể nằm sai chỗ.** `security_version` chỉ an toàn khi được đọc cùng lúc với hash mật khẩu. Nếu đọc sau khi so mật khẩu, một phiên dùng mật khẩu cũ có thể nhận phiên bản mới.

### Thu hồi logic và xoá vật lý

- **Thu hồi logic**: số phiên bản tăng khi transaction commit. Từ lúc đó session cũ vô giá trị. Đây là phần bảo đảm an toàn.
- **Xoá vật lý**: dòng session được dọn sau. Nếu dọn lỗi, không ai vào được bằng dòng đó.

Request đã qua bước kiểm tra trước khi commit vẫn có thể chạy nốt, và **không có giới hạn trên về thời gian**: nó có thể đang chờ khoá hoặc chờ kết nối. Vì vậy thao tác nhạy cảm phải kiểm tra lại trong chính transaction của nó, dưới khoá.

**Bẫy khi giữ phiên sau đổi mật khẩu:** dùng đúng số mà `UPDATE ... RETURNING` trả về. Nếu đọc lại số hiện tại, phiên có thể nhận nhầm số của một lần khoá tài khoản vừa xảy ra, và sống sót qua lần khoá đó.

### Kiểm tra rò dữ liệu bằng giá trị mồi (canary)

Gửi một giá trị giả, duy nhất vào hệ thống rồi tìm nó trong mọi log. Chỉ thấy "không có" là chưa đủ: log có thể đang tắt. Mỗi phép tìm cần thêm một dấu hiệu **phải có**, ví dụ tên ràng buộc. Khi chuẩn bị M2, một phép thử đã báo "không có" chỉ vì database chưa hề khởi động.

### Ký tự và byte

"ế" là một ký tự nhưng ba byte UTF-8. Mức tối thiểu đếm ký tự, vì con người nhớ ký tự. Mức tối đa đếm byte, vì bcrypt chỉ nhận 72 byte.

**Tự kiểm tra:** vì sao đếm lần thử **trước** khi so mật khẩu lại an toàn hơn đếm sau?

## 26. Bảng tài khoản và log an toàn (M2-01)

**Đã chạy thật:** hai bảng, quyền, entity, repository, hai cấu hình log và test. **Chưa có:** đăng ký, băm mật khẩu, đăng nhập, phiên. Mỗi mục có câu hỏi phỏng vấn kèm câu trả lời; hãy thử tự trả lời trước.

### 26.1 Identity and Access Management (IAM)

- **Là gì:** quản lý ai có tài khoản, họ chứng minh mình là ai, và được làm gì.
- **Vì sao CUN dùng:** một người có thể vừa mua vừa bán, nên tài khoản và vai trò nằm ở hai bảng.
- **Đánh đổi:** tự làm thì hiểu rõ và ít phụ thuộc, nhưng tự chịu trách nhiệm về bảo mật. Dịch vụ như Keycloak làm sẵn nhiều thứ, đổi lại phải vận hành thêm một hệ thống.
- **Hỏi:** "Authentication khác authorization thế nào?" **Đáp:** "Một bên xác định bạn là ai, một bên quyết định bạn được làm gì. Ở CUN, `user_account` phục vụ bên đầu, `user_role` phục vụ bên sau. Hiện mới có dữ liệu, chưa có luồng nào."

### 26.2 Ràng buộc database và kiểm tra trong ứng dụng

- **Là gì:** ứng dụng kiểm tra để báo lỗi dễ hiểu. Database kiểm tra để dữ liệu sai không bao giờ tồn tại.
- **Vì sao CUN dùng cả hai:** hai request chạy cùng lúc đều có thể thấy "email chưa có". Chỉ `UNIQUE` mới chặn được một trong hai.
- **Đánh đổi:** quy tắc nằm ở hai nơi, đổi thì phải đổi cả hai và cần migration. Vì vậy database chỉ giữ quy tắc luôn đúng.
- **Hỏi:** "Đã validate ở Java, sao còn cần CHECK?" **Đáp:** "Java chỉ bảo vệ đường đi qua Java. Script, migration hay một lỗi lập trình đều đi vòng qua được. Xem [V2](../backend/src/main/resources/db/migration/V2__create_user_accounts.sql)."

### 26.3 Email duy nhất sau khi chuẩn hoá

- **Là gì:** đưa mọi cách viết về một dạng rồi mới so sánh: `An@Example.test` và `an@example.test` là một.
- **Vì sao CUN dùng:** cột chỉ nhận chữ thường, ASCII, không khoảng trắng, nên một `UNIQUE` thường là đủ.
- **Đánh đổi:** index trên `lower(email)` giữ được cách viết gốc, nhưng mọi truy vấn phải nhớ gọi `lower()`. Cách của CUN báo lỗi ngay khi quên chuẩn hoá, và không nhận email có dấu.
- **Hỏi:** "Làm sao chống trùng email không phân biệt hoa thường?" **Đáp:** "Em lưu dạng chuẩn, để `CHECK` từ chối dạng khác, rồi dùng `UNIQUE`. Quên chuẩn hoá thì thành lỗi, không thành tài khoản thứ hai."

### 26.4 UUID v4 và v7

- **Là gì:** v4 gần như ngẫu nhiên hoàn toàn. v7 bắt đầu bằng thời gian, phần còn lại ngẫu nhiên.
- **Vì sao CUN dùng v7:** dòng mới nằm gần nhau trong index, nên ghi nhanh hơn khi bảng lớn.
- **Đánh đổi:** v7 để lộ thời điểm tạo. Vì vậy ID không phải bí mật; token reset mật khẩu phải là chuỗi ngẫu nhiên riêng.
- **Hỏi:** "Dùng UUID thì có cần kiểm tra chủ sở hữu không?" **Đáp:** "Có. ID khó đoán không phải là phân quyền; nó vẫn có thể lộ qua link hoặc log."

### 26.5 Vòng đời JPA entity

- **Là gì:** *new* (vừa `new`), *managed* (Hibernate theo dõi), *detached* (transaction đã xong), *removed*.
- **Vì sao CUN quan tâm:** entity đang managed thì mọi thay đổi tự được ghi khi commit, không cần gọi `save`.
- **Đánh đổi:** tiện, nhưng Hibernate ghi lại **mọi cột được phép sửa**, kể cả giá trị cũ đã đọc từ trước. Xem 26.19 đến 26.24.
- **Hỏi:** "Vì sao `hashCode` của entity trả về hằng số?" **Đáp:** "ID chỉ xuất hiện lúc lưu. Nếu tính hash theo ID, một entity đã nằm trong `HashSet` sẽ không tìm lại được. Test `accountsAreEqualByIdOnly` kiểm tra điều đó."

### 26.6 Repository pattern

- **Là gì:** một interface để lấy và lưu entity, che đi SQL.
- **Vì sao CUN dùng:** [UserAccountRepository](../backend/src/main/java/com/cun/ecommerce/identity/internal/persistence/UserAccountRepository.java) chỉ có ba phương thức, và dùng `insert()` thay cho `save()`. Nó kế thừa `Repository`, không phải `JpaRepository`.
- **Đánh đổi:** cần thêm phương thức thì phải viết ra. Đổi lại, không ai vô tình gọi `deleteAll()` hoặc `findAll()`.
- **Hỏi:** "Sao không dùng `JpaRepository` cho nhanh?" **Đáp:** "Nó mang theo hơn hai mươi phương thức, có cả xoá. Database của em không cho xoá tài khoản, nên interface cũng không nên hứa điều đó."

### 26.7 Quan hệ giữa các entity

- **Là gì:** cách ánh xạ khoá ngoại sang Java: `@OneToMany`, `@ManyToOne`, hoặc `@ElementCollection` cho giá trị đơn giản.
- **Vì sao CUN dùng `@ElementCollection`:** vai trò chỉ là một giá trị thuộc về tài khoản, không có ID riêng.
- **Đánh đổi:** ít code hơn, nhưng không ánh xạ được `created_at` của `user_role`. Khi cần đọc cột đó thì phải đổi thành entity.
- **Hỏi:** "N+1 là gì và em tránh ở đây ra sao?" **Đáp:** "Một câu lấy danh sách, rồi thêm một câu cho mỗi dòng. Vai trò được nạp lười, và `@EntityGraph` nạp chúng trong cùng một câu khi tìm tài khoản."

### 26.8 Lưu enum

- **Là gì:** lưu theo tên (`STRING`) hoặc theo số thứ tự (`ORDINAL`).
- **Vì sao CUN lưu tên trong cột `text` kèm `CHECK`:** đọc được bằng mắt, và chèn giá trị mới vào giữa enum không làm hỏng dữ liệu cũ.
- **Đánh đổi:** thêm giá trị phải sửa cả Java lẫn migration. Kiểu enum của PostgreSQL gọn hơn nhưng khó bỏ một giá trị.
- **Hỏi:** "`ORDINAL` nguy hiểm ở đâu?" **Đáp:** "Đổi thứ tự trong Java là đổi nghĩa của mọi dòng đã lưu, mà không có lỗi nào báo."

### 26.9 Flyway migration

- **Là gì:** mỗi thay đổi schema là một file SQL có số, chạy đúng một lần theo thứ tự.
- **Vì sao CUN dùng:** máy của bạn, CI và production có cùng schema. Test nâng cấp từ V1 lên V2 rồi chạy lại để chắc rằng lần hai không làm gì.
- **Đánh đổi:** không sửa được file đã merge; sai thì viết file mới. Không có nút quay lui tự động.
- **Hỏi:** "Phát hiện lỗi trong V2 sau khi merge thì làm gì?" **Đáp:** "Viết V3. Sửa V2 sẽ làm sai checksum trên mọi database đã chạy nó."

### 26.10 Hibernate kiểm tra schema

- **Là gì:** `ddl-auto=validate` so entity với bảng lúc khởi động và dừng nếu lệch.
- **Vì sao CUN dùng:** Flyway là nơi duy nhất thay đổi schema. Hibernate chỉ kiểm tra.
- **Đánh đổi:** nó thấy thiếu cột và sai kiểu, nhưng **không** thấy thiếu `CHECK`, `UNIQUE` hay quyền. Vì vậy cần [AccountSchemaTests](../backend/src/test/java/com/cun/ecommerce/identity/AccountSchemaTests.java).
- **Hỏi:** "Sao không để `update` cho tiện?" **Đáp:** "Nó đoán thay đổi, không biết đổi tên cột, và cần quyền tạo bảng mà ứng dụng không nên có."

### 26.11 Quyền tối thiểu

- **Là gì:** mỗi role chỉ có đúng quyền cần dùng.
- **Vì sao CUN dùng:** `cun_app` được `INSERT`, `UPDATE` trên tài khoản, chỉ `INSERT` trên vai trò, và không được `DELETE`.
- **Đánh đổi:** mỗi bảng mới phải nhớ cấp quyền. Quên thì lỗi ngay, còn cấp thừa thì im lặng, nên test so **toàn bộ** danh sách quyền.
- **Hỏi:** "SQL injection vào ứng dụng thì mất gì?" **Đáp:** "Kẻ tấn công vẫn đọc được bảng và tự thêm vai trò ADMIN, vì ứng dụng có quyền đó. Nhưng không xoá được tài khoản hay bảng. Quyền tối thiểu giảm thiệt hại, không thay cho tham số hoá SQL."

### 26.12 Security version

- **Là gì:** một số trên tài khoản. Phiên nhớ số lúc đăng nhập; số thay đổi thì phiên cũ hết giá trị.
- **Vì sao CUN dùng:** đổi mật khẩu có thể kết thúc mọi phiên ngay trong cùng transaction.
- **Đánh đổi:** mỗi request phải đọc tài khoản. **Hiện chỉ có cột**; việc so sánh nằm ở M2-03.
- **Hỏi:** "Nó khác `@Version` của JPA thế nào?" **Đáp:** "`@Version` tăng mỗi lần lưu để phát hiện hai người cùng sửa. `security_version` chỉ tăng khi cần thu hồi phiên. Dùng chung thì đổi tên hiển thị cũng làm người dùng bị đăng xuất."

### 26.13 Chi tiết lỗi trong JDBC

- **Là gì:** lỗi của PostgreSQL có câu chính và phần chi tiết. Phần chi tiết chứa dữ liệu: `Key (email)=(...)`.
- **Vì sao CUN tắt bằng `logServerErrorDetail=false`:** Hibernate tự ghi lỗi trước khi code của CUN kịp xử lý.
- **Đánh đổi:** khó gỡ lỗi hơn một chút, vì không thấy giá trị nào bị trùng. Tên ràng buộc, SQLState và mã request vẫn còn.
- **Hỏi:** "Sao không lọc email trong log bằng regex?" **Đáp:** "Regex chỉ thấy dạng em đã nghĩ ra. Không ghi ngay từ đầu thì không cần đoán."

### 26.14 Log của PostgreSQL

- **Là gì:** server có log riêng, độc lập với log của ứng dụng.
- **Vì sao CUN đặt `log_error_verbosity=terse`:** sửa phía Java không ảnh hưởng tới log này.
- **Đánh đổi:** mất cả `HINT` và `CONTEXT`. Và nó **không** che được sai kiểu: `CAST('abc' AS uuid)` in giá trị ngay trong câu chính.
- **Hỏi:** "Bật hai cấu hình là hết rò dữ liệu?" **Đáp:** "Không. Em có một test chứng minh giới hạn đó, và quy tắc đi kèm là đổi kiểu trong Java trước khi gọi SQL."

### 26.15 Canary test

- **Là gì:** gửi một giá trị giả, duy nhất, rồi tìm nó ở mọi nơi nó không được xuất hiện.
- **Vì sao CUN dùng:** [PersonalDataInLogsTests](../backend/src/test/java/com/cun/ecommerce/identity/PersonalDataInLogsTests.java) tìm trong câu trả lời, log ứng dụng và log PostgreSQL.
- **Đánh đổi:** chậm, vì phải khởi động ứng dụng ở tiến trình riêng, và chỉ chứng minh cho những đường đã thử.
- **Hỏi:** "Không tìm thấy giá trị, làm sao biết test có tác dụng?" **Đáp:** "Em bắt buộc phải thấy tên ràng buộc và mã request trong cùng log đó, rồi bỏ từng cấu hình để thấy giá trị xuất hiện lại."

### 26.16 Negative test

- **Là gì:** chứng minh điều sai bị từ chối, và chứng minh test biết báo lỗi khi lớp bảo vệ mất.
- **Vì sao CUN dùng:** mỗi ràng buộc được thử với một dòng sai. Sau đó test bỏ đúng ràng buộc đó và gửi lại: lần này phải được nhận.
- **Đánh đổi:** nhiều test hơn. Đổi lại, một dòng bị từ chối vì lý do khác không còn được tính là đạt.
- **Hỏi:** "Coverage 100% đã đủ chưa?" **Đáp:** "Chưa. Coverage nói dòng code đã chạy, không nói test sẽ đỏ khi dòng đó sai."

### 26.17 Ranh giới trong modular monolith

- **Là gì:** một ứng dụng, nhiều module, mỗi module giấu phần bên trong.
- **Vì sao CUN dùng:** mọi thứ của `identity` nằm trong `internal`. Module khác chạm vào là build đỏ.
- **Đánh đổi:** `identity` chưa có API công khai, vì chưa ai cần. Tạo sẵn thì phải đoán, mà đoán sai thì phải sửa ở nhiều nơi.
- **Hỏi:** "Hai class đều `public`, sao module khác không dùng được?" **Đáp:** "`public` của Java không biết module. Spring Modulith đọc class đã biên dịch và kiểm tra package. Nó không đọc SQL, nên phần đó vẫn cần review."

### 26.18 Bảo vệ hash mật khẩu và dữ liệu cá nhân

- **Là gì:** hash vẫn là dữ liệu nhạy cảm, vì có thể đoán thử ngoại tuyến.
- **Vì sao CUN làm vậy:** `toString()` của [UserAccount](../backend/src/main/java/com/cun/ecommerce/identity/internal/domain/UserAccount.java) chỉ có ID, entity không ra khỏi module, và database từ chối giá trị không có dạng `{tên}giá-trị`.
- **Đánh đổi:** log ít thông tin hơn; phải tra theo ID. `CHECK` chỉ xem định dạng: `{bcrypt}matkhau` vẫn lọt qua. Băm đúng là việc của M2-02.
- **Hỏi:** "Lombok `@Data` trên entity có vấn đề gì?" **Đáp:** "Nó sinh `toString()` in mọi trường, gồm cả hash, và `equals` theo mọi trường. Một dòng log vô ý là đủ để rò."

### 26.19 Dirty checking của Hibernate

- **Là gì:** lúc đọc, Hibernate giữ một bản chụp. Lúc commit, nó so object với bản chụp; có khác biệt thì sinh `UPDATE`.
- **Ở CUN:** chỉ đổi tên hiển thị, nhưng câu lệnh thật từng là `update user_account set display_name=?, password_hash=?, status=?, ...`. Mọi cột được phép sửa đều bị ghi lại.
- **Đánh đổi:** một câu SQL dùng chung cho mọi thay đổi thì đơn giản và dễ cache. `@DynamicUpdate` chỉ ghi cột đã đổi, nhưng không cứu được trường hợp merge ở mục sau.
- **Hỏi:** "Không gọi `save` thì có ghi xuống database không?" **Đáp:** "Có, nếu entity đang managed và transaction commit."

### 26.20 Managed và detached entity

- **Là gì:** managed thì Hibernate đang theo dõi. Detached là object còn lại sau khi transaction kết thúc.
- **Ở CUN:** `findByEmail` ngoài transaction trả về object detached. `save()` của Spring Data gọi `merge`: đọc dòng mới nhất, rồi **chép mọi giá trị của object cũ đè lên**. Vì vậy repository không có `save()`.
- **Đánh đổi:** muốn sửa thì phải đọc và sửa trong cùng transaction. Đổi lại, không ai gửi được một bản cũ vào database.
- **Hỏi:** "`@DynamicUpdate` có chặn được lỗi này không?" **Đáp:** "Không. Sau khi merge chép đè, Hibernate thấy hash cũ khác hash mới và coi đó là thay đổi thật."

### 26.21 Lost update

- **Là gì:** hai người cùng đọc, cùng ghi; người ghi sau xoá mất thay đổi của người trước mà không biết.
- **Ở CUN:** A đọc tài khoản. B khoá tài khoản. A lưu tên mới, và tài khoản **tự mở khoá**. [StaleAccountTests](../backend/src/test/java/com/cun/ecommerce/identity/StaleAccountTests.java) dựng lại đúng thứ tự đó.
- **Đánh đổi:** tên hiển thị vẫn có thể bị ghi đè như vậy. CUN chấp nhận, vì hậu quả chỉ là một cái tên.
- **Hỏi:** "Làm sao test lỗi này mà không dùng `sleep`?" **Đáp:** "Em cho transaction thứ hai chạy trọn vẹn, trên kết nối riêng, nằm giữa hai dòng lệnh của transaction đầu."

### 26.22 Vì sao `updatable = false` bảo vệ được

- **Là gì:** cột đó có mặt trong `INSERT` nhưng không bao giờ có trong `UPDATE` do Hibernate sinh ra.
- **Ở CUN:** `password_hash`, `status`, `security_version` trong [UserAccount](../backend/src/main/java/com/cun/ecommerce/identity/internal/domain/UserAccount.java). Tập vai trò dùng `@Immutable`, vì nó nằm ở bảng khác.
- **Đánh đổi:** gán giá trị mới trong Java sẽ bị **bỏ qua mà không báo lỗi**. Vì vậy các trường này không có setter.
- **Hỏi:** "Object cũ trong bộ nhớ có tự cập nhật không?" **Đáp:** "Không. Database an toàn, nhưng object vẫn giữ giá trị cũ. Thao tác nhạy cảm phải đọc lại dưới khoá."

### 26.23 `security_version` không phải optimistic locking

- **Là gì:** optimistic locking (`@Version`) làm lần ghi sau **thất bại** nếu dòng đã đổi. `security_version` làm **phiên đăng nhập cũ** hết giá trị.
- **Ở CUN:** dùng chung thì hoặc đổi tên cũng đăng xuất người dùng, hoặc Hibernate tự tăng số và phá quy tắc V1 trong [M2_PLAN](M2_PLAN.md#4-sessions-and-authorization).
- **Đánh đổi:** CUN chưa có optimistic locking cho tài khoản, nên hai lần sửa tên cùng lúc thì lần sau thắng.
- **Hỏi:** "Vậy khi nào cần `@Version`?" **Đáp:** "Khi hai người sửa cùng một dữ liệu và người sau phải biết. Sản phẩm của shop ở M3 là ví dụ."

### 26.24 Câu SQL riêng cho trạng thái nhạy cảm

- **Là gì:** một câu `UPDATE` chỉ chạm đúng cột cần đổi, kèm điều kiện.
- **Ở CUN:** `UPDATE user_account SET password_hash = ?, security_version = security_version + 1 WHERE id = ? AND status = 'ACTIVE'`. Phép cộng chạy trong database, nên hai lần đổi song song vẫn ra hai số khác nhau. Code thật có từ M2-05 (đặt lại) và M2-06 (đổi mật khẩu).
- **Đánh đổi:** Hibernate không biết câu này đã chạy, nên object đã nạp bị cũ, và phải tự đặt `updated_at`.
- **Hỏi:** "Sao không đọc lên, cộng một rồi lưu?" **Đáp:** "Hai request cùng đọc số 3 sẽ cùng ghi số 4. Một lần thu hồi biến mất."

### Bài học từ lần làm này

- **Test đạt chưa chắc đã hỏi đủ.** Test cũ kiểm tra `security_version` không bị ghi đè, nhưng không nhìn hash và trạng thái ngay bên cạnh. Review tìm ra điều đó.
- **Database là lớp cuối, không phải lớp duy nhất.** Nó từ chối đúng, nhưng thông báo của nó không dành cho người dùng.
- **Hai tài liệu nói khác nhau là một lỗi.** Một file ghi `lower(email)`, file kia ghi `UNIQUE` thường. Phải chọn một và ghi lý do.

**Tự kiểm tra:** nếu bỏ `updatable = false` ở `security_version`, tình huống nào làm một phiên đã bị thu hồi dùng lại được?

---

## 27. Đăng ký tài khoản (M2-02)

**Đã có:** đăng ký, chính sách mật khẩu, giới hạn, tài liệu API. **Chưa có:** đăng nhập, phiên, đặt lại mật khẩu, màn hình. Luồng đầy đủ: [M2_PLAN.md](M2_PLAN.md#registration).

### 27.1 Controller, service và repository

- **Là gì:** ba lớp với ba trách nhiệm: nói chuyện HTTP, quyết định nghiệp vụ, nói chuyện với database.
- **CUN áp dụng:** [RegistrationController](../backend/src/main/java/com/cun/ecommerce/identity/internal/web/RegistrationController.java) chỉ đổi request thành lời gọi và kết quả thành 201. [RegistrationService](../backend/src/main/java/com/cun/ecommerce/identity/internal/application/RegistrationService.java) quyết định thứ tự đếm, băm, lưu. Đổi thứ tự không phải sửa phần HTTP.
- **Đánh đổi:** thêm vài class cho một việc nhỏ. Đáng, vì mỗi lớp test được riêng.
- **Hỏi:** "Sao không băm mật khẩu ngay trong controller?" **Đáp:** "Vì đó là quy tắc nghiệp vụ. Nơi khác cần tạo tài khoản sẽ phải chép lại, và bản chép có thể quên một bước."

### 27.2 DTO và mass assignment

- **Là gì:** DTO là kiểu dữ liệu riêng cho request. Mass assignment là lỗi khi client gửi thêm trường và server vô tình ghi luôn.
- **CUN áp dụng:** [RegisterRequest](../backend/src/main/java/com/cun/ecommerce/identity/internal/web/RegisterRequest.java) không có trường `role`, `status` hay `id`. Client gửi `"role":"ADMIN"` thì không có chỗ nào nhận.
- **Đánh đổi:** phải viết thêm kiểu và đổi qua lại giữa DTO và entity.
- **Hỏi:** "Sao không nhận thẳng entity rồi xoá trường role?" **Đáp:** "Đó là danh sách cấm. Thêm một cột nhạy cảm mới mà quên cập nhật là thành lỗ hổng. DTO là danh sách cho phép."

### 27.3 Bean Validation

- **Là gì:** khai báo quy tắc bằng annotation trên dữ liệu vào, framework kiểm tra trước khi vào controller.
- **CUN áp dụng:** [RegisterRequest](../backend/src/main/java/com/cun/ecommerce/identity/internal/web/RegisterRequest.java) dùng `@Size`, `@Pattern`, và một annotation riêng cho mật khẩu vì quy tắc đó cần cả email. Mọi lỗi được trả về cùng lúc.
- **Đánh đổi:** quy tắc cần database, như email trùng, không đặt ở đây được.
- **Hỏi:** "Đã có CHECK trong database, sao còn validation?" **Đáp:** "Validation cho người dùng thông báo rõ và chặn trước khi tốn CPU. CHECK giữ đúng cả khi code sai."

### 27.4 Chuẩn hoá Unicode

- **Là gì:** cùng chữ "ế" có thể là một ký tự (NFC) hoặc ba ký tự ghép (NFD). Mắt thấy giống nhau, byte khác nhau.
- **CUN áp dụng:** [PasswordPolicy](../backend/src/main/java/com/cun/ecommerce/identity/internal/application/PasswordPolicy.java) đổi sang NFC một lần, trước mọi bước. Bàn phím khác nhau vẫn cho cùng một hash.
- **Đánh đổi:** phải làm y hệt ở đăng nhập, đổi và đặt lại mật khẩu (**chưa có**, M2-03 trở đi). Quên một chỗ là người dùng không vào được.
- **Hỏi:** "Sao email không dùng cách này?" **Đáp:** "Email của CUN chỉ nhận ASCII. Chỉ đổi A–Z sang chữ thường, vì `toLowerCase()` còn đổi ký hiệu Kelvin thành "k", tức thành địa chỉ của người khác."

### 27.5 Code point và byte UTF-8

- **Là gì:** code point là một ký tự Unicode; UTF-8 lưu nó bằng 1 đến 4 byte. `length()` của Java đếm kiểu thứ ba.
- **CUN áp dụng:** ít nhất 15 **code point**, nhiều nhất 72 **byte**. 24 chữ "ế" đã đủ 72 byte; 18 emoji cũng vậy.
- **Đánh đổi:** thông báo chỉ nói "quá dài", vì con số phụ thuộc vào từng chữ.
- **Hỏi:** "`"😀".length()` bằng mấy?" **Đáp:** "Bằng 2, vì Java đếm đơn vị UTF-16. Dùng `codePointCount`."

### 27.6 Hashing và encryption

- **Là gì:** mã hoá thì giải lại được nếu có khoá. Băm thì không có đường ngược.
- **CUN áp dụng:** CUN chỉ cần biết mật khẩu nhập vào có khớp không, nên không cần đọc lại nó.
- **Đánh đổi:** quên mật khẩu thì không gửi lại được, chỉ đặt mới (M2-05, **chưa có**).
- **Hỏi:** "Sao không mã hoá mật khẩu bằng AES?" **Đáp:** "Ai lấy được khoá sẽ đọc được mọi mật khẩu. Với hash, họ phải đoán từng cái."

### 27.7 Salt và cost của bcrypt

- **Là gì:** salt là giá trị ngẫu nhiên lưu kèm hash; cost quyết định số vòng tính, tăng 1 là gấp đôi thời gian.
- **CUN áp dụng:** [PasswordHasher](../backend/src/main/java/com/cun/ecommerce/identity/internal/application/PasswordHasher.java) dùng cost 12. Hai người cùng mật khẩu có hai hash khác nhau, nên bảng tính sẵn vô dụng.
- **Đánh đổi:** mỗi lần tính chiếm một nhân CPU khoảng 230 ms trên máy của bạn. bcrypt chỉ đọc 72 byte.
- **Hỏi:** "Sao không dùng SHA-256 có salt?" **Đáp:** "Nó quá nhanh: GPU thử hàng tỉ lần mỗi giây. bcrypt chậm có chủ đích."

### 27.8 DelegatingPasswordEncoder

- **Là gì:** encoder đọc tiền tố như `{bcrypt}` để chọn thuật toán.
- **CUN áp dụng:** sau này đổi sang Argon2id mà hash cũ vẫn dùng được. [PasswordHasher](../backend/src/main/java/com/cun/ecommerce/identity/internal/application/PasswordHasher.java) coi tiền tố lạ là "không khớp" thay vì ném exception.
- **Đánh đổi:** tiền tố làm lộ tên thuật toán, nhưng định dạng của bcrypt vốn đã lộ.
- **Hỏi:** "`{noop}` là gì, có dùng không?" **Đáp:** "Là lưu mật khẩu nguyên văn, chỉ để thử. CUN không đăng ký encoder này và database cũng từ chối."

### 27.9 Danh sách mật khẩu phổ biến

- **Là gì:** so mật khẩu với những cái hay bị đoán.
- **CUN áp dụng:** [PasswordPolicy](../backend/src/main/java/com/cun/ecommerce/identity/internal/application/PasswordPolicy.java) so cả chuỗi với 341 mục đủ dài từ SecLists, một danh sách viết tay, và mẫu bàn phím. Không gửi gì ra ngoài.
- **Đánh đổi:** danh sách nhỏ, không biết mọi mật khẩu đã lộ. Dịch vụ ngoài biết nhiều hơn nhưng thêm một phụ thuộc.
- **Hỏi:** "Sao không bắt có chữ hoa, số và ký hiệu?" **Đáp:** "Người dùng sẽ đặt `Password1!`. Độ dài và danh sách chặn có ích hơn; NIST cũng khuyên vậy."

### 27.10 Đăng ký nguyên tử

- **Là gì:** tài khoản và vai trò cùng được lưu, hoặc không có gì được lưu.
- **CUN áp dụng:** [AccountInsertionImpl](../backend/src/main/java/com/cun/ecommerce/identity/internal/persistence/AccountInsertionImpl.java) ghi cả hai trong một transaction. Test làm hỏng bước ghi vai trò và kiểm tra không còn tài khoản mồ côi.
- **Đánh đổi:** giữ connection lâu hơn một câu lệnh, nhưng chỉ vài mili giây.
- **Hỏi:** "Nếu lỗi ở giữa thì sao?" **Đáp:** "Rollback cả hai. Lượt đếm giới hạn vẫn giữ, vì nó đã commit riêng trước đó."

### 27.11 Unique constraint khi ghi song song

- **Là gì:** database bảo đảm một giá trị chỉ có một dòng, dù nhiều request đến cùng lúc.
- **CUN áp dụng:** CUN không hỏi "email đã có chưa?" trước khi ghi. Mười request cùng lúc cho đúng một 201 và chín 409.
- **Đánh đổi:** request trùng vẫn tốn một lần bcrypt.
- **Hỏi:** "Kiểm tra trước rồi insert có gì sai?" **Đáp:** "Hai request cùng thấy "chưa có" rồi cùng ghi. Đó là race condition; chỉ constraint chặn được."

### 27.12 Ranh giới transaction

- **Là gì:** từ lúc bắt đầu đến lúc commit, transaction giữ một connection của pool.
- **CUN áp dụng:** [RegistrationService](../backend/src/main/java/com/cun/ecommerce/identity/internal/application/RegistrationService.java) cố ý không có `@Transactional`: đếm, băm, lưu là ba bước. bcrypt chạy khi không giữ connection.
- **Đánh đổi:** không còn "tất cả hoặc không gì" cho cả luồng. Ở đây đó là điều muốn có.
- **Hỏi:** "Đặt `@Transactional` lên cả hàm đăng ký thì sao?" **Đáp:** "Pool có 10 connection sẽ bị 10 lần băm chiếm hết, và lỗi ở cuối sẽ xoá luôn lượt đếm."

### 27.13 INSERT … ON CONFLICT

- **Là gì:** câu lệnh của PostgreSQL: nếu vi phạm đúng constraint được nêu thì làm việc khác thay vì báo lỗi.
- **CUN áp dụng:** [AccountInsertionImpl](../backend/src/main/java/com/cun/ecommerce/identity/internal/persistence/AccountInsertionImpl.java) dùng `DO NOTHING RETURNING id`: không có dòng trả về nghĩa là email đã có. Vì không có lỗi nên cũng không có gì để ghi vào log.
- **Đánh đổi:** là SQL riêng của PostgreSQL, không qua Hibernate.
- **Hỏi:** "Sao phải nêu tên constraint?" **Đáp:** "Nếu không, trùng ID cũng bị báo thành "email đã dùng". Lỗi khác phải vẫn là lỗi."

### 27.14 Giới hạn theo cửa sổ cố định

- **Là gì:** đếm số lần trong một khoảng thời gian; hết khoảng thì đếm lại từ đầu.
- **CUN áp dụng:** [RegistrationLimit](../backend/src/main/java/com/cun/ecommerce/identity/internal/application/RegistrationLimit.java): 10 lần mỗi giờ cho một địa chỉ. Khoảng thời gian bắt đầu ở lần đầu, và lần bị từ chối không kéo dài nó.
- **Đánh đổi:** quanh ranh giới có thể lọt gần gấp đôi. Sliding window chính xác hơn nhưng phải lưu nhiều hơn.
- **Hỏi:** "Nhiều người chung một IP thì sao?" **Đáp:** "Họ chung một giới hạn. Vì vậy số được đặt cao hơn, có `Retry-After`, và chỉnh được bằng cấu hình."

### 27.15 Bộ đếm nguyên tử trong PostgreSQL

- **Là gì:** kiểm tra và tăng số trong cùng một câu lệnh.
- **CUN áp dụng:** [AttemptCounter](../backend/src/main/java/com/cun/ecommerce/identity/internal/persistence/AttemptCounter.java): PostgreSQL khoá dòng, nên 50 request song song nhận 50 lượt khác nhau, và đúng 10 cái qua.
- **Đánh đổi:** mỗi lần đăng ký thêm một lần ghi. Redis nhanh hơn, nhưng là thêm một hệ thống phải vận hành.
- **Hỏi:** "Sao không đọc số, so sánh, rồi ghi lại?" **Đáp:** "Hai request cùng đọc số 9 sẽ cùng qua. Đó là lost update."

### 27.16 Giới hạn độc lập với transaction

- **Là gì:** lượt đếm được commit riêng, không phụ thuộc việc đăng ký có thành công hay không.
- **CUN áp dụng:** [AttemptCounter](../backend/src/main/java/com/cun/ecommerce/identity/internal/persistence/AttemptCounter.java) dùng `Propagation.NEVER`: gọi trong một transaction là báo lỗi ngay, thay vì âm thầm mất lượt đếm khi rollback.
- **Đánh đổi:** phải nhớ gọi nó ở ngoài. Đổi lại, quên là biết liền.
- **Hỏi:** "Sao không dùng `REQUIRES_NEW`?" **Đáp:** "Nó cần connection thứ hai trong khi vẫn giữ cái thứ nhất. Nhiều request cùng lúc có thể chờ nhau mãi."

### 27.17 Reverse proxy đáng tin

- **Là gì:** sau nginx, backend chỉ thấy địa chỉ của nginx. Địa chỉ thật nằm trong `X-Forwarded-For`, mà ai cũng gửi được header đó.
- **CUN áp dụng:** [nginx.conf](../infrastructure/nginx/nginx.conf) luôn ghi đè header. Backend chỉ tin nó trong container, nơi không ai khác tới được; chạy trực tiếp thì bỏ qua.
- **Đánh đổi:** thêm CDN phía trước mà quên cấu hình là mọi người chung một bộ đếm.
- **Hỏi:** "Sao không lấy phần tử đầu của `X-Forwarded-For`?" **Đáp:** "Phần tử đầu do client tự viết. Chỉ tin phần do proxy của mình ghi."

### 27.18 Bảo vệ CPU bằng semaphore

- **Là gì:** semaphore là số vé có hạn: hết vé thì chờ.
- **CUN áp dụng:** [PasswordHasher](../backend/src/main/java/com/cun/ecommerce/identity/internal/application/PasswordHasher.java) cho chạy tối đa bằng số nhân CPU, chờ nhiều nhất 2 giây rồi trả 429. Vé luôn được trả trong `finally`.
- **Đánh đổi:** chỉ tính cho một process. Hai backend thì có gấp đôi vé.
- **Hỏi:** "Đã giới hạn theo IP, sao còn cần?" **Đáp:** "Kẻ tấn công có nhiều IP. Semaphore không quan tâm request đến từ đâu."

### 27.19 409 và 429

- **Là gì:** 409: trái với trạng thái hiện có, gửi lại y hệt vẫn sai. 429: quá nhiều, chờ rồi thử lại.
- **CUN áp dụng:** `EMAIL_TAKEN` là 409. `RATE_LIMITED` là 429 kèm `Retry-After`, và nginx trả đúng cùng định dạng với backend.
- **Đánh đổi:** 409 cho biết email đã có tài khoản. CUN chấp nhận và giới hạn tần suất.
- **Hỏi:** "Làm sao để không lộ email đã tồn tại?" **Đáp:** "Luôn trả lời giống nhau và gửi kết quả qua email. Cần xác thực email, CUN chưa có (cổng PG-1)."

### 27.20 CSRF ở endpoint công khai

- **Là gì:** trang khác khiến trình duyệt của nạn nhân gửi request. Token chứng minh request đến từ trang của mình.
- **CUN áp dụng:** [SecurityConfiguration](../backend/src/main/java/com/cun/ecommerce/config/SecurityConfiguration.java) mở đúng một địa chỉ và một method, nhưng vẫn đòi token. Khách nhận cookie từ bất kỳ `GET` nào, kể cả khi bị 401.
- **Đánh đổi:** client phải gọi một `GET` trước. Đăng ký ít rủi ro hơn vì chưa có phiên, nhưng một quy tắc chung thì khó quên hơn.
- **Hỏi:** "`permitAll()` có tắt CSRF không?" **Đáp:** "Không. Một cái hỏi "ai được vào", một cái hỏi "request từ đâu tới"."

### 27.21 OpenAPI và contract test

- **Là gì:** OpenAPI mô tả API bằng file máy đọc được. Contract test giữ file đó đúng với code.
- **CUN áp dụng:** [OpenApiDocumentTests](../backend/src/test/java/com/cun/ecommerce/OpenApiDocumentTests.java) sinh file, so với [openapi.json](openapi.json), khác là build đỏ. [RegistrationRequestTests](../backend/src/test/java/com/cun/ecommerce/identity/RegistrationRequestTests.java) và [RegistrationTests](../backend/src/test/java/com/cun/ecommerce/identity/RegistrationTests.java) so response thật với file đó.
- **Đánh đổi:** mỗi lần đổi API phải chép file và xem lại khác biệt. Đó chính là mục đích.
- **Hỏi:** "Sao không mở Swagger UI?" **Đáp:** "Không cần cho ai lúc này, và là thêm một thứ có thể lộ. Thư viện chỉ có trong test. Sinh type cho frontend là việc của M2-08, **chưa có**."

### 27.22 Canary cho dữ liệu nhạy cảm

- **Là gì:** đặt giá trị giả, duy nhất, rồi tìm nó ở nơi không được có.
- **CUN áp dụng:** [RegistrationPrivacyTests](../backend/src/test/java/com/cun/ecommerce/identity/RegistrationPrivacyTests.java) và `scripts/test-stack.ps1` tìm email, tên, mật khẩu và hash trong log của backend, Hibernate, PostgreSQL và nginx.
- **Đánh đổi:** chỉ chứng minh cho những luồng đã chạy, không phải cho mọi luồng.
- **Hỏi:** "Không tìm thấy thì chắc chắn an toàn?" **Đáp:** "Chưa. Phải chứng minh log có ghi sự kiện đó, và khi bỏ lớp bảo vệ thì tìm thấy."

### 27.23 HTTP 201 và Location

- **Là gì:** 201 báo đã tạo xong. `Location` chỉ địa chỉ của **đúng thứ vừa tạo**.
- **CUN áp dụng:** đăng ký trả 201 không có `Location`. Trước đó header trỏ tới `/auth/me`, nhưng địa chỉ ấy là "người đang đăng nhập", không phải tài khoản mới.
- **Đánh đổi:** client không có link để đi tiếp. Nó đã có `User` trong body, và bước sau là đăng nhập.
- **Hỏi:** "201 có bắt buộc kèm `Location` không?" **Đáp:** "Không. Header sai còn tệ hơn không có. Địa chỉ giao hàng ở M2-06 có địa chỉ riêng, nên sẽ có `Location`."

### 27.24 Giới hạn kích thước ở proxy và ở ứng dụng

- **Là gì:** nginx chặn trước khi backend tốn gì; backend chặn khi request không đi qua nginx.
- **CUN áp dụng:** cả hai cùng 64 KiB: [nginx.conf](../infrastructure/nginx/nginx.conf) và [RequestBodyLimit](../backend/src/main/java/com/cun/ecommerce/common/RequestBodyLimit.java). Có `Content-Length` thì nginx biết ngay; gửi theo chunk thì phải đếm dần, nên bị giới hạn tần suất trước.
- **Đánh đổi:** một con số ở hai nơi. Test ranh giới ở cả hai giữ chúng khớp nhau. Upload sau này cần giới hạn riêng.
- **Hỏi:** "Có nginx rồi, sao còn chặn ở backend?" **Đáp:** "Chạy dev không có nginx, và cấu hình proxy có thể bị sửa nhầm. Ngược lại `RequestBodyAdvice` chỉ bảo vệ `@RequestBody`, không phải mọi loại request."

### 27.25 HTTP 413 và Problem Details

- **Là gì:** 413 nghĩa là body quá lớn. Problem Details (RFC 9457) là một định dạng JSON chung cho lỗi.
- **CUN áp dụng:** nginx tự viết 413 giống hệt backend, kể cả `requestId`. Mặc định nó trả trang HTML, và frontend không đọc được.
- **Đánh đổi:** nội dung lỗi bị chép vào cấu hình nginx. Test so nguyên văn để hai bên không lệch.
- **Hỏi:** "Gửi lại request bị 413 có ích không?" **Đáp:** "Không, nếu body vẫn vậy. Khác với 429, chờ rồi gửi lại là được."

### 27.26 Jackson tự đổi kiểu

- **Là gì:** mặc định Jackson đổi `12345` thành `"12345"` khi trường Java là `String`.
- **CUN áp dụng:** [JsonConfiguration](../backend/src/main/java/com/cun/ecommerce/config/JsonConfiguration.java) tắt việc đó. Hợp đồng nói chuỗi thì phải là chuỗi; sai kiểu là 400, trước khi đếm và băm.
- **Đánh đổi:** client viết ẩu sẽ gặp lỗi. Đó là điều nên thấy sớm.
- **Hỏi:** "Đổi kiểu tự động có hại gì?" **Đáp:** "`1e20` và `100000000000000000000` là cùng một số nhưng thành hai chuỗi khác nhau. Người dùng có mật khẩu mà không ai từng gõ."

### Bài học từ lần làm này

- **Hai constructor, một lỗi lúc khởi động.** `PasswordHasher` có thêm constructor cho test, và Spring không biết chọn cái nào. Mọi unit test vẫn xanh; chỉ test khởi động ứng dụng thật mới đỏ.
- **Công cụ test có thể sửa dữ liệu của bạn.** Nửa emoji bị thư viện JSON đổi thành "?" trước khi gửi, nên test không hề gửi thứ nó nói. Phải gửi ở dạng `\ud83d`.
- **Xanh trên máy, đỏ trên CI.** Linux chạy các lớp test theo thứ tự khác. Mỗi ứng dụng test giữ 10 connection cho đến hết, nên lớp cuối không còn chỗ. Cách làm đúng là tái hiện thứ tự đó trước, rồi mới sửa; không phải bấm chạy lại.
- **`permitAll` không có nghĩa là không bảo vệ.** Endpoint công khai cần nhiều lớp hơn: nginx, CSRF, kích thước, bộ đếm, CPU.

**Tự kiểm tra:** vì sao đếm trước khi băm, và vì sao lượt đếm không nằm chung transaction với tài khoản?

## 28. Đăng nhập và phiên (M2-03)

**Đã có:** đăng nhập, đăng xuất, "tôi là ai", phiên trong PostgreSQL, giới hạn đăng nhập. **Chưa có:** quy tắc theo role (M2-04), đặt lại mật khẩu (M2-05), đổi mật khẩu (M2-06), màn hình (M2-08). Thiết kế: [M2_PLAN.md](M2_PLAN.md#4-sessions-and-authorization).

Bốn file để đọc theo thứ tự: [SessionController](../backend/src/main/java/com/cun/ecommerce/identity/internal/web/SessionController.java) → [LoginService](../backend/src/main/java/com/cun/ecommerce/identity/internal/application/LoginService.java) → [LoginLimit](../backend/src/main/java/com/cun/ecommerce/identity/internal/application/LoginLimit.java) → [AccountSession](../backend/src/main/java/com/cun/ecommerce/identity/internal/web/AccountSession.java).

### 28.1 Authentication và authorization

- **Là gì:** authentication trả lời "bạn là ai"; authorization trả lời "bạn được làm gì".
- **CUN áp dụng:** `LoginService` xác định tài khoản. `SecurityConfiguration` quyết định địa chỉ nào cần đăng nhập. Thiếu cái đầu là 401, thiếu cái sau là 403.
- **Đánh đổi:** hiện chỉ có "đã đăng nhập hay chưa". Quy tắc theo role đến ở M2-04 (mục 29), chủ sở hữu cùng từng nghiệp vụ.
- **Hỏi:** "Vì sao 401 tên là Unauthorized mà lại nói về authentication?" **Đáp:** "Tên lịch sử của HTTP. Hiểu là "chưa biết bạn là ai"; 403 mới là "biết rồi, nhưng không được"."

### 28.2 Stateful và stateless

- **Là gì:** stateful thì server nhớ ai đang đăng nhập; stateless thì mọi thông tin nằm trong thứ client gửi lên.
- **CUN áp dụng:** stateful, nhưng trạng thái ở PostgreSQL chứ không trong bộ nhớ của Java. Test khởi động một ứng dụng thứ hai và dùng lại phiên của ứng dụng thứ nhất.
- **Đánh đổi:** mỗi request cần đăng nhập phải hỏi database. Đổi lại, thu hồi quyền có hiệu lực ở request kế tiếp.
- **Hỏi:** "Stateful thì có chạy nhiều server được không?" **Đáp:** "Được, nếu trạng thái ở nơi chung. Chỉ session trong RAM mới bị dính vào một server."

### 28.3 Session phía server và JWT

- **Là gì:** session là một mã ngẫu nhiên trỏ tới dữ liệu ở server. JWT là dữ liệu có chữ ký, tự nó đã đủ.
- **CUN áp dụng:** session ([ADR-0006](adr/0006-session-authentication.md)). CUN có một trình duyệt, một backend, một origin.
- **Đánh đổi:** JWT không cần tra cứu, nhưng khoá tài khoản thì JWT vẫn đúng chữ ký tới khi hết hạn. Muốn thu hồi ngay phải có danh sách chặn, tức là lại có trạng thái.
- **Hỏi:** "Khi nào chọn JWT?" **Đáp:** "Khi nhiều dịch vụ độc lập cần kiểm tra danh tính mà không gọi về một nơi, và chấp nhận thu hồi chậm."

### 28.4 Vòng đời của Spring Session JDBC

- **Là gì:** một filter thay `HttpSession` của Tomcat bằng bản lưu trong database.
- **CUN áp dụng:** `request.getSession()` tạo phiên; filter ghi nó **trước khi** câu trả lời được gửi đi; request sau đọc lại theo cookie và cập nhật thời điểm dùng; job mỗi phút xoá phiên hết hạn. Bảng do Flyway tạo ở [V4](../backend/src/main/resources/db/migration/V4__create_sessions.sql), không phải do thư viện.
- **Đánh đổi:** nâng phiên bản thư viện có thể cần migration. Một test so V4 với script trong thư viện để không quên.
- **Hỏi:** "Client nhận 200 mà phiên chưa lưu được không?" **Đáp:** "Không. Lưu lỗi thì client nhận 500 và không có cookie. Có test đổi tên bảng để chứng minh."

### 28.5 SecurityContextRepository

- **Là gì:** nơi Spring Security hỏi "request này là của ai". Mặc định nó cất cả object `SecurityContext` vào session.
- **CUN áp dụng:** [AccountSession](../backend/src/main/java/com/cun/ecommerce/identity/internal/web/AccountSession.java) chỉ cất bốn giá trị: ID, `security_version`, giờ đăng nhập, token CSRF. Tài khoản và role đọc lại từ database.
- **Đánh đổi:** phải tự viết khoảng 40 dòng. Đổi lại không có role cũ trong session.
- **Hỏi:** "Đọc database ở mọi request sao?" **Đáp:** "Chỉ khi có ai hỏi người dùng là ai. Spring gọi `loadContext` lười biếng, nên trang công khai không tốn câu lệnh nào."

### 28.6 Chuỗi filter của Spring Security

- **Là gì:** các bước chạy lần lượt trước controller. Bước nào từ chối thì các bước sau không chạy.
- **CUN áp dụng:** request ID → Spring Session → đọc danh tính → CSRF → phân quyền → controller. Vì CSRF đứng trước phân quyền, `POST /logout` thiếu token là 403 dù bạn là khách.
- **Đánh đổi:** lỗi trong filter không tới được `@RestControllerAdvice`. CUN phải có trang lỗi riêng cùng định dạng.
- **Hỏi:** "Trang lỗi có chạy lại filter không?" **Đáp:** "Có, và đó là một lỗi thật ở task này: database hỏng, trang lỗi lại đọc session, hỏng lần hai, client nhận câu trả lời cụt. Giờ Spring Session bỏ qua lần chạy đó."

### 28.7 HttpOnly, Secure, SameSite và `__Host-`

- **Là gì:** `HttpOnly`: JavaScript không đọc được. `Secure`: chỉ gửi qua HTTPS. `SameSite=Lax`: trang khác gửi `POST` thì không kèm cookie. `__Host-`: trình duyệt chỉ nhận nếu có `Secure`, path `/` và không có domain.
- **CUN áp dụng:** mặc định là `__Host-CUN_SESSION` với đủ cờ. Chỉ profile `local-http` đổi tên và tắt `Secure`. Quên cấu hình ở server thì an toàn, không phải ngược lại.
- **Đánh đổi:** máy local phải bật profile đó. `XSRF-TOKEN` cố ý không có `HttpOnly`, vì JavaScript phải đọc nó.
- **Hỏi:** "`HttpOnly` có chống XSS không?" **Đáp:** "Không. Nó chỉ chặn việc lấy cookie mang đi. Mã độc trong trang vẫn gửi request được ngay tại đó."

### 28.8 CSRF trong SPA

- **Là gì:** server đặt token vào cookie đọc được; JavaScript chép nó sang header. Trang khác không đọc được cookie nên không chép được.
- **CUN áp dụng:** đăng nhập và đăng xuất đều xoá token cũ. Client **luôn** gọi `GET /auth/me` ngay sau đó để nhận token mới. Chỉ header được tính; tham số trên URL thì không, vì URL hay nằm trong log.
- **Đánh đổi:** thêm một request. Đổi lại, token cũ hết giá trị cùng với phiên của nó (mục 28.23).
- **Hỏi:** "Vì sao đăng nhập cũng cần CSRF?" **Đáp:** "Nếu không, trang lạ có thể đăng nhập bạn vào tài khoản của kẻ tấn công, rồi bạn nhập địa chỉ nhà vào đó."

### 28.9 Session fixation và hijacking

- **Là gì:** fixation: kẻ xấu đặt sẵn mã cho nạn nhân rồi chờ họ đăng nhập. Hijacking: lấy trộm mã đang dùng.
- **CUN áp dụng:** đăng nhập luôn tạo phiên **mới hoàn toàn**. Khách không bao giờ có phiên, nên không có gì để đặt sẵn.
- **Đánh đổi:** `changeSessionId()` ngắn hơn, nhưng với Spring Session nó giữ nguyên dòng trong bảng. Một request đang chạy với mã cũ sẽ ghi mã cũ trở lại. Test `runningRequestDoesNotBringAReplacedSessionBack` bắt đúng lỗi này.
- **Hỏi:** "Đổi mã có chống hijacking không?" **Đáp:** "Không. Chống hijacking là việc của HTTPS, `HttpOnly`, không ghi mã vào log, và thời hạn ngắn."

### 28.10 Hết hạn do không dùng và hết hạn tuyệt đối

- **Là gì:** idle đếm từ request cuối; absolute đếm từ lúc đăng nhập.
- **CUN áp dụng:** 30 phút và 12 giờ. Idle do Spring Session lo. Absolute do `AccountSession` so với giờ đăng nhập, request không kéo dài được.
- **Đánh đổi:** người làm việc cả ngày phải đăng nhập lại. Nếu chỉ có idle, kẻ trộm cookie giữ phiên mãi mãi bằng cách gửi request đều đặn.
- **Hỏi:** "Test 12 giờ kiểu gì?" **Đáp:** "Không chờ. Sửa giờ đăng nhập trong bảng thành quá khứ rồi gửi request."

### 28.11 Kết thúc logic và kết thúc vật lý

- **Là gì:** logic: phiên không còn giá trị. Vật lý: dòng trong bảng bị xoá.
- **CUN áp dụng:** đổi `security_version` là kết thúc logic, ngay khi commit. Xoá dòng chỉ là dọn dẹp, chậm hay lỗi cũng không sao.
- **Đánh đổi:** bảng có thể còn dòng vô dụng một lúc.
- **Hỏi:** "Sao không xoá thẳng mọi phiên khi đổi mật khẩu?" **Đáp:** "Spring Session dùng transaction riêng. Đổi mật khẩu bị rollback thì phiên vẫn mất, và tám lần đổi cùng lúc có thể cạn connection."

### 28.12 `security_version` và race condition

- **Là gì:** một số tăng lên mỗi khi quyền thay đổi; phiên giữ số lúc đăng nhập.
- **CUN áp dụng:** băm mất khoảng 0,2 giây, đủ để tài khoản đổi. Nên: đọc hash và version **cùng một câu lệnh**, băm, đọc lại, khác thì từ chối. Phiên mang số **đọc lần đầu**.
- **Đánh đổi:** thêm một câu SELECT.
- **Hỏi:** "Nếu tài khoản đổi ngay sau lần đọc lại?" **Đáp:** "Phiên mang số cũ nên request đầu tiên đã bị từ chối. Nếu lấy số mới nhất thì phiên của mật khẩu cũ sẽ sống tiếp; đó là lỗi cố ý số 2 trong bộ thử."

### 28.13 Dò tài khoản và kênh thời gian

- **Là gì:** lấy thông tin từ câu trả lời khác nhau, hoặc từ thời gian khác nhau.
- **CUN áp dụng:** email lạ và mật khẩu sai trả cùng mã, cùng nội dung, cùng header, và cùng tốn một lần băm. `ACCOUNT_LOCKED` chỉ hiện sau khi mật khẩu đúng.
- **Đánh đổi:** đăng ký vẫn trả 409 cho email đã có, nên việc dò chỉ bị làm chậm chứ chưa hết ([PG-1](RISK_REGISTER.md)).
- **Hỏi:** "Sao CI không đo thời gian?" **Đáp:** "Máy CI chạy nhanh chậm thất thường. Test đếm số lần băm và băm với cái gì; đó mới là nguyên nhân."

### 28.14 Dummy bcrypt

- **Là gì:** băm với một giá trị giả khi không có giá trị thật để so.
- **CUN áp dụng:** [PasswordHasher](../backend/src/main/java/com/cun/ecommerce/identity/internal/application/PasswordHasher.java) luôn băm **đúng một lần**, cost 12, kể cả khi hash trong database hỏng hoặc có cost nguy hiểm. Mật khẩu quá 72 byte cũng vậy và không bao giờ khớp.
- **Đánh đổi:** tốn CPU cho người không tồn tại. Giới hạn đăng nhập và RL-9 giữ mức đó trong tầm kiểm soát.
- **Hỏi:** "Hash giả có thể bị đoán trúng không?" **Đáp:** "Dù khớp cũng vô ích: kết quả còn phải qua điều kiện "hash đọc được" và "mật khẩu hợp lệ"."

### 28.15 Giới hạn tần suất dùng chung qua database

- **Là gì:** mọi bản của backend đếm vào một nơi.
- **CUN áp dụng:** ba bộ đếm: theo IP, theo cặp tài khoản + IP, theo tài khoản. Dừng ở bộ đầu tiên hết lượt, để kẻ bị chặn không dùng hết lượt của nạn nhân.
- **Đánh đổi:** mỗi lần đăng nhập thêm vài câu lệnh ghi. nginx chặn lũ request trước để database không phải chịu.
- **Hỏi:** "Sao không khoá hẳn tài khoản sau 5 lần sai?" **Đáp:** "Vì khi đó ai cũng khoá được tài khoản của bạn. CUN chỉ làm chậm, theo từng địa chỉ trước."

### 28.16 Cửa sổ cố định và giữ chỗ đồng thời

- **Là gì:** trừ lượt **trước** khi băm, đúng mật khẩu thì trả lại.
- **CUN áp dụng:** `reserve` là một câu `INSERT ... ON CONFLICT DO UPDATE ... WHERE attempts < limit`. Hết lượt thì câu lệnh không đổi gì. Kết quả kèm thời điểm bắt đầu cửa sổ; `giveBack` chỉ trừ khi thời điểm đó còn khớp.
- **Đánh đổi:** quanh ranh giới hai cửa sổ có thể thử gấp đôi. Backend chết giữa chừng thì lượt mất luôn; đó là phía an toàn.
- **Hỏi:** "Không kiểm tra cửa sổ khi trả lượt thì sao?" **Đáp:** "Đăng nhập chậm của cửa sổ cũ sẽ xoá lượt sai của cửa sổ mới. Kẻ tấn công được thử thêm."

### 28.17 Connection khi tính toán nặng

- **Là gì:** connection là tài nguyên ít (10); giữ nó khi đang tốn CPU là lãng phí.
- **CUN áp dụng:** `LoginService` không có `@Transactional`. Mỗi câu lệnh mượn rồi trả connection. Test kiểm tra số connection đang dùng là 0 ngay lúc băm.
- **Đánh đổi:** các bước không cùng transaction, nên mới cần đọc lại version.
- **Hỏi:** "Thêm `@Transactional` cho chắc thì sao?" **Đáp:** "Mười người đăng nhập là hết connection, cả trang đứng. Và lượt đếm sẽ bị rollback cùng lỗi."

### 28.18 Fail closed

- **Là gì:** khi không kiểm tra được thì từ chối, không cho qua.
- **CUN áp dụng:** không đọc được tài khoản thì request kết thúc bằng 500. Không coi là đã đăng nhập, cũng không coi là khách.
- **Đánh đổi:** database hỏng thì không ai đăng nhập được.
- **Hỏi:** "Sao không coi là khách cho nhẹ nhàng?" **Đáp:** "Frontend sẽ tưởng bạn đã đăng xuất và xoá dữ liệu trên màn hình. Lỗi tạm thời không được giả làm câu trả lời."

### 28.19 Tương thích khi serialize session

- **Là gì:** session được ghi thành byte. Class đổi thì bản mới có thể không đọc được byte cũ.
- **CUN áp dụng:** chỉ có `String`, `Integer`, `Long`. Phiên của bản cũ thiếu token CSRF thì phải đăng nhập lại, không được xử lý như khách. Test giải mã từng giá trị và tìm tên class của CUN hay Spring trong byte: không có. Kiểu lạ thì coi như chưa đăng nhập.
- **Đánh đổi:** không cất được object cho tiện.
- **Hỏi:** "Cất cả `UserAccount` thì hại gì?" **Đáp:** "Có hash và email trong bảng session, role thì cũ, và deploy bản mới có thể làm mọi người gặp lỗi."

### 28.20 Test đồng thời với barrier và latch

- **Là gì:** barrier cho nhiều luồng xuất phát cùng lúc; latch giữ một luồng tại đúng điểm cần giữ.
- **CUN áp dụng:** [SessionTests](../backend/src/test/java/com/cun/ecommerce/identity/SessionTests.java) giữ `GET /auth/me` sau khi nó đã đọc phiên, đăng xuất, rồi mới thả. 50 lần đoán cùng lúc trong [FailedLoginLimitTests](../backend/src/test/java/com/cun/ecommerce/identity/FailedLoginLimitTests.java) chỉ được đúng 5.
- **Đánh đổi:** test phải biết điểm dừng bên trong code.
- **Hỏi:** "Dùng `sleep` thì sao?" **Đáp:** "Máy nhanh thì xanh nhầm, máy chậm thì đỏ nhầm. Latch cho cùng một thứ tự ở mọi máy."

### 28.21 Quyền tối thiểu trên bảng session

- **Là gì:** ứng dụng chỉ có đúng quyền nó cần.
- **CUN áp dụng:** bảng phiên: thêm, sửa, xoá. Bảng giá trị: chỉ đọc và thêm. Khi phiên bị xoá, PostgreSQL xoá giá trị theo bằng quyền của chủ bảng.
- **Đánh đổi:** muốn đổi version trong phiên đang dùng thì phải thêm quyền UPDATE. M2-06 không cần: nó tạo hẳn phiên mới, nên quyền giữ nguyên.
- **Hỏi:** "Đã bị chiếm ứng dụng thì quyền này còn ích gì?" **Đáp:** "Kẻ đó vẫn không đổi được cấu trúc bảng, và không sửa được phiên của người khác tại chỗ. Mỗi lớp chặn thêm một việc."

### 28.22 Dọn phiên và tải lên database

- **Là gì:** phiên hết hạn phải được xoá, nếu không bảng lớn mãi.
- **CUN áp dụng:** Spring Session xoá mỗi phút, có index theo thời điểm hết hạn. Khách không tạo phiên, nên bot không làm đầy bảng.
- **Đánh đổi:** mỗi request có đăng nhập ghi lại thời điểm dùng: một `UPDATE`. M8 sẽ đo.
- **Hỏi:** "Job dừng một ngày thì sao?" **Đáp:** "Không ai vào được bằng phiên cũ: khi đọc vẫn kiểm tra hạn. Chỉ tốn chỗ."

### 28.23 Double submit và synchronizer token

- **Là gì:** double submit: server chỉ so cookie với header. Synchronizer token: server **nhớ** token đúng của từng phiên.
- **CUN áp dụng:** có phiên thì so header với token trong phiên ([CsrfTokens](../backend/src/main/java/com/cun/ecommerce/identity/internal/web/CsrfTokens.java)); cookie chỉ để chở token tới JavaScript. Khách không có phiên nên vẫn dùng double submit.
- **Đánh đổi:** thêm một giá trị trong phiên. Cách khác là ký token bằng HMAC: không phải nhớ, nhưng phải giữ thêm một secret.
- **Hỏi:** "Trang lạ không đọc được cookie, vậy double submit thiếu gì?" **Đáp:** "Nó không đọc được nhưng có thể **ghi**. Một subdomain bị chiếm đặt được cookie cho cả domain, rồi gửi header giống hệt. `SameSite` không chặn, vì hai subdomain là cùng site."

### 28.24 Response về sai thứ tự

- **Là gì:** gửi trước không có nghĩa là về trước. `Set-Cookie` chỉ nói tên cookie, không nói của phiên nào.
- **CUN áp dụng:** phiên bị thu hồi thì chỉ xoá dòng trong database, không gửi lệnh xoá cookie. Đăng xuất vẫn xoá cookie, nên frontend phải chờ xong mới đăng nhập (M2-08).
- **Đánh đổi:** trình duyệt giữ một cookie chết, vô hại.
- **Hỏi:** "Người dùng bị văng ra sau khi đăng nhập lại, database lại không có lỗi. Tìm ở đâu?" **Đáp:** "Xem `Set-Cookie` của các response về **sau** lần đăng nhập. Phiên trong database và cookie trong trình duyệt là hai trạng thái khác nhau."

### Bài học từ lần làm này

- **Test đúng câu hỏi.** Test cũ thử token cũ khi cookie đã mất, nên bị từ chối vì thiếu cookie, không phải vì token cũ. Nó xanh nhưng không chứng minh điều cần chứng minh. Review tìm ra bằng cách gửi **cả cặp**.
- **Kết quả đúng chưa đủ.** `matches` trả `false` cho mật khẩu quá dài, nhưng vẫn đưa nó vào bcrypt. Phải kiểm tra cả thứ được chuyển đi.
- **Mặc định của framework cũng là code.** Spring MVC phát một sự kiện sau mỗi request và hỏi tên người dùng, tức là đọc lại tài khoản. Không ai dùng sự kiện đó. Nó làm hỏng câu trả lời lỗi, và chỉ lộ ra khi test đổi tên bảng.
- **Test phải thử cả lúc hỏng.** Mọi test đường thẳng đều xanh trong khi trang lỗi bị cụt.
- **Cùng một việc, hai cách viết.** Tomcat xoá cookie bằng ngày 1970, Spring Session bằng `Max-Age=0`. Trình duyệt hiểu cả hai; trình duyệt giả trong test thì phải dạy.

**Tự kiểm tra:** vì sao phiên mang version đọc **trước** khi băm? Vì sao đăng nhập lại phải tạo phiên mới thay vì chỉ đổi mã?

## 29. Phân quyền và audit (M2-04)

**Đã có:** luật cho từng endpoint, ba role độc lập, module `audit` với bảng chỉ ghi thêm. **Chưa có:** endpoint thật cần role và hành động thật được audit; chúng đến cùng nghiệp vụ, bắt đầu ở M2-05.

Đọc theo thứ tự: [EndpointRules](../backend/src/main/java/com/cun/ecommerce/config/EndpointRules.java) → [SecurityConfiguration](../backend/src/main/java/com/cun/ecommerce/config/SecurityConfiguration.java) → [AuditEvent](../backend/src/main/java/com/cun/ecommerce/audit/AuditEvent.java) → [AuditLog](../backend/src/main/java/com/cun/ecommerce/audit/internal/AuditLog.java) → [AuditTests](../backend/src/test/java/com/cun/ecommerce/audit/AuditTests.java). Sau đó đọc hai lỗi mà review tìm ra, mục 29.21 đến 29.23.

### 29.1 Authentication và authorization, phần hai

- **Là gì:** mục 28.1 trả lời "bạn là ai". Ở đây là "bạn được làm gì", và nó gồm hai câu hỏi: role có đủ không, và bản ghi này có phải của bạn không.
- **CUN áp dụng:** `AccountSession` dựng danh tính, [EndpointRules](../backend/src/main/java/com/cun/ecommerce/config/EndpointRules.java) quyết định theo role. Khách nhận 401, thiếu role nhận 403.
- **Đánh đổi:** tách hai bước thì mỗi bước đơn giản, nhưng quên bước nào cũng thành lỗ hổng.
- **Hỏi:** "Đăng nhập rồi mà vẫn 403, lỗi ở đâu?" **Đáp:** "Không ở đăng nhập. Hoặc thiếu role, hoặc địa chỉ đó chưa có dòng nào cho phép. Response cố ý không nói rõ là cái nào."

### 29.2 RBAC

- **Là gì:** quyền gắn với vai trò, người dùng nhận vai trò.
- **CUN áp dụng:** ba role, lưu ở `user_role`, một người có thể có nhiều. Ma trận quyền nằm trong [SECURITY.md](SECURITY.md#2-authorization).
- **Đánh đổi:** dễ hiểu và dễ kiểm tra, nhưng không diễn đạt được "chỉ đơn hàng của tôi".
- **Hỏi:** "Khi nào RBAC không đủ?" **Đáp:** "Khi quyền phụ thuộc vào từng bản ghi hoặc trạng thái của nó. CUN thêm điều kiện chủ sở hữu vào câu truy vấn thay vì tạo thêm role."

### 29.3 GrantedAuthority và tiền tố `ROLE_`

- **Là gì:** Spring Security chỉ biết các chuỗi quyền. `hasRole("ADMIN")` thực ra tìm chuỗi `ROLE_ADMIN`.
- **CUN áp dụng:** `AccountSession` thêm tiền tố khi đọc role từ database; database chỉ lưu `ADMIN`.
- **Đánh đổi:** quy ước ngầm: quên tiền tố thì mọi người bị từ chối. Đó là hướng sai an toàn.
- **Hỏi:** "`hasRole` khác `hasAuthority` thế nào?" **Đáp:** "`hasRole` tự thêm `ROLE_`, `hasAuthority` so nguyên chuỗi."

### 29.4 Deny by default

- **Là gì:** không có quyết định thì từ chối.
- **CUN áp dụng:** mỗi endpoint một dòng, ký tự `*` và `?` bị từ chối ngay khi tạo rule. [EndpointRulesTests](../backend/src/test/java/com/cun/ecommerce/config/EndpointRulesTests.java) hỏi Spring MVC mọi endpoint đang có và so với danh sách, theo cả hai chiều.
- **Đánh đổi:** thêm endpoint phải sửa hai chỗ. Đổi lại, quên thì endpoint đóng chứ không mở.
- **Hỏi:** "Vì sao không viết `/admin/**` cho gọn?" **Đáp:** "Vì ngày mai ai đó thêm `/admin/export` thì nó mở sẵn cho mọi admin mà chưa ai xem xét. Danh sách rõ ràng biến việc đó thành một dòng trong review."

### 29.5 Thứ tự rule

- **Là gì:** rule khớp đầu tiên quyết định, còn Spring MVC chọn đường dẫn cụ thể nhất. Hai cách chọn khác nhau là một lỗ hổng.
- **CUN áp dụng:** rule được sắp theo độ cụ thể, giống Spring MVC. Test đặt `/shops/{id}` công khai trước `/shops/mine` của người bán.
- **Đánh đổi:** thêm một dòng sắp xếp, nhưng thứ tự trong danh sách không còn nguy hiểm. Riêng việc sắp thứ tự vẫn chưa đủ, xem mục 29.21.
- **Hỏi:** "Nếu không sắp thì sao?" **Đáp:** "`GET /shops/mine` khớp `/shops/{id}`, nên khách vào được trang của người bán."

### 29.6 Least privilege

- **Là gì:** chỉ cấp đúng thứ cần dùng.
- **CUN áp dụng:** `cun_app` chỉ được INSERT vào bảy cột của `audit_log`. Nó không đặt được `id` và `created_at`, nên không ghi lùi ngày được.
- **Đánh đổi:** mỗi nhu cầu mới cần một migration.
- **Hỏi:** "Quyền theo cột có bẫy gì?" **Đáp:** "`has_table_privilege` không thấy nó. Test quyền phải hỏi thêm `has_column_privilege`, nếu không một quyền UPDATE trên một cột sẽ vô hình."

### 29.7 IDOR và chủ sở hữu

- **Là gì:** IDOR: đổi mã trong địa chỉ để xem dữ liệu của người khác. Role đúng nhưng bản ghi không phải của họ.
- **CUN áp dụng:** thiết kế: chủ sở hữu là một phần của câu truy vấn, lấy từ phiên; của người khác thì 404. Có từ M2-06 với địa chỉ giao hàng ([mục 31.1](#311-idor-và-phân-quyền-theo-đối-tượng)).
- **Đánh đổi:** mỗi truy vấn phải nhớ điều kiện này, nên mỗi endpoint cần một test với hai người dùng.
- **Hỏi:** "Dùng UUID thì hết IDOR chưa?" **Đáp:** "Chưa. UUID chỉ khó đoán. Mã vẫn lộ qua link, log, ảnh chụp màn hình."

### 29.8 Role phân cấp và role độc lập

- **Là gì:** phân cấp: ADMIN tự có mọi quyền của SELLER. Độc lập: không role nào bao gồm role khác.
- **CUN áp dụng:** độc lập. Admin không sửa được sản phẩm của shop, vì người duyệt không được là người viết.
- **Đánh đổi:** ai cần hai vai trò phải được cấp cả hai.
- **Hỏi:** "Khi nào nên phân cấp?" **Đáp:** "Khi cấp trên thật sự làm được mọi việc của cấp dưới, như editor và viewer. Ở sàn thương mại, admin và người bán là hai phía."

### 29.9 Vô hiệu phiên theo logic

- **Là gì:** phiên còn trong database nhưng không còn giá trị.
- **CUN áp dụng:** gỡ role thì tăng `security_version`, mọi phiên cũ nhận 401. Nếu ai đó quên tăng, role vẫn mất ở request kế tiếp vì role đọc từ database mỗi lần.
- **Đánh đổi:** một truy vấn cho mỗi request có đăng nhập.
- **Hỏi:** "Vì sao cần cả hai lớp?" **Đáp:** "Lớp một kết thúc phiên bị nghi ngờ. Lớp hai đảm bảo một lỗi lập trình không để lại quyền cũ. Test cố ý bỏ lớp một để chứng minh lớp hai."

### 29.10 Kiểm tra ở request và trong transaction

- **Là gì:** kiểm tra ở đầu request chỉ đúng tại lúc đó. Quyền có thể bị gỡ trong khi request còn chạy.
- **CUN áp dụng:** hiện có kiểm tra ở request. Với thao tác nhạy cảm, M2_PLAN bắt buộc kiểm tra lại trong transaction, có khoá dòng tài khoản. Phần đó đến cùng nghiệp vụ đầu tiên cần nó.
- **Đánh đổi:** thêm một khoá và một truy vấn, nên chỉ dùng cho thao tác nhạy cảm.
- **Hỏi:** "Admin bị gỡ quyền đúng lúc đang bấm duyệt thì sao?" **Đáp:** "Hai transaction khoá cùng một dòng nên phải xếp hàng: hoặc duyệt xong trước, hoặc thấy quyền đã mất và bị từ chối."

### 29.11 Audit log và technical log

- **Là gì:** audit: ai đã làm gì, cho admin đọc. Technical log: hệ thống có chuyện gì, cho người vận hành.
- **CUN áp dụng:** đăng nhập thất bại nằm ở technical log, vì có thể đến hàng nghìn dòng. Đổi mật khẩu nằm ở audit. IP chỉ ở technical log; `correlation_id` nối hai bên (mục 29.22).
- **Đánh đổi:** hai nơi để tìm. Khi technical log đã bị xoá thì không còn biết IP của một hành động cũ.
- **Hỏi:** "Sao không ghi audit bằng `log.info`?" **Đáp:** "Log không cùng transaction: hành động bị rollback mà dòng log vẫn còn, hoặc ngược lại log mất mà hành động đã xong."

### 29.12 Bảng append-only

- **Là gì:** chỉ thêm dòng, không sửa, không xoá.
- **CUN áp dụng:** không cấp UPDATE, DELETE, TRUNCATE. PostgreSQL từ chối, dù code Java có lỗi hay bị SQL injection.
- **Đánh đổi:** ghi nhầm thì không sửa được, chỉ ghi thêm. Vì vậy dữ liệu cá nhân không được vào đây.
- **Hỏi:** "Vì sao không dùng trigger chặn UPDATE?" **Đáp:** "Không cấp quyền là đủ và không cần thêm code. Trigger chỉ cần khi chính role đó phải giữ quyền UPDATE."

### 29.13 ACID và audit trong transaction

- **Là gì:** atomicity: mọi thay đổi trong transaction cùng xảy ra hoặc cùng không.
- **CUN áp dụng:** [AuditTests](../backend/src/test/java/com/cun/ecommerce/audit/AuditTests.java) thử commit, rollback, audit bị từ chối, mất bảng, và cả khi code nuốt exception. Lần nào hành động và dấu vết cũng cùng số phận.
- **Đánh đổi:** audit hỏng thì nghiệp vụ cũng dừng. Đó là chủ ý: thà không làm còn hơn làm mà không có dấu vết.
- **Hỏi:** "Vì sao nuốt exception mà vẫn rollback?" **Đáp:** "Spring đã đánh dấu transaction là rollback-only, và PostgreSQL cũng từ chối mọi lệnh sau lỗi. Lúc commit sẽ có `UnexpectedRollbackException`."

### 29.14 MANDATORY, REQUIRED, REQUIRES_NEW

- **Là gì:** MANDATORY: phải có sẵn transaction, không thì lỗi. REQUIRED: có thì dùng, không thì tạo. REQUIRES_NEW: luôn tạo cái riêng.
- **CUN áp dụng:** `AuditLog` dùng MANDATORY.
- **Đánh đổi:** người gọi phải tự mở transaction. Quên là lỗi ngay ở lần chạy đầu, không phải lỗi âm thầm.
- **Hỏi:** "REQUIRES_NEW nghe an toàn, vì sao sai ở đây?" **Đáp:** "Nó commit dấu vết trước, rồi nghiệp vụ rollback: audit kể một việc chưa từng xảy ra. Nó còn cần kết nối thứ hai trong khi đang giữ kết nối thứ nhất, nên khi tải cao có thể tự khoá nhau."

### 29.15 Dữ liệu audit có cấu trúc

- **Là gì:** mỗi loại sự kiện là một kiểu, với đúng các giá trị của nó.
- **CUN áp dụng:** [AuditEvent](../backend/src/main/java/com/cun/ecommerce/audit/AuditEvent.java) là `sealed interface` với các `record` chỉ có UUID và enum. Muốn ghi email thì phải đổi kiểu, và `AuditEventTests` sẽ đỏ.
- **Đánh đổi:** thêm sự kiện phải sửa Java và một migration.
- **Hỏi:** "Vì sao không nhận `Map<String, Object>`?" **Đáp:** "Tiện cho người gọi hôm nay, nhưng sớm muộn có người đưa cả request vào. Kiểu dữ liệu chặn được trước khi chạy; review thì có thể bỏ sót."

### 29.16 JSONB

- **Là gì:** JSON lưu dạng đã phân tích, có thể truy vấn và đánh index.
- **CUN áp dụng:** cột `details`, vì mỗi sự kiện có giá trị khác nhau. Phần dùng để tìm kiếm vẫn là cột thật.
- **Đánh đổi:** database không kiểm tra bên trong; CUN chỉ yêu cầu nó là một object và để Java quyết định nội dung.
- **Hỏi:** "Khi nào không nên dùng JSONB?" **Đáp:** "Khi trường đó luôn có, cần constraint hoặc hay được lọc. Lúc đó nó đáng là một cột."

### 29.17 Public API của module

- **Là gì:** thứ duy nhất module khác được dùng.
- **CUN áp dụng:** package `audit` có ba kiểu: `AuditApi`, `AuditActor`, `AuditEvent`. Class ghi bảng nằm trong `audit.internal`.
- **Đánh đổi:** thêm một interface chỉ có một cách cài đặt. Ở đây nó đáng, vì nó là ranh giới.
- **Hỏi:** "Module khác `INSERT` thẳng vào `audit_log` thì có gì chặn?" **Đáp:** "Build không đọc SQL, và mọi module dùng chung `cun_app`. Chỉ có review. Đây là giới hạn đã biết của monolith dùng chung database."

### 29.18 Hướng phụ thuộc

- **Là gì:** mũi tên đi từ nơi cụ thể tới nơi chung, không quay lại.
- **CUN áp dụng:** mọi module sẽ gọi `audit`; `audit` chỉ biết `common`. Vì vậy `Role` chuyển sang `common`: để ở `identity` thì `audit` phải phụ thuộc ngược và tạo vòng.
- **Đánh đổi:** `common` dễ thành chỗ chứa mọi thứ. Chỉ đưa vào tên và kiểu kỹ thuật, không đưa quy tắc.
- **Hỏi:** "Audit cần hiện tên người dùng thì sao?" **Đáp:** "Audit trả về ID. Nơi hiển thị hỏi `identity` để lấy tên. Tên cũng không bị đóng băng trong bảng không xoá được."

### 29.19 Giới hạn của quyền database

- **Là gì:** quyền chặn ứng dụng, không chặn người có quyền cao hơn.
- **CUN áp dụng:** `cun_migration` sở hữu bảng và `cun_admin` làm được mọi thứ. Tài liệu ghi rõ: append-only đối với ứng dụng, không phải bất biến tuyệt đối.
- **Đánh đổi:** muốn chắc hơn phải gửi bản sao ra hệ thống khác hoặc nối các dòng bằng hash; chưa cần cho MVP.
- **Hỏi:** "Làm sao phát hiện admin database đã sửa audit?" **Đáp:** "Chỉ bằng thứ nằm ngoài tầm tay họ, như một bản sao chỉ ghi ở nơi khác. Hash nằm trong cùng database thì họ tính lại được."

### 29.20 Negative testing cho phân quyền

- **Là gì:** kiểm tra điều **không** được xảy ra, rồi cố ý phá lớp bảo vệ để xem test có đỏ không.
- **CUN áp dụng:** test đếm số lần controller chạy, không chỉ nhìn mã 403. Bộ lỗi cố ý gồm bỏ kiểm tra role, tin header, lưu role vào phiên, đổi `MANDATORY`, mở `UPDATE`.
- **Đánh đổi:** tốn thời gian chạy.
- **Hỏi:** "Test phân quyền toàn màu xanh có đủ tin không?" **Đáp:** "Chỉ khi biết nó đỏ được. Một test gọi sai địa chỉ cũng nhận 403 và trông như đúng."

### 29.21 Kiểm tra trong CI và chặn khi đang chạy

- **Là gì:** test độ phủ báo sớm cho người viết code. Lớp chặn lúc chạy bảo vệ người dùng. Có cái này không có nghĩa là có cái kia.
- **Lỗi đã gặp:** `/shops/mine` không có luật, nhưng luật PUBLIC của `/shops/{id}` khớp địa chỉ đó, nên khách chạy được controller. Filter chain chỉ so địa chỉ, còn nơi chọn controller là Spring MVC.
- **CUN áp dụng:** [EndpointCheck](../backend/src/main/java/com/cun/ecommerce/config/EndpointCheck.java) là interceptor: chạy sau khi MVC đã chọn, trước controller. Luật đã cho qua phải là luật của đúng endpoint đó.
- **Đánh đổi:** khi hai bên chọn khác nhau, người có quyền cũng bị từ chối. Hỏng theo hướng đóng dễ phát hiện hơn hỏng theo hướng mở.
- **Hỏi:** "Vì sao không tính trước MVC sẽ chọn gì ngay trong filter?" **Đáp:** "Vì phải viết lại cách chọn của MVC: method, đường dẫn, `Content-Type`, `Accept`. Hai bản sao rồi sẽ lệch nhau. Hỏi kết quả thật thì không lệch được."

### 29.22 Request ID và correlation ID

- **Là gì:** hai mã cho cùng một request. Request ID là của client: họ gửi hoặc nhận lại, và đọc cho bộ phận hỗ trợ. Correlation ID là của server, không trả ra ngoài.
- **Lỗi đã gặp:** audit lưu request ID. Định dạng hợp lệ không có nghĩa là nội dung vô hại: `0901234567` đúng định dạng, và bảng này không xoá được.
- **CUN áp dụng:** [RequestIdFilter](../backend/src/main/java/com/cun/ecommerce/common/RequestIdFilter.java) tạo một UUID ở lần dispatch đầu và giữ trong request, nên dispatch async và trang lỗi dùng lại đúng mã đó. Cột `correlation_id` có kiểu `uuid`, nên chữ hay số điện thoại không vào được. Log JSON có trường `correlationId`; log chữ của profile `dev` có nó trong cặp ngoặc vuông thứ hai.
- **Đánh đổi:** tra cứu thêm một bước: request ID → log → correlation ID → audit. Đổi lại, contract của API giữ nguyên.
- **Hỏi:** "Client gửi một UUID hợp lệ làm request ID thì sao?" **Đáp:** "Vẫn không vào audit. Bảo vệ chính là nguồn gốc của giá trị; kiểu `uuid` chỉ là lớp thứ hai."

### 29.23 URL, RequestMappingInfo và HandlerMethod

- **Là gì:** ba thứ dễ bị gọi chung là "endpoint".

| | Là gì | Ví dụ |
|---|---|---|
| URL | Địa chỉ client gửi, chỉ là chữ | `/shops/7` |
| `RequestMappingInfo` | Điều kiện để một request được nhận: method, mẫu đường dẫn, `params`, `headers`, `consumes`, `produces` | `POST /imports`, `consumes = text/csv` |
| `HandlerMethod` | Method Java sẽ chạy | `ImportController.importCsv()` |

- **Quan hệ:** nhiều URL khớp một `RequestMappingInfo`. Mỗi `RequestMappingInfo` dẫn tới một `HandlerMethod`. Hai `RequestMappingInfo` có thể cùng method và đường dẫn mà chỉ khác `consumes`, nên dẫn tới hai method Java khác nhau.
- **Lỗi đã gặp:** luật chỉ ghi method và đường dẫn. Hai controller cùng `POST /same`, một nhận CSV, một nhận JSON; một luật PUBLIC mở cả hai. `EndpointCheck` không thấy, vì đường dẫn của cả hai đều đúng là đường dẫn của luật.
- **CUN áp dụng:** [UniqueEndpoints](../backend/src/main/java/com/cun/ecommerce/config/UniqueEndpoints.java) đọc mọi `RequestMappingInfo` lúc khởi động. Hai `HandlerMethod` chung method và đường dẫn thì ứng dụng không chạy. `/shops/{id}` và `/shops/{slug}` cũng tính là một, vì chúng nhận cùng những địa chỉ.
- **Đánh đổi:** không dùng được cách chia controller theo `consumes`. Cần hai định dạng thì dùng hai đường dẫn, hoặc một method xử lý cả hai.
- **Hỏi:** "Sao không đưa `consumes` vào luật?" **Đáp:** "Khi đó luật phải chép lại mọi điều kiện của MVC, và người đọc phải hiểu hết mới biết ai vào được. Cấm trường hợp khó rẻ hơn là hỗ trợ nó."
- **Hỏi:** "Vì sao kiểm tra lúc khởi động, khi đã có test?" **Đáp:** "Test chỉ bảo vệ khi có người chạy nó. Ứng dụng không khởi động được thì chắc chắn không phục vụ ai sai quyền."

**Tự kiểm tra:** thêm một endpoint `GET /api/v1/seller/products` thì cần sửa những file nào, và test nào đỏ nếu bạn quên? Vì sao một lệnh chạy trên server không có `actor_id`?

## 30. Khôi phục mật khẩu và admin đầu tiên (M2-05)

**Đã có:** hai endpoint đặt lại mật khẩu, luồng gửi email, Mailpit, lệnh cấp admin đầu tiên. **Chưa có:** trang giao diện (M2-08), nhà cung cấp email thật (OQ-13).

Đọc theo thứ tự: [PasswordResetController](../backend/src/main/java/com/cun/ecommerce/identity/internal/web/PasswordResetController.java) → [PasswordResetService](../backend/src/main/java/com/cun/ecommerce/identity/internal/application/PasswordResetService.java) → [ResetLinkWorker](../backend/src/main/java/com/cun/ecommerce/identity/internal/application/ResetLinkWorker.java) → [AccountChanges](../backend/src/main/java/com/cun/ecommerce/identity/internal/application/AccountChanges.java) → [FirstAdminCommand](../backend/src/main/java/com/cun/ecommerce/identity/internal/application/FirstAdminCommand.java) → [PasswordResetTests](../backend/src/test/java/com/cun/ecommerce/identity/PasswordResetTests.java).

### 30.1 SecureRandom và entropy của token

- **Là gì, vì sao:** entropy là số bit mà kẻ tấn công phải đoán. `Random` thường đoán được từ vài giá trị trước; `SecureRandom` lấy nguồn ngẫu nhiên của hệ điều hành.
- **Ví dụ trong CUN:** [ResetToken](../backend/src/main/java/com/cun/ecommerce/identity/internal/application/ResetToken.java) lấy 32 byte, tức 256 bit, viết thành 43 ký tự Base64 URL-safe. Mã email của lệnh admin chỉ có 8 chữ số, nên phải đi kèm giới hạn 3 lần sai và 10 phút.
- **Giới hạn:** token dài không cứu được token bị lộ. Vì thế còn có thời hạn và dùng một lần.
- **Hỏi:** "Vì sao mã 8 chữ số chấp nhận được mà token thì không?" **Đáp:** "Mã chỉ được thử 3 lần trong một lần chạy lệnh, xác suất đoán trúng khoảng 3 phần 100 triệu. Token nằm ở endpoint công khai, ai cũng thử được mãi, nên phải tự nó không đoán được."

### 30.2 Hash token khác hash mật khẩu

- **Là gì, vì sao:** bcrypt cố ý chậm vì mật khẩu người đặt thì đoán được. SHA-256 rất nhanh, và như vậy là đủ khi đầu vào là 256 bit ngẫu nhiên.
- **Ví dụ trong CUN:** bảng `password_reset_token` chỉ có SHA-256. Người đọc trộm database không mở được tài khoản nào. Hash nhanh còn cho phép tìm thẳng bằng index `UNIQUE`; bcrypt có salt nên không tìm kiểu đó được.
- **Giới hạn:** ai đọc được bộ nhớ của ứng dụng hoặc hộp thư thì vẫn thấy token.
- **Hỏi:** "Lưu token bằng bcrypt có an toàn hơn không?" **Đáp:** "Không đáng kể, vì không ai thử hết 2^256 giá trị. Nó chỉ làm mỗi link sai tốn một phần tư giây CPU, thành công cụ tấn công."

### 30.3 Token dùng một lần

- **Là gì, vì sao:** sau lần thành công đầu tiên, token chết, kể cả khi mười request đến cùng lúc.
- **Ví dụ trong CUN:** một câu `UPDATE ... SET used_at ... WHERE used_at IS NULL` trong [PasswordResetTokens](../backend/src/main/java/com/cun/ecommerce/identity/internal/persistence/PasswordResetTokens.java). PostgreSQL trả về 1 dòng cho đúng một người.
- **Giới hạn:** mật khẩu mới không hợp lệ thì link vẫn còn, để người dùng thử lại. Đó là chủ ý.
- **Hỏi:** "`SELECT` rồi `UPDATE` thì sai ở đâu?" **Đáp:** "Hai request cùng đọc thấy "chưa dùng" trước khi ai kịp ghi. Điều kiện phải nằm trong chính câu ghi, hoặc phải khóa trước khi đọc."

### 30.4 User enumeration

- **Là gì, vì sao:** dò xem một email có tài khoản hay không, qua nội dung, mã lỗi, header hoặc thời gian trả lời.
- **Ví dụ trong CUN:** yêu cầu đặt lại luôn trả 202. Luồng của request không hỏi database về tài khoản. Test khóa hẳn bảng `user_account` rồi gửi request: vẫn có câu trả lời, nên chắc chắn nó không đọc bảng đó.
- **Giới hạn:** đăng ký vẫn cho biết email đã có người dùng (409). Bịt lỗ này cần xác minh email (PG-1).
- **Hỏi:** "Vì sao vượt giới hạn theo tài khoản lại trả 202 mà không phải 429?" **Đáp:** "Vì chỉ tài khoản có thật mới có bộ đếm đó. 429 sẽ nói lộ ra là tài khoản tồn tại. Giới hạn theo IP thì được phép hiện, vì nó không phụ thuộc email."

### 30.5 Background executor và hàng đợi có giới hạn

- **Là gì, vì sao:** giao việc cho vài luồng riêng, việc chờ xếp hàng. Hàng không giới hạn thì khi mail server chậm, nó lớn đến lúc hết bộ nhớ.
- **Ví dụ trong CUN:** [ResetLinkWorker](../backend/src/main/java/com/cun/ecommerce/identity/internal/application/ResetLinkWorker.java) có 2 luồng và 100 chỗ chờ. Đầy thì bỏ và ghi log. Không dùng `CallerRunsPolicy`, vì khi đó request tự làm việc và thời gian của nó tố cáo tài khoản.
- **Giới hạn:** ứng dụng tắt là mất hàng chờ (xem 30.15). Muốn không mất phải ghi vào bảng (outbox) hoặc dùng message broker; ở đây người dùng chỉ cần bấm lại.
- **Hỏi:** "Vì sao không dùng `@Async` cho nhanh?" **Đáp:** "Executor mặc định của Spring Boot có hàng đợi không giới hạn và dùng chung cho mọi việc. Ở đây giới hạn là một phần của bảo mật, nên nó phải hiện rõ trong code."

### 30.6 SMTP timeout và Mailpit

- **Là gì, vì sao:** thư viện mail mặc định chờ vô hạn. Một server im lặng giữ luồng mãi mãi.
- **Ví dụ trong CUN:** ba timeout 5 giây: kết nối, đọc, ghi. [EmailSenderTests](../backend/src/test/java/com/cun/ecommerce/identity/internal/application/EmailSenderTests.java) dùng một server giả biết im lặng, từ chối và hỏng ở bước cuối. Mailpit nhận mọi email khi phát triển và không gửi đi đâu.
- **Giới hạn:** 5 giây là cho mỗi bước, không phải cả email. Mailpit chứng minh email đến nơi, không chứng minh nhà cung cấp thật sẽ nhận.
- **Hỏi:** "Gửi lỗi thì có nên thử lại không?" **Đáp:** "Tùy. Lỗi sau khi gửi xong nội dung là mơ hồ: có thể email đã đi. Thử lại có thể gửi hai lần. CUN không thử lại, vì người dùng xin link mới rất dễ."

### 30.7 Ranh giới transaction và thứ tự khóa

- **Là gì, vì sao:** transaction gom những thay đổi phải cùng xảy ra. Khóa luôn lấy theo một thứ tự để hai transaction không chờ nhau vòng tròn.
- **Ví dụ trong CUN:** [AccountChanges](../backend/src/main/java/com/cun/ecommerce/identity/internal/application/AccountChanges.java) khóa dòng tài khoản trước, rồi mới động tới token, mật khẩu và audit. bcrypt nằm trước transaction, email nằm sau, vì cả hai đều chậm và không được giữ kết nối.
- **Giới hạn:** giữa commit và gửi email, ứng dụng có thể chết: link tồn tại mà không ai nhận. Vô hại, vì nó tự hết hạn.
- **Hỏi:** "Vì sao gửi email sau commit?" **Đáp:** "Gửi trước thì có thể rollback, và người dùng cầm một link không tồn tại. Gửi sau thì tệ nhất là thiếu một email."

### 30.8 Advisory lock

- **Là gì, vì sao:** khóa theo một con số do ứng dụng chọn, không gắn với dòng nào. `pg_advisory_xact_lock` tự nhả khi transaction kết thúc.
- **Ví dụ trong CUN:** hai lệnh cấp admin chạy cùng lúc cho hai tài khoản khác nhau. Câu hỏi là "chưa có admin nào phải không?", tức là hỏi về một dòng không tồn tại, nên không có gì để `FOR UPDATE`.
- **Giới hạn:** chỉ có tác dụng với code cùng lấy khóa đó. Ai `INSERT` thẳng vào `user_role` thì không bị chặn.
- **Hỏi:** "Có cách nào khác không?" **Đáp:** "Isolation `SERIALIZABLE`, hoặc một unique index. Index "chỉ một admin" sai về nghiệp vụ, vì sau này được có nhiều admin."

### 30.9 TOCTOU

- **Là gì, vì sao:** time of check to time of use: kiểm tra xong rồi mới dùng, và ở giữa mọi thứ đã đổi.
- **Ví dụ trong CUN:** token được xem một lần cho rẻ trước bcrypt, rồi kiểm tra lại dưới khóa; chỉ lần sau mới quyết định. Lệnh admin so `security_version` với lúc kiểm tra mật khẩu. [PasswordResetRaceTests](../backend/src/test/java/com/cun/ecommerce/identity/PasswordResetRaceTests.java) dựng đúng khoảng giữa đó.
- **Giới hạn:** phải nhớ kiểm tra lại đủ mọi điều kiện: trạng thái, thời hạn, đã dùng chưa.
- **Hỏi:** "Vì sao dùng `clock_timestamp()` thay cho `now()`?" **Đáp:** "`now()` là lúc transaction bắt đầu. Nếu nó chờ khóa lâu, token đã hết hạn mà `now()` vẫn nói là còn."

### 30.10 Vô hiệu phiên

- **Là gì, vì sao:** đổi mật khẩu mà phiên cũ vẫn sống thì kẻ trộm phiên không bị đuổi.
- **Ví dụ trong CUN:** sau khi đặt lại, mọi phiên cũ nhận 401, kể cả trình duyệt vừa làm việc đó. Dòng session vẫn nằm trong bảng; test thu hồi luôn quyền `DELETE` để chứng minh việc xóa không phải là thứ bảo vệ.
- **Giới hạn:** request đang chạy dở vẫn xong với quyền cũ.
- **Hỏi:** "Vì sao không tự đăng nhập sau khi đặt lại?" **Đáp:** "Link nằm trong hộp thư. Bắt đăng nhập lại thì link chỉ đổi được mật khẩu, không tạo ra phiên, và mỗi phiên vẫn chỉ sinh ra ở một chỗ."

### 30.11 Security version

- **Là gì, vì sao:** một số trên tài khoản, tăng mỗi khi quyền cũ phải hết hiệu lực. Phiên nhớ số lúc đăng nhập.
- **Ví dụ trong CUN:** đặt lại mật khẩu và cấp ADMIN đều tăng nó trong cùng transaction. Lệnh admin dùng nó theo hướng khác: số chưa đổi nghĩa là mật khẩu vừa kiểm tra vẫn đúng.
- **Giới hạn:** mỗi request phải đọc tài khoản một lần.
- **Hỏi:** "Vì sao không so `password_hash` cho xong?" **Đáp:** "Khóa tài khoản hoặc đổi role cũng phải kết thúc phiên, mà hash thì không đổi."

### 30.12 Leo thang đặc quyền

- **Là gì, vì sao:** một người có được quyền cao hơn mức được cấp.
- **Ví dụ trong CUN:** email chưa được xác minh, nên người khác có thể đã đăng ký bằng email của bạn. Nếu lệnh chỉ hỏi email, chính họ thành admin. [FirstAdminCommand](../backend/src/main/java/com/cun/ecommerce/identity/internal/application/FirstAdminCommand.java) cần cả mật khẩu và mã trong hộp thư, xóa các link đặt lại đang mở, và không tồn tại trong ứng dụng web.
- **Giới hạn:** ai có quyền vào database thì sửa thẳng được. Lệnh này chống nhầm lẫn và chống chiếm tài khoản, không chống người vận hành xấu.
- **Hỏi:** "Vì sao không để admin mặc định rồi bắt đổi mật khẩu?" **Đáp:** "Vì sẽ có lần không ai đổi. Mật khẩu mặc định nằm trong Git, và Git thì ai cũng đọc được."

### 30.13 Tác nhân trong audit

- **Là gì, vì sao:** mỗi bản ghi phải nói ai làm.
- **Ví dụ trong CUN:** đặt lại mật khẩu: tác nhân là chính tài khoản, vì người đó đã chứng minh giữ link. Cấp admin: tác nhân là `COMMAND`, không có tài khoản và không có correlation ID, vì không có request nào.
- **Giới hạn:** `COMMAND` không cho biết người nào ngồi trước terminal. Muốn biết phải xem log của máy chủ.
- **Hỏi:** "Vì sao không ghi tài khoản được cấp làm tác nhân?" **Đáp:** "Vì nó là đối tượng. Ghi như thế, bản ghi sẽ nói rằng một khách hàng tự cho mình quyền admin."

### 30.14 Secret trên dòng lệnh

- **Là gì, vì sao:** tham số nằm trong lịch sử shell và danh sách tiến trình; biến môi trường nằm trong `docker inspect` và tiến trình con.
- **Ví dụ trong CUN:** lệnh hỏi qua terminal, không hiện ký tự gõ. Không có terminal thì từ chối, vì khi đó mật khẩu phải đến từ một file hoặc pipe. Từ Java 22, `System.console()` có thể khác `null` cả khi không có terminal; với Java 21 thì chưa.
- **Giới hạn:** mật khẩu vẫn ở trong bộ nhớ dạng `String` cho tới khi tiến trình kết thúc, sau vài phút. Khi nâng Java phải xem lại điều kiện này; [CommandLineTests](../backend/src/test/java/com/cun/ecommerce/identity/CommandLineTests.java) sẽ đỏ nếu nó hỏng.
- **Hỏi:** "Vì sao `mysql -pSecret` là thói quen xấu?" **Đáp:** "Mọi người dùng trên máy có thể thấy nó trong `ps`, và shell lưu nó vào file lịch sử."

### 30.15 Dừng một executor

- **Là gì, vì sao:** `shutdown()` ngừng nhận việc mới nhưng **vẫn chạy hết hàng chờ**. `shutdownNow()` bỏ hàng chờ và gửi interrupt cho việc đang chạy. `awaitTermination()` chỉ chờ, hết giờ không huỷ gì cả.
- **Ví dụ trong CUN:** bản đầu của `ResetLinkWorker` dùng `setWaitForTasksToCompleteOnShutdown(true)` với 5 giây, tức là `shutdown()` rồi chờ. Sau 5 giây Spring đóng database, còn 100 việc chờ vẫn lần lượt chạy trên database đã đóng. Nay `stop()` gọi `shutdownNow()` trước, rồi chờ email đang gửi tối đa 5 giây.
- **Thứ tự đóng:** Spring huỷ bean theo chiều ngược với phụ thuộc: worker trước, repository và connection pool sau. Vì vậy `@PreDestroy` của worker là lúc cuối cùng còn chắc chắn có database.
- **Giới hạn:** interrupt chỉ là lời đề nghị. Đọc từ socket không nghe thấy nó, nên email đang gửi thường vẫn xong, và một mail server im lặng giữ luồng tới khi hết timeout. Muốn cắt ngay phải đóng socket. Vậy `shutdownNow()` **không bảo đảm** luồng dừng ngay, và 5 giây chỉ giới hạn thời gian *chờ*, không giới hạn thời gian *chạy*. Test hiện có chứng minh trường hợp kẹt ở SMTP; trường hợp luồng đang chờ khóa database lúc dừng thì chưa có test (để ở M2-10).
- **Hỏi:** "`awaitTermination(5s)` trả về `false` nghĩa là gì?" **Đáp:** "Việc vẫn đang chạy. Người gọi phải tự quyết định: huỷ, bỏ mặc hay chờ tiếp."

### Bài học từ lần làm này

- **Image nhỏ hơn thì ít lỗ hổng hơn.** Mailpit bản chính thức có ba lỗ hổng mức HIGH, tất cả nằm trong phần Alpine bao quanh nó. Chỉ giữ file chạy của Mailpit thì hết, và không phải thêm ngoại lệ CVE nào.
- **Thư viện cũng ghi log.** Ở mức TRACE, thư viện mail in nguyên email, kể cả link. Cố định mức của riêng nó thì người hạ mức log chung để tìm lỗi khác không vô tình làm lộ link.
- **Test cũ biết điều mới.** Hai test từng dùng `/password-resets` làm ví dụ "địa chỉ chưa mở", và một test cấm chữ "password" trong log lúc khởi động. Cả hai đỏ ngay. Cái đầu sửa ở test, cái sau sửa ở câu log.
- **Xanh chưa chắc đã kiểm tra.** Bỏ việc kết thúc các link khác sau khi đặt lại, mọi test vẫn xanh: chưa test nào dựng hai link đang mở. Chỉ khi cố ý làm hỏng code mới thấy lỗ hổng đó trong bộ test.
- **Test cũng có race.** Một test tìm câu "Reset link not sent" trong log và đôi khi bắt nhầm dòng muộn của test trước. Nó phải lọc theo request ID của chính nó, giống như người vận hành tìm log.

## 31. Hồ sơ, đổi mật khẩu và địa chỉ (M2-06)

**Đã có:** sửa tên hiển thị, đổi mật khẩu khi đã đăng nhập, sổ địa chỉ giao hàng. **Chưa có:** màn hình (M2-09), email báo mật khẩu vừa đổi, chép địa chỉ vào đơn hàng (M5).

Đọc theo thứ tự: [ProfileController](../backend/src/main/java/com/cun/ecommerce/identity/internal/web/ProfileController.java) → [ProfileService](../backend/src/main/java/com/cun/ecommerce/identity/internal/application/ProfileService.java) → [AccountChanges](../backend/src/main/java/com/cun/ecommerce/identity/internal/application/AccountChanges.java) → [AccountSession](../backend/src/main/java/com/cun/ecommerce/identity/internal/web/AccountSession.java) → [AddressService](../backend/src/main/java/com/cun/ecommerce/identity/internal/application/AddressService.java) → [Addresses](../backend/src/main/java/com/cun/ecommerce/identity/internal/persistence/Addresses.java) → [PasswordChangeTests](../backend/src/test/java/com/cun/ecommerce/identity/PasswordChangeTests.java) → [AddressTests](../backend/src/test/java/com/cun/ecommerce/identity/AddressTests.java).

### 31.1 IDOR và phân quyền theo đối tượng

- **Là gì, vì sao:** IDOR (Insecure Direct Object Reference): đổi ID trong đường dẫn là đọc được dữ liệu của người khác. Đăng nhập đúng và role đúng vẫn chưa đủ; phải hỏi "dòng này có phải của người này không".
- **Ví dụ trong CUN:** mọi câu SQL trong [Addresses](../backend/src/main/java/com/cun/ecommerce/identity/internal/persistence/Addresses.java) đều có `user_id = :owner`, và không có phương thức nào thiếu chủ sở hữu. Địa chỉ của người khác và địa chỉ không tồn tại đều là 404 giống hệt nhau.
- **Đánh đổi:** 404 làm người vận hành khó phân biệt "nhầm ID" với "đang dò ID". Bù lại, người dò không biết ID nào có thật.
- **Hỏi:** "UUID ngẫu nhiên thì cần gì kiểm tra chủ?" **Đáp:** "UUID v7 không phải bí mật: nó chứa thời gian và có thể lộ qua log hay ảnh chụp màn hình. ID khó đoán chỉ làm chậm, câu `WHERE` mới chặn."

### 31.2 Mass assignment

- **Là gì, vì sao:** client gửi thêm trường mà form không có, ví dụ `role`, và framework chép thẳng vào entity.
- **Ví dụ trong CUN:** [ProfileRequest](../backend/src/main/java/com/cun/ecommerce/identity/internal/web/ProfileRequest.java) chỉ có `displayName`. Trường lạ bị bỏ qua. Lớp thứ hai: câu `UPDATE` chỉ ghi tên, và `cun_app` không có quyền sửa `address.user_id`.
- **Đánh đổi:** phải viết riêng một record cho mỗi request thay vì dùng lại entity. Vài dòng code đổi lấy một danh sách trường đọc là thấy.
- **Hỏi:** "Sao không báo lỗi khi có trường lạ?" **Đáp:** "Báo lỗi cũng được, nhưng client mới gửi cho server cũ sẽ hỏng. Bỏ qua thì an toàn, miễn là trường lạ thật sự không có tác dụng, và có test chứng minh."

### 31.3 Ownership khác RBAC

- **Là gì, vì sao:** RBAC hỏi "loại người này được làm việc này không". Ownership hỏi "người này có phải chủ của dòng này không".
- **Ví dụ trong CUN:** các endpoint dưới `/me` không đòi role nào, chỉ đòi đăng nhập. ADMIN gọi địa chỉ của khách cũng nhận 404 ([AddressTests](../backend/src/test/java/com/cun/ecommerce/identity/AddressTests.java)).
- **Đánh đổi:** khi nhân viên hỗ trợ cần xem địa chỉ, phải làm một endpoint riêng có role và audit, không nới endpoint này.
- **Hỏi:** "Admin sao lại không xem được?" **Đáp:** "`/me` nghĩa là của tôi. Quyền của admin phải là một đường khác, có tên và có dấu vết."

### 31.4 Đổi mật khẩu khác đặt lại mật khẩu

- **Là gì, vì sao:** đổi: đã đăng nhập, chứng minh bằng mật khẩu cũ. Đặt lại: chưa đăng nhập, chứng minh bằng hộp thư.
- **Ví dụ trong CUN:** cả hai dùng chung [AccountSecurity](../backend/src/main/java/com/cun/ecommerce/identity/internal/persistence/AccountSecurity.java) để ghi hash và tăng version. Nhưng đổi mật khẩu thì trình duyệt này có phiên mới, còn đặt lại thì không ai được đăng nhập sẵn.
- **Đánh đổi:** bắt nhập mật khẩu cũ gây phiền cho người dùng, nhưng chặn được người ngồi vào máy đang mở.
- **Hỏi:** "Sai mật khẩu cũ sao không trả 401?" **Đáp:** "401 nghĩa là phiên không dùng được, client sẽ đăng xuất. Ở đây phiên vẫn tốt, chỉ một trường sai, nên là 400."

### 31.5 Session rotation và session fixation

- **Là gì, vì sao:** fixation: kẻ tấn công biết trước ID phiên rồi chờ nạn nhân đăng nhập vào đó. Rotation: thay phiên ở mỗi mốc quan trọng.
- **Ví dụ trong CUN:** `renew()` trong [AccountSession](../backend/src/main/java/com/cun/ecommerce/identity/internal/web/AccountSession.java) xóa phiên cũ và tạo phiên hoàn toàn mới. Chỉ đổi ID thì chưa đủ: một request đang chạy có thể ghi phiên cũ trở lại.
- **Đánh đổi:** phiên mới giữ giờ đăng nhập cũ. Nếu đặt lại giờ, cứ đổi mật khẩu là né được giới hạn 12 giờ.
- **Hỏi:** "Tạo phiên mới thất bại thì trả gì?" **Đáp:** "Vẫn 204, vì mật khẩu đã đổi thật. Trả 500 là nói sai. Cookie bị gỡ và người dùng đăng nhập lại."

### 31.6 Security version và phiên cũ

- **Là gì, vì sao:** mỗi phiên mang số version của tài khoản lúc nó sinh ra. Số trong database khác đi thì phiên chết.
- **Ví dụ trong CUN:** `UPDATE ... SET security_version = security_version + 1 ... RETURNING security_version`. Phiên mới nhận đúng số vừa trả về. [PasswordChangeTests](../backend/src/test/java/com/cun/ecommerce/identity/PasswordChangeTests.java) cho một lệnh khóa tài khoản chen vào giữa: phiên mới bị từ chối ngay.
- **Đánh đổi:** mỗi request tốn một truy vấn để so version.
- **Hỏi:** "Sao không đọc lại version mới nhất cho chắc?" **Đáp:** "Vì số mới nhất có thể là của lệnh khóa tài khoản. Lấy số đó thì phiên sống sót qua chính lệnh khóa."

### 31.7 Audit trong transaction

- **Là gì, vì sao:** bản ghi audit và hành động cùng thành công hoặc cùng bị hủy.
- **Ví dụ trong CUN:** [AccountChanges](../backend/src/main/java/com/cun/ecommerce/identity/internal/application/AccountChanges.java) ghi `PASSWORD_CHANGED` trong transaction đổi hash. Test làm hỏng bảng audit: hash và version giữ nguyên.
- **Đánh đổi:** audit hỏng thì không ai đổi được mật khẩu. CUN chọn vậy: thay đổi bảo mật không có dấu vết thì tệ hơn là tạm thời không đổi được.
- **Hỏi:** "Sao không ghi audit sau commit?" **Đáp:** "Tiến trình có thể chết ở giữa, và ta có một thay đổi không ai biết."

### 31.8 Khóa dòng (row-level locking)

- **Là gì, vì sao:** `SELECT ... FOR UPDATE` giữ một dòng tới hết transaction; người khác muốn khóa cùng dòng phải chờ.
- **Ví dụ trong CUN:** [AddressService](../backend/src/main/java/com/cun/ecommerce/identity/internal/application/AddressService.java) khóa dòng tài khoản trước mọi thay đổi địa chỉ. CUN dùng `FOR NO KEY UPDATE`, nhẹ hơn: không chặn việc thêm dòng có khóa ngoại trỏ tới tài khoản.
- **Đánh đổi:** thay đổi của cùng một người chạy lần lượt; người khác không bị ảnh hưởng. Khóa luôn lấy theo một thứ tự, tài khoản trước, nên không có deadlock.
- **Hỏi:** "Sao khóa tài khoản chứ không khóa địa chỉ?" **Đáp:** "Lúc thêm địa chỉ đầu tiên thì chưa có dòng địa chỉ nào để khóa."

### 31.9 Race khi đếm rồi mới thêm

- **Là gì, vì sao:** hai request cùng đếm được 19, cùng thêm, thành 21. Đếm và thêm phải là một bước.
- **Ví dụ trong CUN:** đếm sau khi đã giữ khóa. [AddressTests](../backend/src/test/java/com/cun/ecommerce/identity/AddressTests.java) gửi 10 request cùng lúc khi đang có 19: đúng một request thành công.
- **Đánh đổi:** giới hạn chỉ đúng nếu mọi nơi thêm địa chỉ đều lấy khóa. Database không tự giữ giùm con số 20.
- **Hỏi:** "`@Transactional` không đủ sao?" **Đáp:** "Không. Ở mức READ COMMITTED, hai transaction không thấy dòng chưa commit của nhau, nên cả hai vẫn đếm ra 19."

### 31.10 Partial unique index

- **Là gì, vì sao:** unique index chỉ tính những dòng thỏa một điều kiện.
- **Ví dụ trong CUN:** [V7](../backend/src/main/resources/db/migration/V7__create_address.sql): `UNIQUE (user_id) WHERE is_default`. Mỗi người nhiều nhất một mặc định, còn địa chỉ thường thì bao nhiêu cũng được.
- **Đánh đổi:** index kiểm tra ngay từng câu lệnh, không chờ cuối transaction. Nên phải bỏ mặc định cũ trước rồi mới đặt cái mới.
- **Hỏi:** "Đã có khóa rồi, cần index làm gì?" **Đáp:** "Khóa chỉ đúng khi mọi đoạn code đều nhớ dùng. Index giữ luật kể cả khi có người viết code quên."

### 31.11 Chuẩn hóa dữ liệu

- **Là gì, vì sao:** nhiều cách gõ, một cách lưu.
- **Ví dụ trong CUN:** [AddressRequest](../backend/src/main/java/com/cun/ecommerce/identity/internal/web/AddressRequest.java) đổi `+84 912.345.678` thành `0912345678`. Database chỉ nhận dạng đã chuẩn hóa, nên quên chuẩn hóa là lỗi ngay, không phải dữ liệu bẩn.
- **Đánh đổi:** không giữ lại cách người dùng gõ. Số nước ngoài bị từ chối, vì CUN chỉ giao trong nước.
- **Hỏi:** "Kiểm tra trước hay chuẩn hóa trước?" **Đáp:** "Chuẩn hóa trước. Nếu không, số đúng nhưng có dấu cách sẽ bị từ chối."

### 31.12 Rate limit cửa sổ cố định

- **Là gì, vì sao:** đếm trong một khoảng thời gian bắt đầu từ lần đầu; hết khoảng thì đếm lại từ 1.
- **Ví dụ trong CUN:** [PasswordChangeLimit](../backend/src/main/java/com/cun/ecommerce/identity/internal/application/PasswordChangeLimit.java): 5 lần sai trong 15 phút. Mỗi lần được đếm **trước** bcrypt, đúng thì trả lại một lần. Lần trả lại kèm `window_start`, nên kết quả đến muộn không làm giảm cửa sổ mới.
- **Đánh đổi:** quanh ranh giới hai cửa sổ có thể thử tới 10 lần. Cửa sổ trượt chính xác hơn nhưng phải lưu từng lần thử.
- **Hỏi:** "Sao không đếm sau khi biết là sai?" **Đáp:** "50 request cùng lúc sẽ đều qua cửa trước khi ai kịp đếm."

### 31.13 Rollback của transaction

- **Là gì, vì sao:** lỗi giữa chừng thì mọi thay đổi trước đó trong transaction biến mất.
- **Ví dụ trong CUN:** sửa địa chỉ thành mặc định: bỏ mặc định cũ trước, rồi mới thấy địa chỉ không tồn tại. Exception hủy tất cả, mặc định cũ còn nguyên ([AddressTests](../backend/src/test/java/com/cun/ecommerce/identity/AddressTests.java)).
- **Đánh đổi:** bộ đếm rate limit cố ý nằm **ngoài** transaction này. Nếu nằm trong, rollback xóa luôn lần thử và người đoán được thử mãi.
- **Hỏi:** "Spring rollback với mọi exception?" **Đáp:** "Mặc định chỉ với `RuntimeException` và `Error`. Checked exception thì vẫn commit, trừ khi khai báo `rollbackFor`."

### 31.14 PII và che dữ liệu trong log

- **Là gì, vì sao:** PII là dữ liệu chỉ ra một người: tên, số điện thoại, địa chỉ. Log được chép đi nhiều nơi và sống lâu, nên tốt nhất là không ghi.
- **Ví dụ trong CUN:** `toString()` của [Address](../backend/src/main/java/com/cun/ecommerce/identity/internal/domain/Address.java) không in giá trị nào. [AccountPrivacyTests](../backend/src/test/java/com/cun/ecommerce/identity/AccountPrivacyTests.java) gửi giá trị giả đi qua mọi kết quả rồi tìm chúng trong log của ứng dụng, log PostgreSQL, bảng audit và thông báo lỗi.
- **Đánh đổi:** tìm lỗi khó hơn vì không thấy giá trị sai. Bù bằng request ID, account ID và tên constraint.
- **Hỏi:** "Sao không ghi rồi che bằng regex?" **Đáp:** "Regex chỉ che mẫu mình đã nghĩ tới. Không ghi thì không có gì để sót."

## 32. Kiểm chứng quyền riêng tư (M2-07)

**Đã có:** ma trận "giá trị nào được nằm ở đâu", ma trận quyền database, và test đi qua mọi luồng của M2. **Chưa có:** thời hạn lưu dữ liệu (OQ-14), quy định ai được đọc log ở production (M9).

Đọc theo thứ tự: [M2_PRIVACY_VERIFICATION.md](M2_PRIVACY_VERIFICATION.md) → [Canaries](../backend/src/test/java/com/cun/fixture/Canaries.java) → [StoredValuesTests](../backend/src/test/java/com/cun/ecommerce/identity/StoredValuesTests.java) → [WrongInputTests](../backend/src/test/java/com/cun/ecommerce/identity/WrongInputTests.java) → [DatabaseRightsTests](../backend/src/test/java/com/cun/ecommerce/DatabaseRightsTests.java) → [PersonalDataInLogsTests](../backend/src/test/java/com/cun/ecommerce/identity/PersonalDataInLogsTests.java).

### 32.1 Privacy by design

- **Là gì, vì sao:** quyết định dữ liệu cá nhân được đi đâu ngay khi thiết kế, không phải dọn sau khi đã lộ. Dữ liệu đã vào log thì không gọi về được.
- **Ví dụ trong CUN:** cấu hình log an toàn có từ M2-01, trước khi bảng tài khoản nhận người dùng đầu tiên.
- **Đánh đổi:** chậm hơn lúc đầu. Bù lại, M2-07 không phải sửa dòng code production nào.
- **Hỏi:** "Làm sao biết thiết kế được tuân theo?" **Đáp:** "Có một bảng ghi từng giá trị được nằm ở đâu, và test so bảng đó với toàn bộ database, đúng cả hai chiều."

### 32.2 Data minimization

- **Là gì, vì sao:** chỉ thu và giữ thứ thật sự cần. Thứ không lưu thì không lộ.
- **Ví dụ trong CUN:** đổi tên và địa chỉ không ghi audit; audit không có IP; `auth_throttle` giữ hash của địa chỉ mạng thay vì địa chỉ.
- **Đánh đổi:** khi điều tra sẽ thiếu vài thông tin. Phải nối qua correlation ID sang log kỹ thuật, và log đó hết hạn trước.
- **Hỏi:** "Hash địa chỉ IP có phải ẩn danh không?" **Đáp:** "Không. IPv4 chỉ có khoảng 4 tỉ giá trị, thử hết được. Nó chỉ tránh việc đọc thấy ngay, nên vẫn phải xoá theo thời hạn."

### 32.3 PII và secret

- **Là gì, vì sao:** PII chỉ ra một người (email, số điện thoại). Secret cho phép làm một việc (mật khẩu, session ID, link đặt lại). Lộ secret thì đổi được, lộ PII thì không.
- **Ví dụ trong CUN:** email được nằm trong `user_account`, còn link đặt lại chỉ được lưu dạng SHA-256. Session ID là secret nhưng Spring Session lưu nguyên văn: giới hạn này được ghi rõ.
- **Đánh đổi:** hai loại cần hai cách bảo vệ. Hash dùng được cho secret, không dùng được cho địa chỉ giao hàng vì còn phải in ra.
- **Hỏi:** "Email là PII hay secret?" **Đáp:** "PII. Hệ thống không được dựa vào việc không ai biết email của bạn."

### 32.4 Synthetic canary

- **Là gì, vì sao:** một giá trị bịa, mới ở mỗi lần chạy, cho đi qua hệ thống rồi đi tìm. Thấy nó ở đâu là biết dữ liệu thật cũng tới đó.
- **Ví dụ trong CUN:** `StoredValuesTests` cho một người giả dùng mọi luồng, rồi tìm từng giá trị trong mọi cột của mọi bảng, kể cả trong cột byte.
- **Có và ở đâu:** tìm trong `pg_dump` chỉ biết giá trị có tồn tại. Muốn biết nó chỉ nằm ở đúng một cột thì phải tìm theo từng cột.
- **Đánh đổi:** chỉ tìm được dạng đã nghĩ tới. Giá trị bị mã hoá Base64 thì phép tìm này không thấy.
- **Hỏi:** "Sao không dùng một email cố định?" **Đáp:** "Giá trị cố định có thể nằm sẵn trong code hay tài liệu, và kết quả của lần chạy trước trông như lần này."

### 32.5 Negative testing và positive control

- **Là gì, vì sao:** test "không tìm thấy gì" xanh cả khi log rỗng hoặc đọc nhầm container. Positive control chứng minh phép tìm có thể tìm thấy.
- **Ví dụ trong CUN:** `WrongInputTests` tự gây một lỗi cast ở cuối. Nó phải thấy đúng lỗi đó trong log PostgreSQL, rồi mới được kết luận là trước đó không có lỗi nào.
- **Đánh đổi:** mỗi khẳng định "không có" phải kèm một khẳng định "có", nên test dài gấp đôi.
- **Test xanh vì sai lý do:** trước M2-07.1, test gửi `newPassword` là số kèm một link bịa. Server trả 400 vì link, không phải vì kiểu dữ liệu, nên bỏ hẳn lớp kiểm tra kiểu mà test vẫn xanh. Cách sửa: chỉ để một giá trị sai trong một request hợp lệ, và so đúng mã lỗi.
- **Hỏi:** "Test đỏ sau khi phá code là đủ chưa?" **Đáp:** "Chưa. Phải đỏ vì đúng lý do. Đỏ vì lỗi biên dịch hay hết RAM không chứng minh gì."

### 32.6 Secure logging

- **Là gì, vì sao:** log phải đủ để tìm lỗi mà không đủ để biết người dùng là ai.
- **Ví dụ trong CUN:** nginx chỉ ghi đường dẫn, không ghi query. Lỗi SQL còn tên constraint và SQLState, không còn giá trị.
- **Đánh đổi:** người vận hành phải tái hiện lỗi bằng dữ liệu giả thay vì đọc dữ liệu thật trong log.
- **Hỏi:** "Đặt mức INFO là an toàn chưa?" **Đáp:** "Chưa. Hibernate ghi lỗi trùng email ở mức ERROR. Phải thử từng thư viện, không đoán theo mức log."

### 32.7 Exception sanitization

- **Là gì, vì sao:** thông điệp của exception thường chứa SQL, email hoặc input. Làm sạch là giữ phần do code sinh ra và bỏ phần do dữ liệu sinh ra.
- **Ví dụ trong CUN:** [LoggableException](../backend/src/main/java/com/cun/ecommerce/common/LoggableException.java) chép class, stack frame, cause và suppressed, bỏ mọi thông điệp, giữ SQLState nếu đúng dạng mã.
- **Đánh đổi:** mất cả những thông điệp vô hại. Không có gì trong exception cho biết thông điệp nào vô hại.
- **Hỏi:** "Che bằng regex có được không?" **Đáp:** "Cho log thì không, vì regex chỉ che mẫu đã biết. CUN chỉ dùng regex ở một chỗ: output của chương trình test bị lỗi, nơi mọi dạng canary đều do mình đặt ra."

### 32.8 Prepared statement

- **Là gì, vì sao:** câu SQL và giá trị đi riêng. Tác dụng chính là chặn SQL injection; tác dụng phụ là câu SQL trong log chỉ có `$1`.
- **Ví dụ trong CUN:** mọi truy vấn dùng tham số. Nhưng `$1::uuid` với giá trị sai kiểu vẫn in giá trị đó ra log, nên ID được đổi sang `UUID` trong Java trước.
- **Đánh đổi:** không ghép được tên bảng hay tên cột bằng tham số. Khi cần, phải chọn từ một danh sách cố định.
- **Hỏi:** "Đã dùng prepared statement thì log chắc chắn sạch?" **Đáp:** "Không. Phần chi tiết của lỗi trùng khoá vẫn có giá trị, và lỗi sai kiểu nằm ngay trong thông điệp chính."

### 32.9 SQLState

- **Là gì, vì sao:** mã năm ký tự của chuẩn SQL cho loại lỗi. Mã không chứa dữ liệu và không đổi theo ngôn ngữ, khác với thông điệp.
- **Ví dụ trong CUN:** test quyền đòi đúng `42501` (thiếu quyền). Nếu chỉ đòi "có lỗi" thì gõ sai tên bảng (`42P01`) cũng làm test xanh.
- **Đánh đổi:** mã chỉ nói loại lỗi. Muốn biết luật nào bị vi phạm phải đọc thêm tên constraint.
- **Hỏi:** "23505 và 23514 khác gì?" **Đáp:** "23505 là trùng giá trị duy nhất, thường do người dùng hoặc do chạy song song. 23514 là vi phạm CHECK, thường nghĩa là code thiếu kiểm tra."

### 32.10 Least privilege

- **Là gì, vì sao:** mỗi thành phần chỉ có quyền nó cần, để một lỗi trong code không thành thảm hoạ.
- **Ví dụ trong CUN:** ba role: `cun_admin` tạo database, `cun_migration` sở hữu bảng, `cun_app` chỉ đọc và ghi. Test so **toàn bộ** danh sách quyền, nên thừa một quyền cũng đỏ.
- **Đánh đổi:** mỗi migration phải tự cấp quyền, quên là ứng dụng lỗi. Lỗi đó thấy ngay ở test, còn quyền thừa thì không ai thấy.
- **Hỏi:** "Vì sao phải kiểm tra cả PUBLIC?" **Đáp:** "Quyền cấp cho PUBLIC thuộc về mọi role, kể cả role tạo sau này. Xem quyền của riêng `cun_app` sẽ không biết nó tới từ đâu."

### 32.11 Quyền theo bảng và theo cột

- **Là gì, vì sao:** `GRANT UPDATE ON bảng` cho mọi cột, kể cả cột thêm sau này. `GRANT UPDATE (cột)` chỉ cho cột được nêu tên.
- **Ví dụ trong CUN:** `cun_app` sửa được `address.street` nhưng không sửa được `address.user_id`: không câu SQL nào của ứng dụng chuyển được địa chỉ sang người khác.
- **Đánh đổi:** thêm cột thì phải thêm quyền. Đổi email sau này sẽ cần một migration cấp quyền cho cột `email`.
- **Sửa một quyền đã cấp rộng:** M2-01 cấp UPDATE cả bảng `user_account`. V8 (M2-07.2) thu lại rồi cấp đúng năm cột. Không sửa V2, vì Flyway so checksum và database đã chạy V2 sẽ bị từ chối. JAR cũ vẫn chạy trên V8, vì nó chưa bao giờ dùng phần quyền bị thu.
- **Hỏi:** "Thu quyền một cột khi đã cấp cả bảng được không?" **Đáp:** "`REVOKE UPDATE (cột)` không có tác dụng khi quyền nằm ở mức bảng. Phải thu quyền bảng rồi cấp lại từng cột."

### 32.12 Transactional audit

- **Là gì, vì sao:** bản ghi audit nằm cùng transaction với hành động, nên hoặc có cả hai hoặc không có gì.
- **Ví dụ trong CUN:** `Propagation.MANDATORY` trong `AuditLog`: gọi ngoài transaction là lỗi ngay. Đổi thành `REQUIRES_NEW` thì `AuditTests` đỏ, vì hành động bị huỷ vẫn để lại dấu vết.
- **Đánh đổi:** bảng audit hỏng thì đổi mật khẩu cũng hỏng.
- **Hỏi:** "Sao không dùng `REQUIRED`?" **Đáp:** "`REQUIRED` tự mở transaction khi thiếu, nên che mất lỗi quên transaction."

### 32.13 Append-only audit

- **Là gì, vì sao:** chỉ thêm, không sửa, không xoá, để người chiếm được ứng dụng không xoá được dấu vết cũ.
- **Ví dụ trong CUN:** `cun_app` không có UPDATE, DELETE, TRUNCATE trên `audit_log`, và không đặt được `id` hay `created_at`, nên không ghi lùi ngày được.
- **Đánh đổi:** dữ liệu cá nhân lỡ ghi vào thì ứng dụng không xoá được. Vì vậy audit chỉ có ID và tên cố định.
- **Hỏi:** "Vậy audit không thể bị sửa?" **Đáp:** "Ứng dụng không sửa được. Chủ bảng và quản trị database vẫn sửa được. Muốn hơn nữa phải gửi bản sao tới nơi họ không có quyền."

### 32.14 Request ID và correlation ID

- **Là gì, vì sao:** cả hai nối các dòng log của một request. Khác nhau ở người tạo: request ID có thể do client gửi, correlation ID luôn do server tạo.
- **Ví dụ trong CUN:** client gửi số điện thoại làm request ID thì nó vào log kỹ thuật, nhưng audit chỉ nhận correlation ID, và kiểu cột `uuid` không chứa được chữ.
- **Đánh đổi:** hai ID cho một request, phải giải thích cho người mới.
- **Hỏi:** "Sao không bỏ hẳn ID của client?" **Đáp:** "Nó giúp client đối chiếu lỗi với log của họ. Chỉ cần không cho nó vào nơi không xoá được."

### 32.15 Defense in depth

- **Là gì, vì sao:** nhiều lớp độc lập, để một lớp hỏng thì lớp sau vẫn chặn.
- **Ví dụ trong CUN:** email trùng: `ON CONFLICT` không gây lỗi; nếu có lỗi thì driver bỏ chi tiết; PostgreSQL cũng bỏ chi tiết; exception được làm sạch trước khi ghi.
- **Đánh đổi:** các lớp che lỗi của nhau. Vì vậy phải gỡ từng lớp một trên bản sao để biết lớp đó còn sống.
- **Hỏi:** "Có lớp trong rồi, bỏ lớp ngoài được không?" **Đáp:** "Mỗi lớp chặn một đường khác nhau. Cấu hình driver không bảo vệ log của PostgreSQL."

### 32.16 Giới hạn của test bảo mật tự động

- **Là gì, vì sao:** test chỉ trả lời câu hỏi đã được đặt ra. Xanh nghĩa là "không thấy những lỗi đã nghĩ tới", không phải "an toàn".
- **Ví dụ trong CUN:** `WrongInputTests` lấy endpoint và trường từ `openapi.json`, nên endpoint mới tự được thử. Nhưng nó không tự nghĩ ra kiểu tấn công mới.
- **Đánh đổi:** test rộng thì chậm. CUN chạy phép phá code trên bản sao một lần cho mỗi task, không chạy trong CI.
- **Hỏi:** "Vậy cần thêm gì trước khi mở cho người dùng thật?" **Đáp:** "Người khác review, kiểm thử xâm nhập, giám sát, và quy định lưu trữ và truy cập log. Trong CUN đó là các cổng trước production ở M9."

## 33. Màn hình đăng nhập và phiên ở frontend (M2-08)

Code: [coordinator.ts](../frontend/src/shared/session/coordinator.ts), [features/auth](../frontend/src/features/auth). Thiết kế và giới hạn: [ARCHITECTURE.md](ARCHITECTURE.md#session-in-the-browser).

### 33.1 Input controlled và uncontrolled, React Hook Form

- **Là gì:** controlled thì React giữ giá trị và vẽ lại mỗi phím. Uncontrolled thì DOM giữ, code chỉ đọc khi cần.
- **Trong CUN:** React Hook Form dùng uncontrolled: gõ email không vẽ lại cả form. `field()` trong [form.ts](../frontend/src/shared/lib/form.ts) nối ô với luật "rời ô mới báo lỗi, đang sai thì báo theo từng phím".
- **Đánh đổi:** muốn hiện giá trị ở nơi khác phải theo dõi riêng (`watch`).
- **Hỏi:** "Sao không dùng `useState` cho từng ô?" **Đáp:** "Được với một ô. Với nhiều ô thì phải tự viết trạng thái lỗi, focus ô sai đầu tiên, trạng thái đang gửi."

### 33.2 Zod, resolver, và hai nơi kiểm tra

- **Là gì:** Zod mô tả luật bằng code. Resolver là cầu nối để React Hook Form hỏi Zod.
- **Client và server:** client kiểm tra để báo nhanh, server kiểm tra để an toàn. Ai cũng gọi được API mà không qua form. "Quá dễ đoán" chỉ server biết, vì danh sách nằm ở đó.
- **Đánh đổi:** cùng một luật viết hai lần thì có thể lệch. Vì vậy [password-vectors.json](../backend/src/test/resources/password-vectors.json) được test của cả Java và TypeScript đọc.

### 33.3 Code point, UTF-16 và byte

- `"😀".length` là 2 (UTF-16), số code point là 1, số byte UTF-8 là 4. "ế" có thể là 1 hoặc 3 code point, tuỳ bàn phím, nên phải chuẩn hoá NFC trước.
- **Trong CUN:** tối thiểu 15 đếm bằng code point, tối đa 72 đếm bằng byte vì bcrypt bỏ qua phần sau. Đổi `Array.from(x).length` thành `x.length` thì test "14 emoji" đỏ.

### 33.4 Sinh type và kiểm tra khi chạy

- Type sinh từ OpenAPI biến mất sau khi biên dịch. Nó bắt lỗi **code** lệch hợp đồng, không bắt lỗi **dữ liệu** sai.
- **Trong CUN:** `types.gen.ts` cho trình biên dịch, `parseUser` cho lúc chạy. CI sinh lại và so: đổi tên một trường trong `openapi.json` thì `api:check` đỏ.
- **Hỏi:** "Có type rồi sao còn parse?" **Đáp:** "Proxy có thể trả trang HTML với mã 200. Type không ngăn được điều đó."

### 33.5 Cookie và vòng đời CSRF

- `HttpOnly`: JavaScript không đọc được. `Secure`: chỉ đi qua HTTPS. `SameSite=Lax`: site khác gửi POST thì không kèm cookie.
- CSRF token nằm trong session, cookie `XSRF-TOKEN` chỉ chở nó tới JavaScript. Đăng nhập và đăng xuất xoá cookie này, nên luôn phải gọi `GET /auth/me` sau đó.
- **Hỏi:** "Có `SameSite` rồi còn cần token?" **Đáp:** "Trong CUN token còn một việc nữa: request của A mang token của A, nên server từ chối nếu cookie đã là của B."

### 33.6 Máy trạng thái của phiên

- Năm trạng thái, không phải hai. "Không hỏi được server" khác "chưa đăng nhập": mất mạng mà báo đã đăng xuất là nói sai.
- **Trong CUN:** đăng xuất mà không có trả lời thì hiện "Chưa xác nhận được đăng xuất", vì người dùng có thể sắp rời máy công cộng.

### 33.7 Route guard, chuyển hướng an toàn, SPA routing

- Guard chỉ để tiện: ai cũng sửa được JavaScript trên máy họ. Server mới quyết định quyền.
- `next` nằm trong địa chỉ nên người lạ viết được. `//evil.example`, `/\evil.example` đều dẫn ra ngoài. CUN chỉ nhận những ký tự chắc chắn an toàn, thay vì tìm và chặn mẫu xấu.
- SPA: tải lại `/login` là hỏi server một file không tồn tại, nên nginx phải trả `index.html`.

### 33.8 Race giữa các tab, Web Locks và BroadcastChannel

- **Vấn đề:** các tab chung cookie nhưng không chung bộ nhớ. Tab 1 đăng xuất A, tab 2 đăng nhập B, tab 1 còn nút "Đổi mật khẩu" của A.
- **Web Locks:** một khoá chung cho mọi tab; tab đóng thì trình duyệt tự nhả. **BroadcastChannel:** gửi tin cho tab khác.
- **Khoá chưa đủ:** chờ khoá xong thì phiên có thể đã khác. Vì vậy mỗi thao tác nhớ `generation` lúc bấm và so lại trước khi gửi.
- **Deadlock:** hai tab cùng giữ khoá chung và cùng xin khoá riêng thì chờ nhau mãi. `send` nhả khoá chung trước rồi mới xin khoá riêng.
- **Giới hạn:** đóng tab không huỷ được việc server đang làm. Chromium còn tự gửi lại POST khi kết nối bị cắt mà chưa có trả lời: đo được một `fetch`, hai request. Đơn hàng vì vậy cần idempotency key.
- **Hỏi:** "Sao không dùng `localStorage` làm khoá?" **Đáp:** "Tab bị đóng giữa chừng thì khoá còn mãi, và đọc rồi ghi không phải một bước."

### 33.9 Huỷ query và làm mới query

- `cancelQueries` bỏ câu trả lời đang tới, `removeQueries` xoá dữ liệu đã có, `invalidateQueries` đánh dấu cũ rồi tải lại nhưng **vẫn hiện** dữ liệu cũ.
- **Trong CUN:** đổi người dùng thì phải huỷ và xoá. Chỉ `invalidate` thì B thấy địa chỉ của A trong chốc lát.

### 33.10 Content Security Policy

- **Là gì:** server nói với trình duyệt nguồn nào được chạy. Kẻ tấn công chèn được `<script>` thì script đó vẫn không chạy.
- **Trong CUN:** không `unsafe-inline`, không `unsafe-eval`. Zod mặc định thử `new Function`, nên phải bật `jitless`. `style={{…}}` của React vẫn chạy, vì React đặt qua JavaScript chứ không viết vào HTML.
- **Đánh đổi:** thêm nguồn mới, như ảnh từ nơi khác, là phải sửa chính sách.

### 33.11 Accessibility và focus

- Đổi trang trong SPA không tải lại, nên trình đọc màn hình không biết. CUN đưa focus tới `h1`.
- Lỗi nối với ô bằng `aria-describedby`; nút đang chờ dùng `aria-disabled` để không mất focus.
- **Hỏi:** "axe xanh là đạt WCAG AA?" **Đáp:** "Không. axe chỉ thấy một phần. Còn bàn phím, zoom, và trình đọc màn hình, phần cuối CUN chưa thử."

### 33.12 MSW và trình duyệt thật

- MSW nhanh và chọn được thứ tự trả lời, nhưng jsdom không có Web Locks, bố cục hay CSP. Test bằng khoá giả chỉ chứng minh code đúng **nếu** khoá thật giống vậy.
- **Trong CUN:** cùng một backend giả chạy sau MSW và sau server thật cho Edge. Lỗi "mở liên kết đặt lại thứ hai trong cùng tab thì trang không đổi" chỉ trình duyệt thật tìm ra.

### 33.13 Callback bất đồng bộ và vòng đời component

- **Vấn đề:** `await` xong thì thế giới có thể đã khác. Component bị gỡ không làm dừng hàm đang chờ; `navigate()` và biến toàn cục vẫn có tác dụng.
- **Trong CUN:** gửi form của liên kết A, mở liên kết B, rồi A mới trả lời. Bản cũ xoá token của B và đưa người dùng đi chỗ khác. Đăng ký cũng có lỗi cùng loại.
- **Cách nghĩ:** sau mỗi `await`, hỏi "kết quả này còn thuộc về màn hình đang hiện không?".
- **StrictMode** chạy effect hai lần khi phát triển, nên cờ "đang hiện" phải đặt lại trong effect, không chỉ lúc khởi tạo.

### 33.14 Cô lập luồng nhạy cảm bằng danh tính

- **Ý tưởng:** mỗi liên kết là một object không đổi. So `link === present` là biết luồng cũ hay mới; không cần so token.
- **Vì sao không dùng biến `token` chung:** form của A đọc biến lúc gửi, mà validation là bất đồng bộ, nên có thể gửi token của B với mật khẩu gõ cho A.
- **Giới hạn:** không hoàn tác việc backend đã làm. Mật khẩu của A vẫn đổi; chỉ giao diện của B không bị đụng.

### 33.15 Fail-open và fail-closed

- **Fail-open:** kiểm tra hỏng thì cho qua. **Fail-closed:** kiểm tra hỏng thì từ chối.
- **Lỗi thật:** `refresh()` nuốt lỗi và trả về trạng thái cũ, `read()` thấy hàm chạy xong nên tưởng đã kiểm tra. Trang của An nhận dữ liệu của Bình.
- **Bẫy nhỏ:** `undefined === undefined` là đúng. "Hai bên đều không có token" không phải "hai bên giống nhau".
- **Đánh đổi:** fail-closed có lúc báo "Không kết nối được" dù phiên vẫn tốt. Với dữ liệu cá nhân thì đáng.

### 33.16 Xác nhận lại phiên khi đọc dữ liệu riêng

- Kiểm tra **trước** để không gửi nhầm, kiểm tra **sau** vì cookie có thể đổi trong lúc chờ. Thiếu một trong hai đều có test đỏ.
- Lỗi thì ném ra, không trả về dữ liệu; React Query vì vậy không có gì để cất vào cache.
- **Hỏi:** "Sao không khoá luôn như khi ghi?" **Đáp:** "Đọc nhiều và chậm; giữ khoá thì đăng xuất phải chờ mọi lần tải. Đọc nhầm thì bỏ kết quả được, ghi nhầm thì không."

### 33.17 HTTP status và mã lỗi là một cặp

- Mã `CSRF_TOKEN_INVALID` với 403 nghĩa là "chưa làm gì, gửi lại được". Cùng mã đó với 500 thì không chứng minh điều gì, và gửi lại có thể làm việc hai lần.
- **Trong CUN:** bảng `STATUS_OF` ghi status duy nhất của từng mã mà frontend dựa vào. Sai cặp thì coi như trả lời hỏng. `hasCode()` chỉ nhận mã có trong bảng, nên quên khai báo là TypeScript báo lỗi.

## 34. Màn hình tài khoản và địa chỉ (M2-09)

Code: [features/account](../frontend/src/features/account), [account.tsx](../frontend/src/shared/session/account.tsx), [accounts.spec.ts](../frontend/browser/accounts.spec.ts). Kết quả kiểm thử: [M2_PLAN.md](M2_PLAN.md#m2-09-evidence). Zod, React Hook Form và Unicode đã có ở mục 33; đây chỉ là phần mới.

### 34.1 Protected route và nested layout

- **Là gì:** route cha vẽ khung chung (header, menu), `<Outlet>` là chỗ cho trang con. Guard là một route cha quyết định có vẽ con hay không.
- **Cơ chế:** đổi từ Hồ sơ sang Địa chỉ thì chỉ phần trong `Outlet` thay, menu giữ nguyên trạng thái.
- **Trong CUN:** `AccountLayout` → `RequireLogin` → trang. Phần bên trong có `key` là ID tài khoản: đổi tài khoản thì React bỏ hết và vẽ mới, nên chữ An đang gõ không thể còn lại trước mắt Bình.
- **Đánh đổi:** một guard cho mọi trang thì không quên được, nhưng trang nào cần luật khác phải nằm ngoài.
- **Hỏi:** "Guard có bảo vệ dữ liệu không?" **Đáp:** "Không. Ai cũng gọi được API bằng curl. Guard để tiện, backend mới quyết định."

### 34.2 Form state và dữ liệu server thay đổi bên dưới

- **Là gì:** form giữ bản nháp, cache giữ bản của server. Hai thứ có thể lệch nhau.
- **Trong CUN:** trang Sửa giữ `original` lúc mở trong RAM. Tab khác đổi tên thì ô tên chỉ cập nhật khi người dùng **chưa gõ gì**.
- **Lý do:** ghi đè chữ đang gõ là lỗi khó chịu nhất của form. Bỏ qua thay đổi của server là lỗi mất dữ liệu.
- **Đánh đổi:** phải quyết định cho từng form, không có mặc định đúng cho mọi nơi.
- **Hỏi:** "Sao không cho form đọc thẳng từ cache?" **Đáp:** "Mỗi lần tải lại sẽ xoá chữ đang gõ."

### 34.3 React Hook Form và Zod với luật có sẵn ở server

- **Cơ chế:** Zod trả danh sách lỗi theo tên trường; `setError` đưa lỗi của server vào đúng ô đó, nên cả hai loại lỗi hiện giống nhau.
- **Trong CUN:** `CURRENT_PASSWORD_WRONG` hiện tại ô mật khẩu hiện tại. Mật khẩu hiện tại chỉ kiểm tra "có nhập" và 72 byte, **không** kiểm tra 15 ký tự: mật khẩu cũ có thể ngắn hơn luật mới.
- **Đánh đổi:** luật viết hai lần, nên phải có test ở biên cho cả hai phía.
- **Hỏi:** "Kiểm tra bất đồng bộ của form gây rủi ro gì?" **Đáp:** "Giữa lúc bấm và lúc gửi có một khoảng hở, phiên có thể đổi. Xem 34.6."

### 34.4 Unicode trong địa chỉ và số điện thoại

- **Trong CUN:** tên người nhận tối đa 100 **code point**, như PostgreSQL đếm, nên emoji là 1. Số điện thoại bỏ khoảng trắng Unicode và dấu chấm, đổi `+84` thành `0`. Chữ số Ả Rập bị từ chối: `\d` của JavaScript chỉ là 0–9.
- **Đánh đổi:** chuẩn hoá ở client để xem trước, nhưng bản của server mới là bản lưu.
- **Hỏi:** "`maxLength` của HTML có đủ không?" **Đáp:** "Không. Nó đếm UTF-16 và cắt chữ khi dán mà không báo."

### 34.5 Query key và cache invalidation

- **Là gì:** key là danh tính của dữ liệu trong cache. Invalidate là "cũ rồi, đọc lại". Remove là "không được phép còn".
- **Lỗi đã gặp:** khi phiên đổi, CUN xoá cache, nhưng trang đang mở không tự đọc lại, vì với nó key vẫn như cũ. Cách sửa: key có thêm **số của phiên**. Phiên mới thì key mới, nên trang đọc lại; câu trả lời muộn ghi vào key cũ, nơi không ai nhìn.
- **Đánh đổi:** đọc lại nhiều hơn mức tối thiểu.
- **Hỏi:** "Thiếu ID người dùng trong key thì sao?" **Đáp:** "Người đăng nhập sau có thể thấy dữ liệu của người trước."

### 34.6 Session generation và gắn việc với tài khoản

- **Là gì:** generation là con số tăng mỗi khi phiên đổi. Việc cũ mang số cũ thì bị bỏ.
- **Chưa đủ ở đâu:** số được đọc lúc **bắt đầu gọi**, còn người dùng bấm **trước đó**. Vì vậy trang gửi kèm ID tài khoản mà nó được vẽ cho.
- **Hỏi:** "Vì sao không chỉ dùng ID tài khoản?" **Đáp:** "Cùng tài khoản nhưng phiên mới thì câu trả lời của phiên cũ vẫn phải bỏ. Hai thứ trả lời hai câu hỏi khác nhau."

### 34.7 Web Locks và BroadcastChannel

- **Cơ chế:** Web Locks cho mọi tab cùng origin xếp hàng; tab đóng thì khoá tự nhả. BroadcastChannel báo cho tab khác. Khoá lo **thứ tự**, tin nhắn lo **biết để hỏi lại**.
- **Trong CUN:** đổi mật khẩu giữ khoá tới khi `GET /auth/me` xong. Tin nhắn chỉ là chữ `changed`, không có tên hay email. Test 4 có một tab "điếc" không nghe tin nào, và nó vẫn không gửi nhầm.
- **Đánh đổi:** chỉ có trong một trình duyệt. Hai thiết bị vẫn cần server bảo vệ.
- **Hỏi:** "Sao không khoá bằng `localStorage`?" **Đáp:** "Không có thao tác 'kiểm tra rồi ghi' nguyên tử, và tab chết thì khoá kẹt."

### 34.8 Race condition

- **Là gì:** kết quả phụ thuộc thứ tự mà không ai kiểm soát.
- **Trong CUN:** đăng xuất ở tab A trong lúc tab B đổi mật khẩu. Hai thứ tự cho hai kết quả, cả hai đều phải đúng và đều có test.
- **Hỏi:** "Vô hiệu hoá nút có chống được race không?" **Đáp:** "Chỉ trong một tab, và chỉ với cú bấm thứ hai."

### 34.9 Lost update và optimistic locking

- **Là gì:** hai người cùng mở, cùng lưu, người lưu sau xoá thay đổi của người trước mà không biết. Optimistic locking gửi kèm phiên bản đã đọc; server từ chối nếu đã khác.
- **Trong CUN:** API địa chỉ không có phiên bản. Trang đọc lại ngay trước khi lưu và so. Cách này **thu hẹp** khoảng hở, không đóng được nó: vẫn còn vài mili giây giữa lần đọc và lệnh `PUT`.
- **Lý do chấp nhận:** một người sửa địa chỉ của chính mình. Với sản phẩm và tồn kho thì không chấp nhận.
- **Hỏi:** "Đóng hẳn bằng cách nào?" **Đáp:** "`UPDATE … WHERE id = ? AND version = ?` trong một câu, và `If-Match` ở API."

### 34.10 Idempotency và việc không tự gửi lại

- **Là gì:** idempotent là làm hai lần cũng như một. `PUT`, `DELETE` thường có tính này, `POST` thì không.
- **Trong CUN:** `POST` địa chỉ mà mất câu trả lời thì **không gửi lại**: có thể thành hai địa chỉ. Trang nói "chưa rõ" và chỉ tới danh sách.
- **Đánh đổi:** người dùng phải tự xem. Đơn hàng ở M5 sẽ dùng idempotency key vì hậu quả lớn hơn.
- **Hỏi:** "Timeout nghĩa là thất bại?" **Đáp:** "Không. Nghĩa là không biết."

### 34.11 Dialog gốc của trình duyệt

- **Cơ chế:** `showModal()` đưa hộp lên lớp trên cùng, chặn phần phía sau, giữ focus, nghe phím Escape.
- **Trong CUN:** focus bắt đầu ở "Giữ lại", nút không gây hại. Đang xoá thì Escape không đóng. Thẻ đã xoá thì focus về tiêu đề, vì nút cũ không còn.
- **Đánh đổi:** jsdom không có `showModal`, nên hành vi thật chỉ kiểm được trong trình duyệt.
- **Hỏi:** "Sao không dùng `div` với `role=dialog`?" **Đáp:** "Phải tự viết bẫy focus, Escape và chặn nền, và dễ thiếu một thứ."

### 34.12 Quyền riêng tư ở frontend

- **Trong CUN:** địa chỉ, số điện thoại, mật khẩu chỉ ở RAM. Không vào storage, `history.state` hay tin nhắn giữa các tab. Hết phiên thì form bị xoá.
- **Đánh đổi:** người đang gõ dở mất chữ khi hết phiên. Chủ dự án chọn điều này vì máy có thể dùng chung.
- **Hỏi:** "Sao không lưu nháp vào `localStorage`?" **Đáp:** "Nó còn lại sau khi đăng xuất, và mọi script trên trang đọc được."

### 34.13 Browser E2E và điều khiển thứ tự

- **Cơ chế:** muốn thử "câu trả lời đến muộn" thì phải giữ được nó. CUN đặt một proxy nhỏ giữa trình duyệt và nginx, giữ đúng một request rồi thả.
- **Lý do:** không cần cửa sau trong sản phẩm, và cookie tới trình duyệt đúng lúc như mạng thật.
- **Hai lỗi thật nó tìm ra:** thẻ "vừa lưu" giành focus lần thứ hai và làm menu đóng; mô hình backend trong test xoá cookie, còn backend thật thì không.
- **Đánh đổi:** chậm và nhiều phần phải chạy cùng lúc, nên chỉ một hành trình, không phải mọi trường hợp.
- **Hỏi:** "Test xanh với backend giả chứng minh gì?" **Đáp:** "Rằng client đúng **với mô hình đó**. Phải có ít nhất một lần chạy với backend thật."

### 34.14 Giá trị trong ô nhập không phải là chữ của trang

- **Là gì:** `textContent` là chữ nằm giữa các thẻ. Chữ người dùng gõ nằm ở thuộc tính `value` của ô nhập, không thuộc `textContent`.
- **Lỗi đã gặp:** test tìm "Bí mật chưa gửi" bằng `getByText`, không thấy, nên xanh. Khi cố tình giữ form của An lại cho Bình, test đó **vẫn xanh**.
- **Trong CUN:** test giữ tham chiếu tới đúng ô đó và đòi `isConnected` là `false`, rồi đọc cả chữ lẫn mọi `value`.
- **Đánh đổi:** test biết nhiều hơn về cấu trúc trang, nhưng chứng minh đúng điều cần chứng minh.
- **Hỏi:** "Làm sao biết một assertion kiểu 'không có' thật sự kiểm tra gì đó?" **Đáp:** "Cài lỗi vào và xem nó có đỏ không. Nếu không đỏ, nó chẳng nói gì."

### 34.15 Cache của phiên này và phiên kia

- **Cơ chế:** key có số của phiên, và coordinator bỏ câu trả lời của phiên cũ. Hai lớp độc lập.
- **Lỗi đã gặp:** test thả câu trả lời muộn của An **trước** khi danh sách của Bình tải xong. Dữ liệu của Bình ghi đè ngay, nên trạng thái cuối sạch và lỗi bị che.
- **Trong CUN:** test đợi danh sách của Bình rồi mới thả, và ghi lại **mọi** trạng thái của trang bằng `MutationObserver`.
- **Đánh đổi:** cache chỉ được soi ở tầng Vitest. Muốn soi trong trình duyệt thật thì phải thêm cửa sau vào sản phẩm, và CUN không làm vậy.
- **Hỏi:** "Trạng thái cuối sạch có nghĩa là không rò?" **Đáp:** "Không. Chỉ nghĩa là lúc nhìn thì không thấy."

### 34.16 Khi không biết một thay đổi đã xảy ra hay chưa

- **Là gì:** gửi lệnh đổi mà không có câu trả lời thì có ba khả năng: chưa tới, tới và bị từ chối, tới và đã làm.
- **Lỗi đã gặp:** thông báo cũ bảo "thử lại, nếu mật khẩu hiện tại bị báo sai thì mật khẩu mới đã có hiệu lực". Suy luận này sai: gõ nhầm cũng bị báo sai y như vậy.
- **Trong CUN:** ba câu khác nhau cho ba điều khác nhau: "đã đổi", "chưa rõ đã đổi hay chưa", "đã đổi nhưng chưa rõ phiên". Đường kiểm tra là đăng nhập lại, nơi mật khẩu đúng tự chứng minh.
- **Tương tự:** tên đã lưu mà đọc lại thất bại thì nói cả hai điều. Nút trong thông báo chỉ **đọc**, không gửi lại lệnh lưu.
- **Hỏi:** "Bằng chứng nào mới đủ?" **Đáp:** "Một kết quả chỉ có thể xảy ra trong đúng một trường hợp."

## 35. Nghiệm thu một milestone (M2-10)

Kết quả và số đo: [M2_COMPLETION_REPORT.md](M2_COMPLETION_REPORT.md). Mục này giải thích cách nghĩ phía sau.

### 35.1 Acceptance testing

- **Là gì:** kiểm tra sản phẩm có đúng **yêu cầu** không, chứ không phải code có chạy không.
- **Cơ chế:** đi từ từng yêu cầu ra bằng chứng. Yêu cầu nào không có bằng chứng là chưa đạt, dù mọi test đều xanh.
- **Trong CUN:** CI xanh 8/8, nhưng ID-21 chưa có test nào gửi request có phiên trong lúc database tắt. Chỉ khi đi từ yêu cầu mới thấy lỗ này.
- **Đánh đổi:** tốn thời gian mà không thêm tính năng. Bù lại, milestone sau không xây trên phần chưa chắc.
- **Hỏi:** "Test xanh hết sao còn phải nghiệm thu?" **Đáp:** "Test chỉ trả lời câu hỏi đã được viết ra. Nghiệm thu tìm câu hỏi còn thiếu."

### 35.2 Definition of Done

- **Là gì:** danh sách điều kiện để gọi một việc là xong, chốt **trước** khi làm.
- **Trong CUN:** xong nghĩa là có test, tài liệu đúng, CI xanh, có người review độc lập và đã merge. Vì vậy tác vụ ở trạng thái IN REVIEW tới khi merge.
- **Đánh đổi:** chậm hơn "chạy được là xong", nhưng không để nợ ẩn.
- **Hỏi:** "Ai quyết định là xong?" **Đáp:** "Danh sách quyết định, người review xác nhận. Người viết code không tự duyệt mình."

### 35.3 Traceability matrix

- **Là gì:** bảng nối yêu cầu → test → bằng chứng → trạng thái.
- **Trong CUN:** sáu trạng thái. PARTIAL và ACCEPTED LIMITATION quan trọng nhất, vì chúng nói thật phần còn thiếu. Ví dụ: khoá tài khoản mới được thử bằng SQL, màn hình cho admin tới M7 mới có.
- **Đánh đổi:** bảng cũ đi nhanh nếu không cập nhật cùng code.
- **Hỏi:** "Khác gì phần trăm coverage?" **Đáp:** "Coverage đếm dòng code đã chạy. Ma trận đếm yêu cầu đã chứng minh. Dòng code thiếu hẳn thì coverage không thấy."

### 35.4 Fresh clone và reproducible build

- **Là gì:** người mới chỉ với repository và tài liệu dựng được hệ thống. Reproducible nghĩa là cùng commit cho cùng kết quả.
- **Cơ chế:** `package-lock.json`, Maven Wrapper, phiên bản image và `.node-version` khoá đầu vào.
- **Trong CUN:** clone mới có mật khẩu, cổng, project Compose, cache Maven và npm riêng. JDK, Docker, base image và Windows thì **dùng lại**, nên đây không phải máy mới hoàn toàn.
- **Đánh đổi:** tải lại mọi thư viện nên lâu, nhưng phát hiện thứ "chỉ có trên máy tôi".
- **Hỏi:** "Fresh clone khác máy sạch thế nào?" **Đáp:** "Clone mới kiểm tra repository. Máy sạch kiểm tra thêm công cụ và hệ điều hành. Phải nói rõ mình đã làm cái nào."

### 35.5 Regression, integration và E2E

- **Là gì:** regression là chạy lại để biết thứ cũ còn đúng. Integration là vài phần thật ghép với nhau. E2E là đi từ trình duyệt tới database.
- **Trong CUN:** test nhanh không cần Docker, test với PostgreSQL thật, rồi `test-stack.ps1` với image thật và Edge. Càng lên cao càng ít test và càng chậm.
- **Đánh đổi:** E2E tìm lỗi ghép nối mà tầng dưới không thấy, nhưng khi đỏ thì khó biết đỏ ở đâu.
- **Hỏi:** "Sao không viết toàn E2E?" **Đáp:** "Chậm, khó tạo tình huống hiếm, và khó chỉ ra nguyên nhân."

### 35.6 Negative testing

- **Là gì:** cố tình làm hỏng code để xem test có đỏ không.
- **Cơ chế:** chạy bản đúng trước (đối chứng xanh), rồi từng bản lỗi. Lỗi mà test vẫn xanh là lỗ hổng của **test**.
- **Trong CUN:** script hệ thống có một script thứ hai chuyên kiểm tra nó.
- **Bẫy:** một lần thử có bốn check đỏ, nhưng ba check đỏ vì bản sao thiếu `node_modules`. Chỉ được tính check đỏ **vì lỗi đã cài**.
- **Đánh đổi:** chỉ chứng minh cho những lỗi mình nghĩ ra.
- **Hỏi:** "Vì sao cần đối chứng?" **Đáp:** "Nếu bản đúng cũng đỏ thì màu đỏ của bản lỗi không nói gì."

### 35.7 Failure injection

- **Là gì:** gây sự cố thật trong lúc chạy: tắt database, giữ khoá, để mail server im lặng.
- **Trong CUN:** ID-21 tắt container `db` ba vòng khi đang có người đăng nhập. Người đó phải nhận lỗi đủ, không bị coi là khách, và phiên cũ phải dùng lại được.
- **Lý do ba vòng:** kết nối hỏng có thể còn trong pool. Một lần may mắn không chứng minh gì.
- **Đánh đổi:** cần môi trường dùng một lần. Không bao giờ làm trên database đang dùng.
- **Hỏi:** "Vì sao lỗi database không được thành 401?" **Đáp:** "401 nói 'bạn chưa đăng nhập', là sai sự thật. Frontend sẽ xoá phiên và người dùng mất việc đang làm."

### 35.8 Connection pool sau sự cố

- **Là gì:** pool giữ sẵn kết nối. Database tắt thì các kết nối đó chết mà pool chưa biết.
- **Cơ chế:** HikariCP kiểm tra kết nối khi lấy ra, bỏ cái chết và mở cái mới, chờ tối đa `connection-timeout` (CUN: 5 giây) rồi báo lỗi.
- **Trong CUN:** trên máy phát triển, PostgreSQL nhận kết nối lại sau 0,6 giây và backend trả lời sau 2,4–3,6 giây khi hỏi chồng nhau. Script hỏi **lần lượt** đo ra tới 8,2 giây; CI đo ra 0,8–4,9 giây. **Giả thuyết**, chưa chứng minh: request đang chờ che mất lúc hệ thống đã sống lại. Cùng một code mà ba con số, nên luôn ghi kèm môi trường và cách đo.
- **Đánh đổi:** timeout dài thì ít lỗi giả nhưng request treo lâu và chiếm thread. Ngắn thì báo lỗi nhanh.
- **Hỏi:** "Hồi phục chậm thì tăng timeout nhé?" **Đáp:** "Đo trước đã: chậm vì database khởi động, vì pool hay vì cách đo? Đổi số khi chưa biết nguyên nhân chỉ làm đẹp kết quả."

### 35.9 Graceful shutdown

- **Là gì:** ngừng nhận việc mới, làm nốt việc đang làm trong một thời hạn, rồi mới tắt.
- **Trong CUN:** Docker gửi SIGTERM và chờ tối đa 35 giây. Web server xong trước, rồi worker gửi link được chờ 5 giây, sau đó mới đóng pool. Yêu cầu còn trong hàng bị bỏ và được đếm vào log. Container dừng sau 5,6 giây trên máy phát triển, 5,2 giây trong CI.
- **Đánh đổi:** link chưa gửi thì mất, người dùng phải xin lại. Muốn không mất thì phải lưu hàng đợi vào database.
- **Hỏi:** "Hết 5 giây thì worker đã dừng?" **Đáp:** "Không. Hết 5 giây nghĩa là **ứng dụng thôi chờ**. Thread có thể vẫn chạy."

### 35.10 Thread interruption

- **Là gì:** `interrupt()` chỉ đặt một lá cờ. Nó không giết thread.
- **Cơ chế:** `sleep`, `wait` hay hàng đợi thấy cờ thì ném lỗi. Đọc socket kiểu cũ thì không để ý. Driver PostgreSQL đang chờ câu trả lời thuộc loại sau.
- **Trong CUN:** test chứng minh hai worker **vẫn chờ khoá** sau `shutdownNow()`: PostgreSQL vẫn thấy hai câu lệnh bị chặn.
- **Đánh đổi:** Java chọn cách hợp tác vì giết thread giữa chừng để lại dữ liệu dở dang.
- **Hỏi:** "Vậy `shutdownNow()` làm được gì?" **Đáp:** "Bỏ hàng đợi và đặt cờ. Việc đang làm có dừng hay không là do việc đó."

### 35.11 Row lock của PostgreSQL qua JDBC

- **Là gì:** `SELECT … FOR NO KEY UPDATE` giữ dòng tới khi transaction kết thúc. Ai cần cùng khoá thì chờ.
- **Cơ chế:** có ba bên: thread Java, kết nối mạng, và tiến trình PostgreSQL. Cắt kết nối làm thread Java hết chờ ngay, nhưng tiến trình PostgreSQL đang chờ khoá có thể chưa biết.
- **Trong CUN:** khi khoá bị giữ mãi, pool đóng ở giây 5,02, thread Java kết thúc ở giây 5,04, còn câu lệnh trong PostgreSQL **vẫn chờ** ở giây 8. Khoá nhả thì nó bị huỷ, không ghi gì. Đó là ba thời điểm khác nhau.
- **Đánh đổi:** `lock_timeout` giới hạn được thời gian chờ, nhưng thêm một loại lỗi phải xử lý. CUN chưa đặt.
- **Lỗi đã gặp:** test hỏi `connection.isValid()` rồi kết luận khoá còn đó. Kết nối sống không có nghĩa là khoá còn: khi cố tình nhả khoá sớm, test vẫn xanh. Cách đúng là hỏi từ một kết nối **khác** bằng `FOR NO KEY UPDATE NOWAIT`: còn khoá thì bị từ chối ngay với SQLState `55P03`, không phải chờ.
- **Hỏi:** "Làm sao biết chắc nó đang chờ khoá?" **Đáp:** "Hỏi PostgreSQL bằng `pg_blocking_pids`. `sleep` hai giây chỉ là đoán."

### 35.12 Transaction consistency khi tiến trình dừng

- **Là gì:** hoặc mọi thay đổi, hoặc không có gì.
- **Trong CUN:** link được ghi và commit **trước**, email gửi **sau**. Dừng trước commit: không link, không email. Dừng giữa commit và email: có link không ai nhận, vô hại và tự hết hạn. Đảo thứ tự thì email có thể chứa link không tồn tại.
- **Đừng nói "không ghi gì cả":** lượt xin link được đếm và commit **trước** khi chờ khoá, nên người dùng mất 1 trong 3 lượt của giờ đó dù không có email. Phải xét từng transaction, không chỉ transaction chính.
- **Đánh đổi:** chấp nhận "có thể không gửi", không chấp nhận "gửi thứ sai".
- **Hỏi:** "Sao không gửi email trong transaction?" **Đáp:** "Email không rollback được, và mail server chậm sẽ giữ khoá."

### 35.13 Timing side channel

- **Là gì:** nội dung trả lời giống nhau nhưng **thời gian** khác nhau thì vẫn lộ email có tồn tại hay không.
- **Cơ chế:** không có tài khoản thì dễ bỏ qua bcrypt và trả lời nhanh hơn hẳn. CUN vẫn tính bcrypt với một hash giả, và việc gửi link chạy ở thread khác sau khi đã trả lời.
- **Trong CUN:** đăng nhập với email có thật và không có thật cùng khoảng 250 ms. Với xin link, lần đo đầu tài khoản có thật chậm hơn 2,9 ms, hai lần sau lại nhanh hơn. Chỉ đo một lần thì đã kết luận sai.
- **Đánh đổi:** tốn CPU cho cả email không tồn tại, nên phải có rate limit đi kèm.
- **Hỏi:** "Median gần bằng nhau là an toàn?" **Đáp:** "Không chứng minh được. Kẻ tấn công lấy nhiều mẫu hơn sẽ thấy khác biệt nhỏ hơn. Chỉ nói được: với số mẫu này, không thấy khác biệt lớn."

### 35.14 Median và p95

- **Là gì:** median là giá trị ở giữa. p95 là mức mà 95 % mẫu không vượt quá.
- **Lý do:** trung bình bị một mẫu rất chậm kéo lệch. Median nói về trường hợp thường, p95 nói về người kém may mắn.
- **Trong CUN:** 30 mẫu mỗi nhóm, nên p95 chỉ dựa trên hai mẫu chậm nhất. Đó là số thô. Thứ tự được trộn để máy nóng lên hay chậm đi không dồn vào một nhóm.
- **Hỏi:** "Vì sao phải warm-up?" **Đáp:** "JVM biên dịch dần khi chạy, nên những request đầu chậm vì lý do không liên quan."

### 35.15 Security regression

- **Là gì:** thứ đã an toàn hỏng lại vì một thay đổi không liên quan.
- **Trong CUN:** mỗi lỗi đã sửa có test riêng, và quyền database được so với danh sách cho phép. Lỗ hổng mới của thư viện được quét ở **mỗi** lần chạy CI: PR 28 xanh, nhưng `main` đỏ vì CVE vừa công bố.
- **Đánh đổi:** CI có thể đỏ dù không ai đổi code. Đó là tín hiệu, không phải phiền toái.
- **Hỏi:** "Bỏ qua một CVE được không?" **Đáp:** "Được nếu có lý do, người duyệt và ngày hết hạn. Không có ngày hết hạn là quên."

### 35.16 Technical debt và chấp nhận rủi ro

- **Là gì:** nợ là việc biết là chưa tốt và để lại. Chấp nhận rủi ro là người có quyền **nói rõ** là đồng ý.
- **Trong CUN:** API địa chỉ không có phiên bản là giới hạn đã được duyệt. Thiếu metrics thì **chưa** được duyệt là đạt, nên ghi là mục mở.
- **Đánh đổi:** sửa hết thì không bao giờ tới M3. Giấu đi thì M3 xây trên thứ sai.
- **Hỏi:** "Khác nhau giữa bug và limitation?" **Đáp:** "Bug là sai với điều đã hứa. Limitation là điều đã nói trước là không hứa."

---

## 36. Thiết kế shop và catalog (M3-00)

Thiết kế: [M3_PLAN.md](M3_PLAN.md), được duyệt ngày 2027-01-01. **Được duyệt (Accepted) không có nghĩa là đã làm (Implemented) hay đã chứng minh (Verified).**

> **Đã làm ở M2 và dùng lại:** kiểm tra quyền sở hữu (36.4), khoá dòng và giao dịch (36.14), thu hồi phiên bằng `security_version` (36.12). **Mới chỉ là thiết kế, chưa có code:** mọi phần về shop, danh mục, sản phẩm, ảnh và tìm kiếm. Khi phỏng vấn, chỉ nói "em đã thiết kế" cho nhóm thứ hai.

### 36.1 Domain modeling

- **Khái niệm:** mô tả nghiệp vụ bằng đối tượng, trạng thái và luật, trước khi nghĩ tới bảng.
- **Cơ chế hoạt động:** tìm danh từ (shop, sản phẩm), động từ (duyệt, tạm ngưng), rồi hỏi "điều gì không bao giờ được sai?". Câu trả lời là invariant.
- **Tại sao CUN cần nó:** "sản phẩm đang bán" thật ra là bốn điều kiện khác nhau. Gộp thành một cột trạng thái thì shop bị ngưng xong mở lại sẽ không biết sản phẩm nào từng ẩn.
- **Ví dụ thực tế:** `moderation_status`, `listing_status`, `shop_active` và `content_revision` trả lời bốn câu hỏi của bốn người khác nhau.
- **Trade-off:** nhiều khái niệm hơn phải học, đổi lại mỗi luật có đúng một chỗ.
- **Câu hỏi phỏng vấn:** "Sao không dùng một cột status?" **Đáp án:** "Vì admin, người bán và hệ thống thay đổi những thứ độc lập. Một cột buộc họ ghi đè lên nhau."

### 36.2 Bounded context

- **Khái niệm:** phạm vi mà trong đó một từ chỉ có một nghĩa.
- **Cơ chế hoạt động:** mỗi module giữ bảng của mình. Module khác chỉ dùng API công khai và ID.
- **Tại sao CUN cần nó:** với `seller`, shop là đơn đăng ký có lịch sử. Với `catalog`, shop chỉ là một ID và câu "có đang hoạt động không".
- **Ví dụ thực tế:** khi shop bị ngưng, `seller` phát sự kiện, `catalog` tự sửa sản phẩm của mình. `seller` không gọi ngược lại nên không có vòng phụ thuộc.
- **Trade-off:** `shop_active` là dữ liệu chép lại, phải giữ đồng bộ trong cùng transaction.
- **Câu hỏi phỏng vấn:** "Có cần microservices để có bounded context?" **Đáp án:** "Không. Ranh giới là về nghĩa và quyền sở hữu dữ liệu. CUN kiểm tra nó bằng Spring Modulith trong một ứng dụng."

### 36.3 Aggregate root

- **Khái niệm:** đối tượng đứng đầu một nhóm luôn phải đúng cùng nhau. Muốn sửa phần bên trong phải đi qua nó.
- **Cơ chế hoạt động:** khoá và tăng version của gốc, rồi mới sửa phần con, tất cả trong một transaction.
- **Tại sao CUN cần nó:** đổi giá một variant mà không tăng version của sản phẩm thì trình sửa đang mở ở tab khác sẽ ghi đè giá cũ lên.
- **Ví dụ thực tế:** `Product` là gốc của option, variant và ảnh. `Category` là gốc của thuộc tính.
- **Trade-off:** hai người không sửa song song hai phần của một sản phẩm được. Mỗi shop chỉ có một chủ nên hiếm gặp.
- **Câu hỏi phỏng vấn:** "Sao shop không chứa luôn sản phẩm?" **Đáp án:** "Vì khi đó mọi lần sửa giá đều phải khoá cả shop. Aggregate nên nhỏ nhất có thể mà vẫn giữ được luật."

### 36.4 Multi-tenancy và ownership

- **Khái niệm:** nhiều shop dùng chung hệ thống nhưng không ai thấy dữ liệu riêng của nhau.
- **Cơ chế hoạt động:** mọi câu truy vấn của người bán có cả ID sản phẩm **và** ID shop lấy từ phiên. Không khớp thì trả 404.
- **Tại sao CUN cần nó:** UUID khó đoán nhưng không phải quyền truy cập. ID có thể lộ qua đường link hoặc log.
- **Ví dụ thực tế:** sổ địa chỉ ở M2 đã làm như vậy với ID tài khoản. M3 áp dụng cho sản phẩm và ảnh.
- **Trade-off:** phải nhớ ở từng câu truy vấn. Vì thế cần test gọi mọi endpoint bằng sản phẩm của shop khác.
- **Câu hỏi phỏng vấn:** "Trả 403 hay 404?" **Đáp án:** "404, vì 403 xác nhận rằng thứ đó có tồn tại."

### 36.5 Category hierarchy

- **Khái niệm:** danh mục có danh mục cha, tạo thành cây.
- **Cơ chế hoạt động:** mỗi dòng giữ `parent_id` và `level`. Khoá ngoại ghép buộc cha phải đúng một cấp cao hơn, nên không thể tạo vòng.
- **Tại sao CUN cần nó:** một vòng lặp trong cây làm truy vấn đệ quy chạy mãi.
- **Ví dụ thực tế:** Thời trang → Áo khoác → Áo gió. Thêm cấp thứ tư thì database từ chối, kể cả khi ai đó dùng SQL trực tiếp.
- **Trade-off:** chuyển một nhánh phải sửa `level` của cả nhánh trong một câu lệnh. Chấp nhận được vì cây nhỏ và ít đổi.
- **Câu hỏi phỏng vấn:** "Còn cách nào khác?" **Đáp án:** "Materialized path hoặc closure table, đọc cây sâu nhanh hơn. Với tối đa ba cấp thì adjacency list đủ và dễ hiểu nhất."

### 36.6 JSONB và EAV

- **Khái niệm:** hai cách lưu thuộc tính thay đổi theo ngành hàng. JSONB để tất cả trong một cột. EAV để mỗi giá trị một dòng.
- **Cơ chế hoạt động:** admin định nghĩa thuộc tính theo danh mục. Ứng dụng kiểm tra kiểu và giá trị rồi mới lưu.
- **Tại sao CUN cần nó:** áo có chất liệu, tai nghe có thời lượng pin, nồi có đường kính. Không thể thêm cột cho từng loại.
- **Ví dụ thực tế:** `{"connection": "bluetooth", "battery_hours": 30}`. Giá, SKU và biến thể vẫn là cột và bảng thường.
- **Trade-off:** JSONB đọc nhanh và đơn giản, nhưng database không kiểm tra nội dung. EAV kiểm tra được nhiều hơn, nhưng phải join nhiều và khó đọc.
- **Câu hỏi phỏng vấn:** "Khi nào không nên dùng JSONB?" **Đáp án:** "Khi cần khoá ngoại, khi giá trị là tiền hoặc tồn kho, hoặc khi phải lọc và thống kê thường xuyên theo nó."

### 36.7 Product và SKU

- **Khái niệm:** product là thứ khách xem. SKU là thứ cụ thể được bán và đếm kho.
- **Cơ chế hoạt động:** một product có ít nhất một variant. Mỗi variant có SKU, giá và trạng thái bật tắt riêng.
- **Tại sao CUN cần nó:** áo màu Be có thể đắt hơn màu Đen. Ở M4, kho phải đếm theo từng size.
- **Ví dụ thực tế:** nồi chảo không có option vẫn có một variant, nên giỏ hàng và đơn hàng chỉ cần biết variant.
- **Trade-off:** sản phẩm đơn giản cũng có hai bảng, đổi lại không có trường hợp đặc biệt.
- **Câu hỏi phỏng vấn:** "SKU duy nhất trong phạm vi nào?" **Đáp án:** "Trong một shop. Mỗi shop tự đặt mã, hai shop trùng mã là bình thường."

### 36.8 Cartesian product của variant options

- **Khái niệm:** tập mọi tổ hợp của các giá trị option.
- **Cơ chế hoạt động:** 2 màu × 3 size = 6 variant. Database có unique trên bộ (sản phẩm, giá trị 1, giá trị 2), coi hai ô trống là bằng nhau.
- **Tại sao CUN cần nó:** hai variant "Đen / M" với hai giá khác nhau thì không biết bán giá nào.
- **Ví dụ thực tế:** 30 × 30 là 900, nên giới hạn 100 variant. Tổ hợp không bán thì tắt, không xoá.
- **Trade-off:** giới hạn hai option là giới hạn thật của sản phẩm, nhưng giữ được khoá ngoại và unique đơn giản. Thêm option thứ hai thì mỗi variant cũ phải nhận một giá trị, và ID của nó giữ nguyên.
- **Câu hỏi phỏng vấn:** "Sao cần `NULLS NOT DISTINCT`?" **Đáp án:** "Mặc định PostgreSQL coi hai NULL là khác nhau, nên sản phẩm không có option có thể có hai variant giống hệt."

### 36.9 State machine

- **Khái niệm:** danh sách trạng thái và những bước chuyển được phép. Bước không có trong danh sách là sai.
- **Cơ chế hoạt động:** `UPDATE … WHERE status = 'PENDING'`. Không sửa được dòng nào nghĩa là có người đã chuyển trước, trả 409.
- **Tại sao CUN cần nó:** nếu mỗi chỗ tự gán trạng thái, sớm muộn sẽ có đường tắt làm sản phẩm chưa duyệt hiện ra.
- **Ví dụ thực tế:** shop SUSPENDED chỉ về ACTIVE qua admin, có lý do và lịch sử.
- **Trade-off:** thêm trạng thái phải nghĩ mọi bước chuyển. Đó cũng là lợi ích.
- **Câu hỏi phỏng vấn:** "Test state machine thế nào?" **Đáp án:** "Thử mọi cặp trạng thái, cả cặp bị cấm. Rồi cho hai người chuyển cùng lúc trên database thật."

### 36.10 Optimistic locking

- **Khái niệm:** không giữ khoá trong lúc người dùng sửa, chỉ kiểm tra khi lưu.
- **Cơ chế hoạt động:** client gửi lại `version` đã đọc. Database đã có version mới hơn thì trả 409, không ghi gì.
- **Tại sao CUN cần nó:** người bán mở hai tab. Khoá database vài phút để chờ người gõ là không thể.
- **Ví dụ thực tế:** tab A đổi giá, tab B lưu mô tả với giá cũ. Có version thì B bị từ chối và phần đang gõ vẫn còn.
- **Dễ nhầm:** tồn kho ở M4 không tăng `version` và cũng không phải thay đổi cần duyệt. Nó thuộc aggregate khác, đổi liên tục theo đơn hàng.
- **Trade-off:** người dùng đôi khi phải làm lại. Địa chỉ ở M2 không có version, và đó là giới hạn đã ghi nhận.
- **Câu hỏi phỏng vấn:** "Khi nào dùng pessimistic lock?" **Đáp án:** "Khi việc chỉ kéo dài trong một transaction ngắn và xung đột dễ xảy ra, như trừ tồn kho."

### 36.11 Content revision

- **Khái niệm:** số chỉ tăng khi **nội dung khách đọc** thay đổi. Khác với version, tăng ở mọi lần ghi.
- **Cơ chế hoạt động:** admin duyệt "bản 7". Câu UPDATE có điều kiện `content_revision = 7`. Đã thành bản 8 thì không duyệt gì cả.
- **Tại sao CUN cần nó:** không có nó, người bán gửi nội dung tốt, đợi admin mở xem rồi đổi sang nội dung xấu trước khi admin bấm duyệt.
- **Ví dụ thực tế:** đổi giá không tăng revision nên sản phẩm không bị ẩn. Đổi mô tả thì có.
- **Trade-off:** phải phân loại mọi trường. Trường chưa phân loại mặc định là cần duyệt.
- **Câu hỏi phỏng vấn:** "Sao không dùng luôn version?" **Đáp án:** "Vì khi đó đổi giá trong lúc chờ duyệt cũng làm quyết định của admin thất bại."

### 36.12 Session privilege elevation

- **Khái niệm:** phiên đang mở nhận thêm quyền.
- **Cơ chế hoạt động:** thường đổi session ID để ID cũ, nếu đã lộ, không có quyền mới. Nhưng **ai gửi request trước sẽ nhận ID mới**.
- **Tại sao CUN cần nó:** kẻ biết ID của khách trước khi shop được duyệt chỉ cần gửi request sớm hơn chủ shop.
- **Ví dụ thực tế:** mỗi lần cấp quyền SELLER có một ID. Phiên chỉ có quyền nếu lúc đăng nhập đã đọc được ID đó. Kẻ kia không có mật khẩu nên mãi là khách. Bản nháp đầu so **giờ** đăng nhập với giờ cấp quyền và đã bị bỏ: Java và PostgreSQL có hai đồng hồ, và giờ được ghi trước khi commit.
- **Ai thật sự chặn:** ứng dụng, không phải database. Database không cho **sửa** giá trị đã có trong phiên, nhưng quyền `INSERT` vẫn cho **thêm** giá trị còn thiếu. Bản thiết kế đầu viết rằng database chặn tuyệt đối, và review đã bác câu đó. Bài học: với mỗi quyền, hãy hỏi nó cho phép làm gì, đừng chỉ hỏi nó cấm gì.
- **Trade-off:** chủ shop nhập mật khẩu thêm một lần trên mỗi thiết bị. Phiên bị lấy sau bước đó vẫn là rủi ro.
- **Câu hỏi phỏng vấn:** "Đổi session ID chống được session hijacking không?" **Đáp án:** "Không. Nó chống session fixation và làm ID cũ hết giá trị. Nó không chứng minh ai đang cầm ID mới. Việc đó cần xác thực lại." **Hỏi thêm:** "Sao không so timestamp?" **Đáp:** "Timestamp không chứng minh thứ tự giữa các transaction. Thứ thấy được trong một snapshot đã commit thì có."

### 36.13 File upload security

- **Khái niệm:** coi mọi file người dùng gửi là dữ liệu thù địch.
- **Cơ chế hoạt động:** xem byte đầu thay vì đuôi file, đọc kích thước trước khi giải mã, rồi giải mã và ghi ra một ảnh **mới**. File gốc không được lưu.
- **Tại sao CUN cần nó:** file vài KB có thể nở thành hàng GB trong bộ nhớ. SVG có thể chứa script. Ảnh chụp có thể chứa toạ độ nhà.
- **Ví dụ thực tế:** URL ảnh là `/media/{id}`, và mỗi lần tải đều kiểm tra sản phẩm có đang hiển thị không. Thư mục ảnh không mở ra ngoài.
- **Trade-off:** ảnh đi qua Java chậm hơn để nginx tự trả, đổi lại không ai xem được ảnh chưa duyệt.
- **Câu hỏi phỏng vấn:** "Kiểm tra Content-Type là đủ chưa?" **Đáp án:** "Chưa. Client tự đặt được. Phải kiểm tra nội dung thật, và tốt nhất là mã hoá lại ảnh."

### 36.14 Transactional consistency

- **Khái niệm:** nhiều thay đổi cùng xảy ra hoặc cùng không xảy ra.
- **Cơ chế hoạt động:** một transaction cho cả nhóm, và mọi transaction lấy khoá theo cùng một thứ tự để không chờ vòng tròn.
- **Tại sao CUN cần nó:** duyệt shop gồm đổi trạng thái, cấp quyền, ghi lịch sử và audit. Có quyền mà không có audit thì không truy được ai đã duyệt.
- **Ví dụ thực tế:** tài khoản → shop → danh mục → sản phẩm. File ảnh nằm ngoài database nên ghi file trước, ghi dòng sau, và một job dọn file thừa.
- **Trade-off:** ngưng shop nhiều sản phẩm sẽ khoá lâu hơn. Giới hạn 500 sản phẩm giữ việc đó nhỏ.
- **Câu hỏi phỏng vấn:** "Sao không dùng message queue để đồng bộ shop và sản phẩm?" **Đáp án:** "Vì có một khoảng thời gian shop đã ngưng mà sản phẩm vẫn hiện. Cùng một database thì transaction đơn giản và đúng hơn."

### 36.15 PostgreSQL full-text và trigram search

- **Khái niệm:** full-text tìm theo **từ** đã tách. Trigram tìm theo **mảnh ba ký tự**, nên tìm được cả một phần của từ và chữ gõ sai.
- **Cơ chế hoạt động:** CUN bỏ dấu, đổi `đ` thành `d` và chữ thường khi lưu lẫn khi tìm, rồi dùng `LIKE`. `pg_trgm` có thể thêm index cho chính câu `LIKE` đó.
- **Tại sao CUN cần nó:** người Việt hay gõ "ao khoac". PostgreSQL không có sẵn cấu hình full-text cho tiếng Việt.
- **Ví dụ thực tế:** ký tự `%` và `_` trong từ khoá phải được escape, nếu không "100%" sẽ khớp mọi thứ.
- **Trade-off:** `LIKE '%…%'` không dùng được index thường. Với vài nghìn sản phẩm có thể vẫn đủ nhanh, nhưng **chưa đo**, nên M3 đo trước khi thêm extension.
- **Câu hỏi phỏng vấn:** "Khi nào cần Elasticsearch?" **Đáp án:** "Khi đã đo và PostgreSQL không đủ, hoặc cần xếp hạng và gợi ý phức tạp. Đổi lại phải vận hành và đồng bộ thêm một hệ thống."

### 36.16 N+1, indexes và EXPLAIN

- **Khái niệm:** N+1 là một câu lấy danh sách rồi thêm một câu cho **mỗi** dòng. Index là cấu trúc giúp tìm mà không đọc cả bảng. `EXPLAIN` cho biết PostgreSQL thật sự làm gì.
- **Cơ chế hoạt động:** gom ID của trang rồi hỏi một lần. Index có điều kiện `WHERE visible` chỉ chứa dòng công khai. `EXPLAIN (ANALYZE, BUFFERS)` chạy thật và đo.
- **Tại sao CUN cần nó:** trang 24 sản phẩm mà hỏi tên shop từng cái là 25 câu. Mở 60 sản phẩm là 61 câu.
- **Ví dụ thực tế:** thiết kế cho danh sách công khai đúng 3 câu, và có test đếm với 1 và 60 sản phẩm.
- **Trade-off:** mỗi index làm ghi chậm hơn và tốn chỗ, nên chỉ thêm index khi có plan đo được.
- **Câu hỏi phỏng vấn:** "Thấy Seq Scan là phải thêm index?" **Đáp án:** "Không hẳn. Bảng nhỏ hoặc lấy phần lớn các dòng thì đọc cả bảng nhanh hơn. Phải đo với dữ liệu đủ lớn."

### 36.17 Tách nhiệm vụ và lịch sử quyết định

- **Khái niệm:** người được lợi không tự duyệt cho mình. Mỗi quyết định để lại dấu vết không ai sửa được qua ứng dụng.
- **Cơ chế hoạt động:** server so chủ shop với tài khoản trong phiên, ngay trong transaction. Trùng thì trả 409 `OWN_SHOP`. Lịch sử và audit chỉ có quyền INSERT.
- **Tại sao CUN cần nó:** admin cũng có thể mở shop. Không có luật này thì một người vừa bán vừa duyệt hàng của mình.
- **Ví dụ thực tế:** lý do từ chối nằm ở lịch sử vì người bán cần đọc. Audit log chỉ giữ ID và số bản, vì chữ tự do có thể chứa tên hay số điện thoại mà audit thì không xoá được.
- **Trade-off:** hệ thống chỉ có một admin thì người đó không mở shop được. Hai người thông đồng thì luật này không ngăn.
- **Câu hỏi phỏng vấn:** "Sao không ẩn nút Duyệt ở giao diện là đủ?" **Đáp án:** "Ẩn nút chỉ giúp người dùng đỡ nhầm. Ai cũng có thể gửi request trực tiếp, nên server phải từ chối."

### 36.18 Thay một quyết định đã duyệt

- **Khái niệm:** tài liệu thiết kế cần cho thấy luật hiện tại **và** luật cũ đã bị thay vì sao.
- **Cơ chế hoạt động:** sửa luật ở tài liệu sở hữu nó, ghi ngày, người duyệt và lý do, giữ lại bản cũ dưới nhãn lịch sử.
- **Tại sao CUN cần nó:** M2 yêu cầu đổi session ID khi lên SELLER. Khi thiết kế M3 mới thấy ID mới rơi vào tay ai hỏi trước, nên mục tiêu giữ nguyên còn cách làm thay đổi.
- **Ví dụ thực tế:** [M3_DECISIONS.md](M3_DECISIONS.md) có cột "Old design" và "New design" cho từng quyết định.
- **Trade-off:** tài liệu dài hơn, đổi lại người mới không đề xuất lại phương án đã bị loại.
- **Câu hỏi phỏng vấn:** "Kể một lần bạn đổi thiết kế." **Đáp án:** "So sánh giờ đăng nhập với giờ cấp quyền. Em bỏ nó vì hai đồng hồ và giờ ghi trước commit không chứng minh được thứ tự, rồi thay bằng ID của lần cấp quyền."

### 36.19 Nâng khoá và deadlock

- **Khái niệm:** transaction giữ khoá nhẹ trên một dòng rồi xin khoá mạnh hơn trên chính dòng đó.
- **Cơ chế hoạt động:** `FOR SHARE` cho nhiều người giữ cùng lúc. Hai người cùng giữ rồi cùng xin `FOR NO KEY UPDATE` thì mỗi người chờ người kia nhả. PostgreSQL huỷ một bên với lỗi `40P01`.
- **Tại sao CUN cần nó:** duyệt shop phải khoá chủ shop để cấp quyền SELLER. Bản đầu khoá `FOR SHARE`, khoá shop, rồi mới nâng. Hai admin cùng duyệt một shop là kẹt.
- **Ví dụ thực tế:** nay transaction nào sẽ đổi quyền thì khoá chủ shop `FOR NO KEY UPDATE` ngay từ đầu. Admin thứ hai chờ ở đó mà không giữ thứ gì admin thứ nhất cần.
- **Dễ nhầm:** "mọi transaction khoá cùng thứ tự" chưa đủ. Nâng khoá là quay lại một dòng đã đi qua, tức là phá thứ tự.
- **Trade-off:** khoá mạnh sớm thì chủ shop phải chờ lâu hơn nếu đang lưu việc khác. Với một transaction ngắn, chấp nhận được.
- **Câu hỏi phỏng vấn:** "Làm sao tránh deadlock?" **Đáp án:** "Khoá theo một thứ tự chung, mỗi dòng một lần, ở mức mạnh nhất sẽ cần. Rồi thử bằng transaction song song thật."

### 36.20 Đếm rồi mới thêm

- **Khái niệm:** kiểm tra giới hạn bằng `count`, còn chỗ thì `insert`. Đây là lỗi check-then-act nếu không có khoá độc quyền.
- **Cơ chế hoạt động:** shop có 499 sản phẩm. Hai request cùng đếm được 499, cùng thêm, thành 501. `FOR SHARE` không giúp gì vì cả hai cùng giữ được.
- **Tại sao CUN cần nó:** mọi giới hạn ở M3 đều có dạng này: sản phẩm, danh mục, đặc điểm, ảnh.
- **Ví dụ thực tế:** tạo sản phẩm khoá dòng shop `FOR NO KEY UPDATE`, **sau đó** mới đếm bằng một câu lệnh riêng. Ở READ COMMITTED, câu đó thấy cả sản phẩm mà người trước vừa commit.
- **Trade-off:** một shop chỉ tạo được từng sản phẩm một. Cột đếm sẵn nhanh hơn nhưng có thể lệch với thực tế.
- **Câu hỏi phỏng vấn:** "Unique key có thay được khoá không?" **Đáp án:** "Có khi giới hạn là 1, như một tài khoản một shop. Giới hạn 500 thì không có khoá duy nhất nào diễn đạt được."

### 36.21 Giới hạn từng trường và giới hạn cả request

- **Khái niệm:** mọi trường đều hợp lệ nhưng cả request vẫn quá lớn.
- **Cơ chế hoạt động:** giới hạn trường đếm **ký tự**, giới hạn request đếm **byte**. Chữ "ế" là 3 byte, emoji là 4, viết dạng `\ud83d\ude00` là 12.
- **Tại sao CUN cần nó:** lưu một lần cả 30 đặc điểm × 100 giá trị cần tới 774.073 byte, trong khi giới hạn là 65.536.
- **Ví dụ thực tế:** API tách thành từng đặc điểm và từng nhóm 50 giá trị. Mỗi request vẫn là một transaction và gửi `version`. Mục không được gửi thì giữ nguyên, nên quên một mục không làm mất nó.
- **Trade-off:** nhiều request hơn, và request sau có thể lỗi khi request trước đã lưu. Nâng giới hạn cho cả hệ thống thì dễ hơn, nhưng mở thêm chỗ cho request lớn ở mọi địa chỉ.
- **Câu hỏi phỏng vấn:** "Nên tính kích thước khi nào?" **Đáp án:** "Ngay khi đặt giới hạn cho từng trường: nhân tất cả lên, với ký tự tốn byte nhất."

## 37. Identity API và quyền người bán (M3-01)

Thiết kế: [M3_PLAN.md, mục 6](M3_PLAN.md#6-seller-rights-and-sessions). Code: [IdentityApi](../backend/src/main/java/com/cun/ecommerce/identity/IdentityApi.java), [V9](../backend/src/main/resources/db/migration/V9__identify_role_grants.sql).

> **Đã làm và đã thử** trên PostgreSQL và nginx thật, kèm 15 lỗi cố ý ([kết quả](M3_PLAN.md#results-of-m3-01)). **Chưa chứng minh:** mọi phần có shop, vì shop chưa tồn tại và test đóng vai việc duyệt. Khi phỏng vấn, hãy nói rõ giới hạn này.

### 37.1 Identity Public API

- **Khái niệm:** một interface nhỏ mà module khác được phép gọi, che toàn bộ phần bên trong của `identity`.
- **Cơ chế hoạt động:** `IdentityApi` nằm ở package gốc của module, còn `AccountRights` và repository nằm trong `internal`. Spring Modulith và `ModuleArchitectureTests` làm build đỏ nếu module khác chạm vào `internal`.
- **Tại sao CUN cần nó:** module `seller` và `catalog` cần hỏi "người này còn quyền không?" mà không được đọc bảng `user_account`.
- **Trade-off:** thêm một lớp gián tiếp, và phải cân nhắc mỗi lần mở rộng. Đổi lại, cách lưu tài khoản có thể thay đổi mà module khác không biết.
- **Ví dụ thực tế:** `identity.requireAdmin(user)` trả lời bằng im lặng hoặc exception, không trả về entity, email hay version.
- **Câu hỏi phỏng vấn:** "Sao không cho catalog dùng thẳng repository?" **Đáp án:** "Vì khi đó luật kiểm tra quyền bị chép ra nhiều nơi, và mỗi nơi có thể quên một điều kiện. Một API thì chỉ có một chỗ để đúng hoặc sai."

### 37.2 Effective authority

- **Khái niệm:** quyền có hiệu lực của *phiên này*, có thể ít hơn danh sách role của *tài khoản*.
- **Cơ chế hoạt động:** `AccountDetails.of` lấy role từ database rồi bỏ SELLER nếu grant trong phiên không khớp. `/auth/me` và rule của endpoint đều dùng kết quả đó.
- **Tại sao CUN cần nó:** nếu hai nơi tự tính, giao diện có thể hiện Seller Center trong khi API từ chối, hoặc ngược lại và nguy hiểm hơn.
- **Trade-off:** người đọc code phải nhớ "role trong bảng" khác "role của phiên".
- **Ví dụ thực tế:** shop vừa được duyệt: bảng có SELLER, phiên cũ vẫn chỉ hiện CUSTOMER.
- **Câu hỏi phỏng vấn:** "Role trong database và authority khác nhau thế nào?" **Đáp án:** "Role là điều hệ thống đã cấp cho tài khoản. Authority là điều phiên này được làm ngay bây giờ, sau khi kiểm tra mọi điều kiện."

### 37.3 Role grant identity

- **Khái niệm:** mỗi *lần cấp* role có một ID riêng, không phải mỗi loại role.
- **Cơ chế hoạt động:** `user_role.grant_id` là UUID ngẫu nhiên do PostgreSQL sinh. Gỡ rồi cấp lại là một dòng mới, nên là ID mới.
- **Tại sao CUN cần nó:** chỉ lưu "seller: có" thì phiên cũ sẽ sống lại khi role được cấp lại.
- **Trade-off:** thêm một cột và một giá trị trong phiên. Cột này là bí mật của server, phải giữ nó khỏi log và response.
- **Ví dụ thực tế:** grant G1 bị gỡ, cấp lại thành G2. Phiên giữ G1 không khớp, nên vẫn là khách.
- **Câu hỏi phỏng vấn:** "Sao không dùng thời điểm cấp role?" **Đáp án:** "Vì đồng hồ của Java và PostgreSQL không có thứ tự được chứng minh, và thời điểm được ghi trước khi commit. So sánh ID thì không cần đồng hồ nào."

### 37.4 Session privilege elevation

- **Khái niệm:** một phiên đang mở nhận thêm quyền mà không có bằng chứng mới về người dùng.
- **Cơ chế hoạt động:** CUN cấm việc này: chỉ `AccountSession.create` ghi grant, và nó từ chối phiên không mới. Đổi mật khẩu chép giá trị cũ, không đọc grant mới từ database.
- **Tại sao CUN cần nó:** kẻ đã chép session ID từ trước chỉ cần chờ shop được duyệt là thành người bán.
- **Trade-off:** người bán phải đăng nhập lại một lần trên mỗi thiết bị.
- **Ví dụ thực tế:** khách đăng nhập, admin duyệt shop, khách đổi mật khẩu: vẫn là khách. Đăng nhập bằng mật khẩu mới mới thành người bán.
- **Câu hỏi phỏng vấn:** "Đổi mật khẩu cũng nhập mật khẩu, sao không cấp quyền luôn?" **Đáp án:** "Vì thiết kế đã chốt một đường duy nhất để nâng quyền. Hai đường thì phải chứng minh cả hai an toàn khi chạy song song với việc duyệt."

### 37.5 Session fixation và session hijacking

- **Khái niệm:** fixation là ép nạn nhân dùng session ID mà kẻ tấn công biết trước. Hijacking là lấy trộm ID đang dùng.
- **Cơ chế hoạt động:** đăng nhập luôn tạo phiên hoàn toàn mới và xoá phiên cũ, nên ID biết trước trở nên vô dụng. Cookie HttpOnly, Secure, SameSite làm việc lấy trộm khó hơn.
- **Tại sao CUN cần nó:** đổi ID khi cấp quyền chỉ chống fixation. Với hijacking, ai gửi request trước sẽ nhận ID mới, có thể là kẻ trộm.
- **Trade-off:** CUN không ngăn được phiên bị trộm *sau* khi người bán đăng nhập. Rủi ro này được chấp nhận và ghi ở R-22.
- **Ví dụ thực tế:** test `newLoginGivesTheRoleToANewSessionOnly` giữ bản sao cookie cũ: nó nhận 401.
- **Câu hỏi phỏng vấn:** "Đổi session ID có giải quyết được hijacking không?" **Đáp án:** "Không. Nó kết thúc ID cũ, nhưng không chứng minh ai là người nhận ID mới. Chỉ bằng chứng mới, như mật khẩu, mới làm được."

### 37.6 Reauthentication

- **Khái niệm:** yêu cầu chứng minh lại danh tính trước khi có quyền cao hơn, dù đang đăng nhập.
- **Cơ chế hoạt động:** CUN dùng lại chính `POST /auth/login`: kiểm tra mật khẩu, giới hạn số lần thử, phiên mới, CSRF token mới.
- **Tại sao CUN cần nó:** người ngồi trước màn hình lúc shop được duyệt có thể không phải chủ tài khoản.
- **Trade-off:** bất tiện một lần, nhưng không phải viết và kiểm chứng thêm một luồng riêng.
- **Ví dụ thực tế:** SF-17 (M3-05) sẽ hỏi mật khẩu khi shop đã ACTIVE mà phiên chưa có SELLER.
- **Câu hỏi phỏng vấn:** "Khi nào nên bắt đăng nhập lại?" **Đáp án:** "Khi quyền tăng hoặc hành động khó đảo ngược, và phiên cũ có thể đã nằm trong tay người khác."

### 37.7 Snapshot consistency

- **Khái niệm:** mọi giá trị dùng chung một quyết định phải mô tả cùng một thời điểm.
- **Cơ chế hoạt động:** sau bcrypt, một câu SQL đọc trạng thái, version, role và grant. Một câu lệnh nhìn đúng một snapshot, không thể thấy role mà thiếu grant.
- **Tại sao CUN cần nó:** đọc bằng hai câu thì việc duyệt có thể commit ở giữa và tạo ra tổ hợp chưa từng tồn tại.
- **Trade-off:** câu lệnh dài hơn một chút, dùng subquery qua `@Formula` của Hibernate.
- **Ví dụ thực tế:** hash và version đọc trước bcrypt, version đọc lại sau bcrypt phải bằng nhau. Khác nhau thì từ chối đăng nhập.
- **Câu hỏi phỏng vấn:** "Sao không mở transaction suốt quá trình đăng nhập?" **Đáp án:** "Vì bcrypt chậm. Giữ kết nối database trong lúc tính sẽ làm cạn connection pool khi nhiều người đăng nhập cùng lúc."

### 37.8 READ COMMITTED

- **Khái niệm:** mức cô lập mặc định của PostgreSQL: mỗi *câu lệnh* thấy dữ liệu đã commit khi nó bắt đầu.
- **Cơ chế hoạt động:** hai câu trong cùng transaction có thể thấy hai trạng thái khác nhau. Câu lấy khoá dòng thì chờ, rồi đọc lại giá trị mới nhất của dòng đó.
- **Tại sao CUN cần nó:** `require…` khoá tài khoản trước rồi mới đọc role. Đọc role trước thì thông tin có thể đã cũ khi có khoá.
- **Trade-off:** rẻ và ít lỗi phải thử lại, nhưng lập trình viên phải tự nghĩ về khoá.
- **Ví dụ thực tế:** `actionSeesARoleThatIsRemovedMeanwhile`: hành động chờ khoá, sau đó thấy role đã mất.
- **Câu hỏi phỏng vấn:** "Mở transaction có làm mọi lần đọc nhất quán không?" **Đáp án:** "Ở READ COMMITTED thì không. Chỉ từng câu lệnh nhất quán. Muốn hơn thì dùng khoá hoặc REPEATABLE READ."

### 37.9 Propagation.MANDATORY

- **Khái niệm:** method bắt buộc chạy trong transaction có sẵn của người gọi, không có thì ném lỗi.
- **Cơ chế hoạt động:** Spring ném `IllegalTransactionStateException` ngay, trước khi chạy SQL.
- **Tại sao CUN cần nó:** khoá chỉ có ý nghĩa đến hết transaction. Với `REQUIRED`, gọi quên transaction vẫn chạy, và khoá được thả trước khi kết quả được dùng.
- **Trade-off:** người gọi phải nghĩ về transaction. Đó chính là mục đích.
- **Ví dụ thực tế:** `REQUIRES_NEW` sẽ tệ hơn: việc kiểm tra và thay đổi nằm ở hai transaction khác nhau.
- **Câu hỏi phỏng vấn:** "MANDATORY khác REQUIRED thế nào?" **Đáp án:** "REQUIRED tự mở transaction nếu thiếu, nên che mất lỗi. MANDATORY biến lỗi thiết kế thành lỗi nhìn thấy ở test đầu tiên."

### 37.10 Row locking

- **Khái niệm:** giữ một dòng để transaction khác không sửa nó cho đến khi mình xong.
- **Cơ chế hoạt động:** `SELECT … FOR …` lấy khoá, `COMMIT` hoặc `ROLLBACK` thả khoá. Người đến sau chờ rồi đọc giá trị mới.
- **Tại sao CUN cần nó:** kiểm tra quyền xong mà quyền bị thu hồi trước khi ghi thì lần kiểm tra vô nghĩa.
- **Trade-off:** giao dịch chờ nhau. Vì vậy không được gọi hệ thống ngoài hay tính bcrypt khi giữ khoá.
- **Ví dụ thực tế:** admin đang duyệt thì yêu cầu reset mật khẩu của chính admin đó phải chờ. Duyệt xong, reset chạy và phiên kết thúc.
- **Câu hỏi phỏng vấn:** "Vì sao kiểm tra trong controller là chưa đủ?" **Đáp án:** "Vì giữa lúc kiểm tra và lúc commit có khoảng trống. Khoá trong cùng transaction lấp khoảng đó."

### 37.11 FOR SHARE và FOR NO KEY UPDATE

- **Khái niệm:** hai mức khoá dòng: "đừng ai sửa" và "tôi sắp sửa, nhưng không sửa khoá chính".
- **Cơ chế hoạt động:** nhiều `FOR SHARE` cùng tồn tại được, nhưng loại trừ `FOR NO KEY UPDATE`. Cả hai đều cho phép `FOR KEY SHARE` mà foreign key dùng.
- **Tại sao CUN cần nó:** nhiều thao tác của một người bán có thể kiểm tra quyền cùng lúc, còn đổi mật khẩu hay cấp role thì phải đứng riêng.
- **Trade-off:** `FOR SHARE` vẫn là một lần ghi xuống dòng trong PostgreSQL, không miễn phí như đọc thường.
- **Ví dụ thực tế:** test dùng kết nối thứ hai với `NOWAIT` để xem khoá nào đang được giữ, thay vì đoán.
- **Câu hỏi phỏng vấn:** "Sao không dùng FOR UPDATE cho chắc?" **Đáp án:** "Vì nó chặn cả việc thêm địa chỉ hay reset link tham chiếu đến tài khoản, dù việc đó không liên quan."

### 37.12 Lock ordering

- **Khái niệm:** mọi transaction lấy nhiều khoá theo cùng một thứ tự.
- **Cơ chế hoạt động:** khi duyệt shop, tài khoản có ID nhỏ hơn được khoá trước, dù đó là admin hay chủ shop, mỗi bên ở đúng mức của mình.
- **Tại sao CUN cần nó:** hai admin duyệt shop của nhau: nếu ai cũng khoá mình trước thì họ chờ nhau thành vòng.
- **Trade-off:** thứ tự là luật bằng lời, compiler không kiểm tra được. Phải có một chỗ duy nhất viết nó và test canh chừng.
- **Ví dụ thực tế:** `grantLocksEachAccountInItsOwnModeAndTheLowerFirst` giữ ID nhỏ và chứng minh ID lớn vẫn còn trống.
- **Câu hỏi phỏng vấn:** "Làm sao tránh deadlock?" **Đáp án:** "Sắp thứ tự khoá cố định, lấy mức mạnh nhất ngay từ đầu, và giữ transaction ngắn."

### 37.13 Lock upgrade deadlock

- **Khái niệm:** hai transaction cùng giữ khoá yếu rồi cùng đòi khoá mạnh hơn trên một dòng.
- **Cơ chế hoạt động:** A và B cùng có `FOR SHARE`. A muốn `FOR NO KEY UPDATE` phải chờ B, B cũng chờ A. PostgreSQL huỷ một bên với mã `40P01`.
- **Tại sao CUN cần nó:** thiết kế đầu của M3-00 mắc đúng lỗi này khi hai admin duyệt cùng một shop.
- **Trade-off:** lấy khoá mạnh sớm làm giảm song song một chút, đổi lại không có lỗi ngẫu nhiên.
- **Ví dụ thực tế:** `postgresEndsTwoTransactionsThatAskForMoreLater` cố ý tạo ra lỗi này trên PostgreSQL thật.
- **Câu hỏi phỏng vấn:** "Cùng một dòng, cùng thứ tự, sao vẫn deadlock?" **Đáp án:** "Vì thứ tự chỉ nói về các dòng khác nhau. Nâng mức khoá trên một dòng cũng tạo ra vòng chờ."

### 37.14 UUID ordering

- **Khái niệm:** thứ tự của UUID phụ thuộc vào cách so sánh bit đầu.
- **Cơ chế hoạt động:** PostgreSQL so 16 byte không dấu. `UUID.compareTo` của Java so hai số `long` có dấu, nên ID bắt đầu từ 8 đến f đứng trước ID bắt đầu từ 0 đến 7.
- **Tại sao CUN cần nó:** nếu một phần code sắp xếp bằng Java và phần khác bằng `ORDER BY id`, hai bên khoá ngược chiều nhau.
- **Trade-off:** phải tự viết so sánh bằng `Long.compareUnsigned`. UUID v7 hiện nay bắt đầu bằng 0 nên lỗi sẽ ngủ yên rất lâu.
- **Ví dụ thực tế:** `f193…` lớn nhất trong PostgreSQL nhưng nhỏ hơn `0193…` với Java.
- **Câu hỏi phỏng vấn:** "Sao phải test điều mà dữ liệu hiện tại chưa gặp?" **Đáp án:** "Vì ràng buộc chỉ bảo đảm version 7, không bảo đảm bit đầu. Và sắp sai thứ tự khoá chỉ lộ ra khi tải cao."

### 37.15 SQLState và test đồng thời có thứ tự

- **Khái niệm:** SQLState là mã lỗi chuẩn năm ký tự. Test đồng thời tốt ép thứ tự, không chờ may rủi.
- **Cơ chế hoạt động:** `40P01` là deadlock, `55P03` là không lấy được khoá ngay, `23505` là trùng khoá, `42501` là thiếu quyền. Test giữ khoá, chờ đến khi `pg_stat_activity` báo bên kia đang chờ, rồi mới đi tiếp.
- **Tại sao CUN cần nó:** hết thời gian chờ không chứng minh deadlock: có thể máy chỉ chậm.
- **Trade-off:** viết khó hơn `Thread.sleep`, nhưng không lúc xanh lúc đỏ.
- **Ví dụ thực tế:** `waitFor(1)` nghĩa là "đúng một câu lệnh đang chờ khoá", không phải "chờ một giây".
- **Câu hỏi phỏng vấn:** "Vì sao không bắt message của exception?" **Đáp án:** "Message đổi theo ngôn ngữ và phiên bản. SQLState thì ổn định."

### 37.16 Defence in depth với quyền database

- **Khái niệm:** nhiều lớp bảo vệ độc lập, và biết rõ mỗi lớp chặn được gì.
- **Cơ chế hoạt động:** `cun_app` không được UPDATE hay DELETE thuộc tính phiên. Phiên mới luôn có `sellerGrant`, nên INSERT lần hai vướng khoá chính.
- **Tại sao CUN cần nó:** lớp chính là code: chỉ một method ghi grant. Database là lớp thứ hai khi code có lỗi.
- **Trade-off:** không được nói quá: phiên của M2 chưa có giá trị này, nên INSERT vào đó **thành công**. Test ghi lại đúng giới hạn đó.
- **Ví dụ thực tế:** `databaseIsOnlyTheSecondGuard` kiểm tra cả ba trường hợp, kể cả trường hợp lọt.
- **Câu hỏi phỏng vấn:** "Database đã chặn UPDATE, vậy phiên có bất biến không?" **Đáp án:** "Không hẳn. Ai INSERT được thì vẫn thêm được giá trị còn thiếu, hoặc tạo phiên mới sai. Vì vậy lớp ứng dụng vẫn là chính."

### 37.17 Migration tương thích ngược

- **Khái niệm:** thay đổi schema sao cho phiên bản cũ của ứng dụng vẫn chạy được.
- **Cơ chế hoạt động:** V9 chỉ thêm cột, có `DEFAULT` và `NOT NULL`. Câu `INSERT INTO user_role (user_id, role)` cũ vẫn đúng. Giá trị mặc định ngẫu nhiên nên PostgreSQL tính riêng cho từng dòng cũ.
- **Tại sao CUN cần nó:** khi bản mới có lỗi, ta quay lại ứng dụng cũ mà không phải sửa database.
- **Trade-off:** khởi động được chưa chắc là an toàn: bản M2 không hiểu grant, nên coi role SELLER là đủ. Sau khi có người bán, quay lại phải kết thúc mọi phiên trước.
- **Ví dụ thực tế:** ba việc khác nhau: quay lại ứng dụng, quay lại migration (CUN không làm), và chạy lẫn hai phiên bản (không an toàn khi đã có SELLER).
- **Câu hỏi phỏng vấn:** "Thêm cột có default có luôn an toàn không?" **Đáp án:** "Về cú pháp thì thường có. Nhưng default thay đổi theo dòng buộc PostgreSQL ghi lại cả bảng và khoá nó. Bảng nhỏ thì được, bảng lớn phải chia bước."

### 37.18 Giới hạn body và cách proxy chọn location

- **Khái niệm:** chặn body quá lớn ở nginx và ở backend, mỗi lớp tự đứng được.
- **Cơ chế hoạt động:** nginx giải mã đường dẫn rồi chọn `location`: khớp chính xác trước, sau đó regex theo thứ tự trong file. `client_max_body_size` đặt ở `server` được mọi `location` kế thừa.
- **Tại sao CUN cần nó:** trước đây giới hạn đặt theo từng địa chỉ. M3 thêm khoảng 25 endpoint, quên một cái là nó nhận 1 MiB.
- **Trade-off:** endpoint upload ở M3-11 phải xin ngoại lệ một cách rõ ràng. Đó là điều tốt.
- **Ví dụ thực tế:** câu trả lời 413 chứa đường dẫn. `$uri` đã giải mã có thể chứa dấu ngoặc kép hay xuống dòng, nên chỉ đường dẫn "sạch" mới được lặp lại.
- **Câu hỏi phỏng vấn:** "Backend đã giới hạn, sao nginx còn phải làm?" **Đáp án:** "nginx chặn trước khi tốn tài nguyên của backend. Backend vẫn giữ giới hạn vì nginx có thể bị cấu hình sai hoặc bị đi vòng."

## 38. Đơn mở shop (M3-02)

Code: module `seller`, [V10](../backend/src/main/resources/db/migration/V10__create_shops.sql). Luật: [M3_PLAN.md](M3_PLAN.md#what-m3-02-adds).

> **Trạng thái:** đã làm và đã thử trên PostgreSQL thật ([kết quả](M3_PLAN.md#results-of-m3-02)). Việc duyệt, từ chối và cấp quyền người bán **chưa có**: đó là M3-03.

### 38.1 Aggregate shop

- **Khái niệm:** nhóm dữ liệu luôn đổi cùng nhau và chỉ đổi qua một cửa.
- **Cơ chế hoạt động:** `shop` là gốc, `shop_history` nằm bên trong. Muốn đổi bất cứ gì, khoá dòng shop trước.
- **Tại sao CUN cần nó:** trạng thái, `review_revision` và lịch sử phải khớp. Nếu có nhiều cửa, sẽ có cửa quên ghi lịch sử.
- **Trade-off:** hai việc trên cùng shop phải chờ nhau. Một shop có một chủ nên hiếm khi thành vấn đề.
- **Ví dụ thực tế:** `OwnShopService.apply` là nơi duy nhất tạo shop.
- **Câu hỏi phỏng vấn:** "Aggregate to hay nhỏ thì tốt?" **Đáp án:** "Nhỏ nhất mà vẫn giữ được invariant. Sản phẩm không nằm trong shop, vì sửa giá không cần khoá cả shop."

### 38.2 State machine của đơn

- **Khái niệm:** danh sách trạng thái và những bước được phép đi.
- **Cơ chế hoạt động:** M3-02 chỉ có hai bước: chưa có gì → PENDING, và REJECTED → PENDING. Trạng thái được đọc **sau khi** khoá dòng.
- **Tại sao CUN cần nó:** nếu đọc trước rồi mới khoá, một admin có thể đã duyệt đơn trong lúc đó.
- **Trade-off:** mỗi bước mới phải sửa cả code lẫn CHECK của lịch sử. Đó là chủ ý: bước chưa thiết kế thì không lưu được.
- **Ví dụ thực tế:** shop ACTIVE nộp lại nhận 409 và không có gì đổi.
- **Câu hỏi phỏng vấn:** "Sao không để client gửi trạng thái?" **Đáp án:** "Client chỉ gửi ý định. Server quyết định kết quả, nếu không ai cũng tự duyệt được shop của mình."

### 38.3 UNIQUE constraint

- **Khái niệm:** lời hứa của database rằng một giá trị chỉ xuất hiện một lần.
- **Cơ chế hoạt động:** index duy nhất trên `owner_user_id`. PostgreSQL kiểm tra lúc ghi, kể cả với dòng chưa commit của transaction khác.
- **Tại sao CUN cần nó:** "mỗi tài khoản một shop" phải đúng cả khi code sai hoặc có người ghi SQL bằng tay.
- **Trade-off:** muốn cho một người hai shop sẽ cần migration mới.
- **Ví dụ thực tế:** `oneShopForEachAccount` ghi SQL thẳng vào bảng. Chỉ constraint mới từ chối được ở đó.
- **Câu hỏi phỏng vấn:** "Bỏ UNIQUE mà test chạy song song vẫn xanh, vậy có cần nó không?" **Đáp án:** "Vẫn cần. Test song song có thể may mắn không trúng khe hở. Test SQL trực tiếp mới chứng minh constraint."

### 38.4 Race condition khi INSERT

- **Khái niệm:** kết quả phụ thuộc vào việc ai nhanh hơn.
- **Cơ chế hoạt động:** mười request cùng hỏi "đã có shop chưa?", cùng nhận "chưa", rồi cùng ghi.
- **Tại sao CUN cần nó:** người dùng bấm hai lần, hoặc trình duyệt gửi lại, là chuyện hằng ngày.
- **Trade-off:** kiểm tra trước khi ghi chỉ để có câu trả lời đẹp. An toàn đến từ constraint.
- **Ví dụ thực tế:** `tenApplicationsThatHaveAllFoundNoShop` giữ một dòng chưa commit để cả mười request cùng dừng ở đúng INSERT.
- **Câu hỏi phỏng vấn:** "Check-then-act sai ở đâu?" **Đáp án:** "Giữa hai bước có khe hở. Phải gộp thành một thao tác nguyên tử, hoặc khoá thứ gì đó chung."

### 38.5 Row lock và dòng chưa tồn tại

- **Khái niệm:** `SELECT … FOR UPDATE` chỉ khoá những dòng nó tìm thấy.
- **Cơ chế hoạt động:** không có dòng thì không có gì để khoá, và không ai phải chờ ai. PostgreSQL ở READ COMMITTED không khoá "khoảng trống".
- **Tại sao CUN cần nó:** đơn đầu tiên chưa có dòng shop. Đơn nộp lại thì có, nên hai trường hợp được bảo vệ bằng hai cách khác nhau.
- **Trade-off:** có thể khoá tài khoản ở mức độc quyền thay cho UNIQUE, nhưng khi đó mọi việc khác của người dùng phải chờ, và luật vẫn chỉ nằm trong code.
- **Ví dụ thực tế:** nộp lại khoá dòng shop `FOR NO KEY UPDATE`. Request thứ hai chờ, rồi thấy PENDING và trả 409.
- **Câu hỏi phỏng vấn:** "Làm sao khoá thứ chưa tồn tại?" **Đáp án:** "Khoá dòng cha, dùng advisory lock, hoặc để unique index làm trọng tài."

### 38.6 Transaction và rollback

- **Khái niệm:** nhiều thao tác thành công cùng nhau hoặc không có gì xảy ra.
- **Cơ chế hoạt động:** `@Transactional` mở transaction khi vào `apply`, commit khi ra, rollback khi có `RuntimeException`.
- **Tại sao CUN cần nó:** shop không có lịch sử là shop không giải thích được.
- **Trade-off:** giữ khoá đến hết transaction, nên không gọi hệ thống ngoài bên trong.
- **Ví dụ thực tế:** `shopAndHistoryExistTogetherOrNotAtAll` làm cho bảng lịch sử từ chối, rồi kiểm tra rằng shop cũng không còn.
- **Câu hỏi phỏng vấn:** "Gọi method `@Transactional` từ chính class đó thì sao?" **Đáp án:** "Spring dùng proxy, gọi nội bộ không đi qua proxy nên annotation bị bỏ qua. `Shops` dùng MANDATORY để lộ lỗi này ngay."

### 38.7 Transaction bị PostgreSQL huỷ

- **Khái niệm:** sau một lỗi SQL, cả transaction hỏng, không chỉ câu lệnh đó.
- **Cơ chế hoạt động:** mọi câu lệnh sau nhận `25P02`, cho tới khi rollback. Bắt exception trong Java không cứu được.
- **Tại sao CUN cần nó:** slug bị trùng thì phải thử slug khác **trong cùng transaction**.
- **Trade-off:** savepoint cũng giải quyết được, nhưng phức tạp hơn. `ON CONFLICT DO NOTHING` không tạo ra lỗi nào.
- **Ví dụ thực tế:** `Shops.add` trả về `Optional` rỗng thay vì ném exception.
- **Câu hỏi phỏng vấn:** "Bắt `DuplicateKeyException` rồi thử lại được không?" **Đáp án:** "Với PostgreSQL thì không, trong cùng transaction. Phải dùng savepoint, `ON CONFLICT`, hoặc transaction mới."

### 38.8 Xử lý conflict thành câu trả lời

- **Khái niệm:** biến một va chạm dự kiến trước thành 409 có mã rõ ràng.
- **Cơ chế hoạt động:** `ON CONFLICT DO NOTHING` không nói constraint nào bị trùng. Service hỏi lại: nếu tài khoản đã có shop thì 409 `SHOP_EXISTS`, nếu không thì trùng slug và thử tiếp.
- **Tại sao CUN cần nó:** 500 nói "chúng tôi hỏng", 409 nói "bạn đã có shop". Giao diện cần phân biệt.
- **Trade-off:** thêm một câu SELECT, nhưng chỉ khi có va chạm.
- **Ví dụ thực tế:** ở READ COMMITTED, câu SELECT sau thấy được dòng mà bên kia vừa commit. Ở REPEATABLE READ thì không.
- **Câu hỏi phỏng vấn:** "Sao không đọc tên constraint từ message lỗi?" **Đáp án:** "Vì không có lỗi nào để đọc, và dựa vào text của message thì dễ vỡ."

### 38.9 Chủ sở hữu bất biến

- **Khái niệm:** shop thuộc về một tài khoản mãi mãi.
- **Cơ chế hoạt động:** `cun_app` không có quyền UPDATE cột `owner_user_id`, `id`, `slug` và `created_at`.
- **Tại sao CUN cần nó:** đổi được chủ nghĩa là chiếm được shop, kèm sản phẩm và tiền của nó.
- **Trade-off:** chuyển nhượng shop không làm được nếu không có thiết kế mới.
- **Ví dụ thực tế:** `UPDATE shop SET name = …, owner_user_id = …` bị từ chối cả câu với `42501`.
- **Câu hỏi phỏng vấn:** "JPA có `updatable = false`, sao còn cần quyền database?" **Đáp án:** "Annotation chỉ giữ JPA. Quyền database giữ cả SQL viết tay và SQL injection."

### 38.10 Lịch sử chỉ thêm

- **Khái niệm:** bảng chỉ cho thêm dòng, không sửa và không xoá.
- **Cơ chế hoạt động:** `cun_app` chỉ có SELECT và INSERT trên `shop_history`, và không được tự ghi `created_at`.
- **Tại sao CUN cần nó:** khi có tranh cãi "ai từ chối, vì sao", dữ liệu phải đáng tin.
- **Trade-off:** ghi sai thì chỉ có thể ghi thêm dòng mới. Dữ liệu cá nhân trong lý do cũng không tự xoá được (OQ-14).
- **Ví dụ thực tế:** nộp lại xoá `shop.decision_reason`, nhưng lý do cũ vẫn nằm trong lịch sử.
- **Câu hỏi phỏng vấn:** "Append-only có chống được quản trị viên database không?" **Đáp án:** "Không. Nó chỉ là lời hứa về ứng dụng."

### 38.11 Shop history và security audit

- **Khái niệm:** hai nhật ký cho hai người đọc khác nhau.
- **Cơ chế hoạt động:** `shop_history` chứa tên và lý do, cho người bán và admin. `audit_log` chỉ chứa ID và tên cố định, cho việc kiểm tra an ninh.
- **Tại sao CUN cần nó:** chữ tự do có thể chứa dữ liệu cá nhân, mà `audit_log` không xoá được.
- **Trade-off:** một quyết định của admin phải ghi hai nơi, trong cùng transaction.
- **Ví dụ thực tế:** nộp đơn không phải là quyết định, nên M3-02 không ghi gì vào `audit_log`.
- **Câu hỏi phỏng vấn:** "Sao không ghi hết vào một bảng?" **Đáp án:** "Vì quyền đọc, thời gian lưu và nội dung khác nhau. Gộp lại thì phải chọn luật nghiêm nhất cho tất cả, hoặc làm lộ dữ liệu."

### 38.12 Unicode code point

- **Khái niệm:** số hiệu của một ký tự trong Unicode. Khác với byte và khác với `char` của Java.
- **Cơ chế hoạt động:** 😀 là 1 code point, 2 `char`, 4 byte UTF-8. Chữ "ế" có thể là 1 hoặc 3 code point; NFC đưa về 1.
- **Tại sao CUN cần nó:** Java và PostgreSQL phải đếm giống nhau, nếu không request hợp lệ sẽ thành lỗi 500 ở CHECK.
- **Trade-off:** code point vẫn chưa phải "một chữ mắt thấy": emoji gia đình gồm nhiều code point.
- **Ví dụ thực tế:** regex của Java đếm theo code point, giống `char_length`. `String.length()` thì không.
- **Câu hỏi phỏng vấn:** "Tên 60 emoji có hợp lệ không?" **Đáp án:** "Có, và chiếm 240 byte. Giới hạn ký tự không phải là giới hạn byte."

### 38.13 Slug và va chạm

- **Khái niệm:** tên thân thiện trong địa chỉ web.
- **Cơ chế hoạt động:** tách dấu bằng NFD, bỏ dấu, đổi `đ` thành `d`, phần còn lại thành `-`. Trùng thì thêm 6 ký tự ngẫu nhiên, tối đa 6 lần thử.
- **Tại sao CUN cần nó:** nhiều tiệm có thể cùng tên, còn địa chỉ phải là duy nhất.
- **Trade-off:** slug không đổi để link sống lâu, nên có thể mang tên cũ. Đơn không bao giờ được duyệt vẫn giữ slug.
- **Ví dụ thực tế:** NFD không tách được `đ`, vì đó là một chữ cái riêng chứ không phải `d` có dấu. Quên điều này thì "Đồ gỗ" thành "o-go".
- **Câu hỏi phỏng vấn:** "Sao phải giới hạn số lần thử?" **Đáp án:** "Vòng lặp vô hạn giữ transaction và khoá mãi. Có hơn hai tỷ đuôi, nên trượt sáu lần nghĩa là có lỗi khác."

### 38.14 Horizontal authorization

- **Khái niệm:** hai người cùng vai trò không được đụng vào dữ liệu của nhau.
- **Cơ chế hoạt động:** `GET /seller/shop` không có tham số nào. Chủ shop lấy từ phiên và nằm trong câu SQL.
- **Tại sao CUN cần nó:** kiểm tra role không đủ. Mọi khách hàng đều có role CUSTOMER.
- **Trade-off:** admin muốn xem shop phải có endpoint riêng, với luật riêng.
- **Ví dụ thực tế:** gửi kèm `ownerUserId` của người khác không đổi được gì, và ADMIN gọi endpoint này cũng chỉ thấy shop của chính mình.
- **Câu hỏi phỏng vấn:** "IDOR là gì?" **Đáp án:** "Đổi ID trong request để đọc dữ liệu của người khác. Cách chắc nhất là không nhận ID khi server đã biết."

### 38.15 Ranh giới module

- **Khái niệm:** module chỉ nói chuyện qua API công khai.
- **Cơ chế hoạt động:** `seller` gọi `IdentityApi.requireCustomer` trong transaction của mình. Nó không đọc bảng `user_account`.
- **Tại sao CUN cần nó:** luật "tài khoản còn hiệu lực" chỉ nằm ở `identity`. Sửa một chỗ là đủ.
- **Trade-off:** foreign key vẫn nối hai bảng, nên tách thành hai database sau này sẽ tốn công.
- **Ví dụ thực tế:** không có `SellerApi`, vì chưa module nào cần. Build sẽ đỏ nếu `seller` dùng class trong `identity.internal`.
- **Câu hỏi phỏng vấn:** "Hai module chung một transaction có sai không?" **Đáp án:** "Không, đó là lợi thế của modular monolith. Microservices sẽ phải dùng saga cho việc này."

### 38.16 Migration tương thích

- **Khái niệm:** ứng dụng cũ vẫn chạy được trên schema mới.
- **Cơ chế hoạt động:** V10 chỉ thêm bảng và nới CHECK của `audit_log`. Không cột cũ nào đổi.
- **Tại sao CUN cần nó:** khi bản mới lỗi, ta quay lại JAR cũ mà giữ nguyên shop đã tạo.
- **Trade-off:** bảng mới vẫn ảnh hưởng code cũ một chút: tài khoản có shop không xoá được nữa vì foreign key.
- **Ví dụ thực tế:** thay CHECK buộc PostgreSQL quét lại `audit_log` và khoá bảng trong lúc đó. Bảng nhỏ thì không sao, bảng lớn phải dùng `NOT VALID` rồi `VALIDATE`.
- **Câu hỏi phỏng vấn:** "Quay lại JAR cũ có cần xoá bảng mới không?" **Đáp án:** "Không. Xoá là mất dữ liệu, và Flyway sẽ thấy lịch sử không khớp."
