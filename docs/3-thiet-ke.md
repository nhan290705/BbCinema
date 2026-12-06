# 3. Thiết kế hệ thống

## 3.1. Kiến trúc tổng thể

Hệ thống là **một ứng dụng Spring Boot duy nhất** (kiến trúc nguyên khối, chia tầng). Ứng dụng vừa cung cấp REST API, vừa phục vụ
hai loại giao diện:

- **Giao diện React 19 + Vite** (`frontend/`). Bản build được chép vào `static/customer` và phục vụ tại `/home`, `/staff`,
  `/manager/operations`, `/admin/banners`. Đây là giao diện của khách hàng, nhân viên, quản lý,
  cùng màn hình quản lý banner của Admin.
- **Các trang quản trị HTML/CSS/JS tĩnh** (`static/*.html`) cho Admin, cùng trang đăng nhập/đăng ký và trang thanh toán mô phỏng.
  Trang sơ đồ ghế của Quản lý (`/manager-seat-layout.html`) cũng là trang tĩnh, dùng chung trình thiết kế sơ đồ ghế
  (`seat-layout-editor.js`) với Admin nhưng gọi API của Quản lý.

Hai loại giao diện đều gọi cùng một REST API, dùng chung phiên đăng nhập (cookie `JSESSIONID`) và CSRF token.

```mermaid
flowchart LR
    subgraph Client["Trình duyệt"]
        R["Giao diện React<br/>/home · /staff · /manager/operations<br/>/admin/banners"]
        H["Trang HTML tĩnh<br/>/admin.html · /showtime-management.html …<br/>/manager-seat-layout.html"]
        P["Trang thanh toán mô phỏng<br/>/pay/demo/{token}"]
    end
    subgraph App["Ứng dụng Spring Boot (cổng 8080)"]
        SEC["Spring Security<br/>phiên + CSRF + phân quyền theo URL"]
        C["Controller (REST /api/**)"]
        S["Service<br/>nghiệp vụ, giao dịch, khóa dòng"]
        J["BookingExpiryJob<br/>@Scheduled mỗi 15 giây"]
        REPO["Repository (Spring Data JPA)"]
        INIT["Initializer<br/>vai trò, loại ghế, hạng thành viên, dữ liệu mẫu"]
        SW["springdoc OpenAPI<br/>/swagger-ui"]
    end
    DB[("PostgreSQL<br/>bbcinema_db")]
    MAIL["Máy chủ SMTP<br/>(tùy chọn)"]
    FS[("Thư mục uploads/posters")]
    R --> SEC
    H --> SEC
    P --> SEC
    SEC --> C --> S --> REPO --> DB
    J --> S
    INIT --> REPO
    S --> MAIL
    S --> FS
```

### Các tầng trong backend (`com.example.bbcinema`)

| Gói | Số lớp | Vai trò |
| --- | --- | --- |
| `controller` | 31 | Nhận HTTP request, kiểm tra dữ liệu vào (`@Valid`), gọi service. `ApiExceptionHandler` đổi lỗi thành JSON `{"message": "..."}` tiếng Việt |
| `service` | 31 | Nghiệp vụ: đặt vé, giá vé, hoàn tiền, điểm thành viên, vận hành quầy, điều hành rạp, báo cáo… Quản lý giao dịch (`@Transactional`) và khóa dòng |
| `repository` | 29 | Interface Spring Data JPA, gồm truy vấn khóa `SELECT … FOR UPDATE` (`findByIdForUpdate`) |
| `model` | 6 nhóm | Entity JPA ánh xạ 31 bảng: `user`, `cinema`, `movie`, `booking`, `fnb`, `management` |
| `dto` | 10 | Bản ghi (record) request/response của API |
| `enums` | 16 | Các tập trạng thái (suất chiếu, đơn, vé, ghế, ca làm…) |
| `security` | 2 | `SecurityConfig` (phân quyền theo URL, phiên, CSRF, trả 401/403 dạng JSON), `CustomUserDetailsService` |
| `config` | 14 | Bộ khởi tạo dữ liệu, lịch chạy nền, cấu hình Swagger, mở trình duyệt khi khởi động |
| `validation` | 2 | Ràng buộc tự viết (`@PosterUrl`) |

### Các quyết định thiết kế chính

- **Bảo mật**:
  - Đăng nhập bằng phiên (session) của Spring Security, mật khẩu băm BCrypt.
  - Mọi request ghi dữ liệu phải gửi CSRF token lấy từ `GET /api/auth/csrf`.
  - Phân quyền theo tiền tố URL: `/api/admin/**` (ADMIN), `/api/manager/**` (MANAGER), `/api/staff/**` (STAFF),
    `/api/customer/**` và `/api/booking-sessions/**` (CUSTOMER).
  - API trả 401/403 dạng JSON. Riêng khi trình duyệt mở thẳng một trang cần đăng nhập thì được chuyển về `/login`.
- **Múi giờ**: giờ chiếu lưu dạng `timestamp` theo giờ Việt Nam. Nghiệp vụ đặt vé, suất chiếu, hoàn tiền, soát vé dùng một
  `Clock` theo múi `Asia/Ho_Chi_Minh` nên so sánh thời gian nhất quán và kiểm thử được. Một số chỗ đọc lịch chiếu và ưu đãi gọi trực tiếp
  `LocalDateTime.now(ZoneId.of("Asia/Ho_Chi_Minh"))`.
- **Chống bán trùng ghế**, gồm ba lớp:
  1. Mọi thao tác giữ ghế và thanh toán của cùng một suất đều khóa dòng phòng chiếu rồi tới dòng suất chiếu
     (`PESSIMISTIC_WRITE`), nên các request được xử lý lần lượt.
  2. Bảng `tickets` có `UNIQUE(showtime_id, seat_id)`.
  3. Chỉ mục duy nhất có điều kiện `ux_seat_holds_active_seat` bảo đảm mỗi ghế chỉ có một lượt giữ `HOLDING`.
- **Dữ liệu mẫu**: các `Initializer` chạy khi khởi động và chỉ thêm phần còn thiếu theo khóa tự nhiên, nên chạy lại không bị
  nhân đôi dữ liệu. `SampleActivityService` thêm dữ liệu hoạt động: Quản lý, nhân viên, ca làm, khách hàng mẫu và đơn đã thanh toán.
  Dữ liệu này được ghi theo đúng quy tắc của ứng dụng: giá vé lấy từ `showtime_prices`, tiền mặt khớp sổ ca, điểm và hạng tính bằng
  `LoyaltyService`, đơn hoàn có vé bị xóa và giao dịch âm. Lần chạy sau chỉ thêm đơn mới hơn lần trước, không sửa dòng đã có.
- **Giá vé**: giá cuối cùng của từng loại ghế được lưu trong `showtime_prices` khi tạo suất. `TicketPricing` chỉ gợi ý giá theo
  bảng giá, nên đổi bảng giá không làm thay đổi giá của vé đã bán.

## 3.2. Mô hình dữ liệu (ERD)

CSDL PostgreSQL gồm **31 bảng**, do Hibernate tạo từ các entity JPA (`spring.jpa.hibernate.ddl-auto=update`). Bản DDL đầy đủ được xuất ra tệp `database/schema.sql`, dữ liệu mẫu ở `database/seed.sql`.

Ký hiệu quan hệ trong các sơ đồ Mermaid:

- `||--o{`: một – nhiều, khóa ngoại bắt buộc (NOT NULL).
- `|o--o{`: một – nhiều, khóa ngoại có thể rỗng.
- `||--o|` hoặc `|o--o|`: một – một (khóa ngoại có ràng buộc UNIQUE).
- Nhãn trên đường nối là tên cột khóa ngoại ở bảng con.

### 3.2.1. ERD tổng quát

Sơ đồ chỉ thể hiện 63 quan hệ khóa ngoại giữa 31 bảng. Cột của từng bảng được vẽ ở các sơ đồ theo nhóm bên dưới.

```mermaid
erDiagram
    cinemas |o--o{ approval_requests : "cinema_id"
    users ||--o{ approval_requests : "requested_by_id"
    users |o--o{ approval_requests : "reviewed_by_manager_id"
    users ||--o{ audit_logs : "actor_user_id"
    cinemas |o--o{ audit_logs : "cinema_id"
    cinemas ||--o{ auditoriums : "cinema_id"
    orders |o--o| booking_sessions : "order_id"
    showtimes ||--o{ booking_sessions : "showtime_id"
    users ||--o{ booking_sessions : "user_id"
    cinemas ||--o{ cinema_inventories : "cinema_id"
    products ||--o{ cinema_inventories : "product_id"
    provinces ||--o{ cinemas : "province_id"
    products ||--o{ combo_items : "child_product_id"
    products ||--o{ combo_items : "combo_product_id"
    movies |o--o{ homepage_banners : "movie_id"
    genres ||--o{ movie_genres : "genre_id"
    movies ||--o{ movie_genres : "movie_id"
    users ||--o{ notifications : "user_id"
    orders ||--o{ order_products : "order_id"
    products ||--o{ order_products : "product_id"
    cinemas ||--o{ orders : "cinema_id"
    users |o--o{ orders : "customer_id"
    promotions |o--o{ orders : "promotion_id"
    users |o--o{ orders : "served_by_staff_id"
    staff_shifts |o--o{ orders : "shift_id"
    users |o--o{ orders : "staff_id"
    orders ||--o{ payments : "order_id"
    orders |o--o{ point_histories : "order_id"
    users ||--o{ point_histories : "user_id"
    users |o--o{ promotions : "approved_by_manager_id"
    orders ||--o| refunds : "order_id"
    users |o--o{ refunds : "requested_by_id"
    booking_sessions |o--o{ seat_holds : "booking_session_id"
    orders |o--o{ seat_holds : "order_id"
    seats ||--o{ seat_holds : "seat_id"
    showtimes ||--o{ seat_holds : "showtime_id"
    users ||--o{ seat_holds : "user_id"
    auditoriums ||--o{ seats : "auditorium_id"
    seat_types ||--o{ seats : "seat_type_id"
    seat_types ||--o{ showtime_prices : "seat_type_id"
    showtimes ||--o{ showtime_prices : "showtime_id"
    auditoriums ||--o{ showtimes : "auditorium_id"
    movies ||--o{ showtimes : "movie_id"
    auditoriums |o--o{ staff_incidents : "auditorium_id"
    cinemas ||--o{ staff_incidents : "cinema_id"
    orders |o--o{ staff_incidents : "order_id"
    users ||--o{ staff_incidents : "reporter_id"
    users |o--o{ staff_incidents : "resolved_by_id"
    showtimes |o--o{ staff_incidents : "showtime_id"
    users ||--o{ staff_shifts : "assigned_by_manager_id"
    cinemas ||--o{ staff_shifts : "cinema_id"
    users |o--o{ staff_shifts : "closed_by_id"
    users |o--o{ staff_shifts : "confirmed_by_id"
    staff_shifts |o--o{ staff_shifts : "handed_over_to_shift_id"
    users ||--o{ staff_shifts : "staff_id"
    users |o--o{ tickets : "checked_in_by_staff_id"
    orders ||--o{ tickets : "order_id"
    seats ||--o{ tickets : "seat_id"
    showtimes ||--o{ tickets : "showtime_id"
    cinemas |o--o{ users : "assigned_cinema_id"
    provinces |o--o{ users : "preferred_province_id"
    roles ||--o{ users : "role_id"
    membership_tiers |o--o{ users : "tier_id"
```

### 3.2.2. Nhóm người dùng, phân quyền, thành viên

Bảng trong nhóm: `roles`, `membership_tiers`, `users`, `point_histories`, `notifications`. Các bảng ngoài nhóm chỉ hiện tên để thể hiện quan hệ.

```mermaid
erDiagram
    roles {
        integer id PK
        varchar role_name UK
        jsonb permissions_json
    }
    membership_tiers {
        integer id PK
        varchar tier_name UK
        integer min_points_required
        numeric points_earn_rate
        numeric discount_percent
        boolean is_active
    }
    users {
        bigint id PK
        integer role_id FK
        integer tier_id FK
        bigint assigned_cinema_id FK
        integer preferred_province_id FK
        varchar full_name
        varchar email UK
        varchar phone UK
        varchar password_hash
        date dob
        varchar work_position
        integer current_points
        varchar status
        varchar password_reset_hash UK
        timestamp password_reset_expires
        varchar password_otp_hash
        timestamp password_otp_expires
        integer password_otp_attempts
        numeric last_lat
        numeric last_lng
        timestamp created_at
        timestamp updated_at
    }
    point_histories {
        bigint id PK
        bigint user_id FK
        bigint order_id FK
        integer points_change
        integer balance_after
        varchar reason
        timestamp created_at
    }
    notifications {
        bigint id PK
        bigint user_id FK
        varchar type
        varchar title
        text content
        boolean is_read
        timestamp created_at
    }
    users ||--o{ approval_requests : "requested_by_id"
    users |o--o{ approval_requests : "reviewed_by_manager_id"
    users ||--o{ audit_logs : "actor_user_id"
    users ||--o{ booking_sessions : "user_id"
    users ||--o{ notifications : "user_id"
    users |o--o{ orders : "customer_id"
    users |o--o{ orders : "served_by_staff_id"
    users |o--o{ orders : "staff_id"
    orders |o--o{ point_histories : "order_id"
    users ||--o{ point_histories : "user_id"
    users |o--o{ promotions : "approved_by_manager_id"
    users |o--o{ refunds : "requested_by_id"
    users ||--o{ seat_holds : "user_id"
    users ||--o{ staff_incidents : "reporter_id"
    users |o--o{ staff_incidents : "resolved_by_id"
    users ||--o{ staff_shifts : "assigned_by_manager_id"
    users |o--o{ staff_shifts : "closed_by_id"
    users |o--o{ staff_shifts : "confirmed_by_id"
    users ||--o{ staff_shifts : "staff_id"
    users |o--o{ tickets : "checked_in_by_staff_id"
    cinemas |o--o{ users : "assigned_cinema_id"
    provinces |o--o{ users : "preferred_province_id"
    roles ||--o{ users : "role_id"
    membership_tiers |o--o{ users : "tier_id"
```

### 3.2.3. Nhóm rạp, phòng chiếu, ghế

Bảng trong nhóm: `provinces`, `cinemas`, `auditoriums`, `seat_types`, `seats`. Các bảng ngoài nhóm chỉ hiện tên để thể hiện quan hệ.

```mermaid
erDiagram
    provinces {
        integer id PK
        varchar code UK
        varchar province_name
    }
    cinemas {
        bigint id PK
        integer province_id FK
        varchar cinema_name
        varchar address
        varchar hotline
        numeric latitude
        numeric longitude
        varchar status
        timestamp created_at
    }
    auditoriums {
        bigint id PK
        bigint cinema_id FK
        varchar name
        integer total_rows
        integer total_cols
        integer seat_width
        integer seat_height
        integer column_gap
        integer row_gap
        varchar screen_position
        varchar status
    }
    seat_types {
        integer id PK
        varchar type_name UK
        integer seat_span
        numeric default_surcharge
    }
    seats {
        bigint id PK
        bigint auditorium_id FK
        integer seat_type_id FK
        varchar row_label
        integer col_number
        integer grid_x
        integer grid_y
        integer width_units
        varchar status
    }
    cinemas |o--o{ approval_requests : "cinema_id"
    cinemas |o--o{ audit_logs : "cinema_id"
    cinemas ||--o{ auditoriums : "cinema_id"
    cinemas ||--o{ cinema_inventories : "cinema_id"
    provinces ||--o{ cinemas : "province_id"
    cinemas ||--o{ orders : "cinema_id"
    seats ||--o{ seat_holds : "seat_id"
    auditoriums ||--o{ seats : "auditorium_id"
    seat_types ||--o{ seats : "seat_type_id"
    seat_types ||--o{ showtime_prices : "seat_type_id"
    auditoriums ||--o{ showtimes : "auditorium_id"
    auditoriums |o--o{ staff_incidents : "auditorium_id"
    cinemas ||--o{ staff_incidents : "cinema_id"
    cinemas ||--o{ staff_shifts : "cinema_id"
    seats ||--o{ tickets : "seat_id"
    cinemas |o--o{ users : "assigned_cinema_id"
    provinces |o--o{ users : "preferred_province_id"
```

### 3.2.4. Nhóm phim, suất chiếu, giá vé, banner

Bảng trong nhóm: `genres`, `movies`, `movie_genres`, `showtimes`, `showtime_prices`, `homepage_banners`. Các bảng ngoài nhóm chỉ hiện tên để thể hiện quan hệ.

```mermaid
erDiagram
    genres {
        integer id PK
        varchar genre_name UK
    }
    movies {
        bigint id PK
        varchar title
        text description
        varchar director
        text cast_list
        integer duration_minutes
        date release_date
        varchar age_rating
        varchar poster_url
        varchar trailer_url
        varchar status
        timestamp created_at
    }
    movie_genres {
        bigint movie_id PK,FK
        integer genre_id PK,FK
    }
    showtimes {
        bigint id PK
        bigint movie_id FK
        bigint auditorium_id FK
        timestamp start_time
        timestamp end_time
        varchar format
        numeric base_price
        varchar status
        timestamp created_at
    }
    showtime_prices {
        bigint id PK
        bigint showtime_id FK
        integer seat_type_id FK
        numeric price
    }
    homepage_banners {
        bigint id PK
        bigint movie_id FK
        varchar title
        varchar subtitle
        varchar eyebrow
        varchar description
        varchar meta
        varchar badge
        varchar tone
        varchar image
        integer sort_order
        boolean active
        boolean deleted
        bigint version
    }
    showtimes ||--o{ booking_sessions : "showtime_id"
    movies |o--o{ homepage_banners : "movie_id"
    genres ||--o{ movie_genres : "genre_id"
    movies ||--o{ movie_genres : "movie_id"
    showtimes ||--o{ seat_holds : "showtime_id"
    seat_types ||--o{ showtime_prices : "seat_type_id"
    showtimes ||--o{ showtime_prices : "showtime_id"
    auditoriums ||--o{ showtimes : "auditorium_id"
    movies ||--o{ showtimes : "movie_id"
    showtimes |o--o{ staff_incidents : "showtime_id"
    showtimes ||--o{ tickets : "showtime_id"
```

### 3.2.5. Nhóm đặt vé, đơn hàng, thanh toán, vé, hoàn tiền

Bảng trong nhóm: `booking_sessions`, `seat_holds`, `orders`, `order_products`, `payments`, `tickets`, `refunds`. Các bảng ngoài nhóm chỉ hiện tên để thể hiện quan hệ.

```mermaid
erDiagram
    booking_sessions {
        uuid id PK
        bigint user_id FK
        bigint showtime_id FK
        bigint order_id FK,UK
        timestamp started_at
        timestamp expires_at
        varchar status
    }
    seat_holds {
        bigint id PK
        bigint showtime_id FK
        bigint seat_id FK
        bigint user_id FK
        uuid booking_session_id FK
        bigint order_id FK
        timestamp held_at
        timestamp expires_at
        varchar status
    }
    orders {
        bigint id PK
        varchar order_code UK
        bigint customer_id FK
        bigint cinema_id FK
        varchar order_channel
        bigint staff_id FK
        bigint shift_id FK
        bigint promotion_id FK
        numeric ticket_subtotal
        numeric product_subtotal
        numeric discount_amount
        integer points_used
        numeric points_discount_amount
        numeric final_amount
        varchar payment_status
        timestamp expires_at
        uuid demo_payment_token UK
        varchar recipient_name
        varchar recipient_phone
        varchar recipient_email
        varchar fnb_fulfillment_status
        timestamp served_at
        bigint served_by_staff_id FK
        timestamp created_at
    }
    order_products {
        bigint id PK
        bigint order_id FK
        bigint product_id FK
        varchar item_name
        integer quantity
        numeric unit_price
        numeric total_price
        varchar item_status
    }
    payments {
        bigint id PK
        bigint order_id FK
        varchar payment_method
        numeric amount
        varchar transaction_ref UK
        varchar status
        timestamp paid_at
        jsonb gateway_response_json
    }
    tickets {
        bigint id PK
        bigint order_id FK
        bigint showtime_id FK
        bigint seat_id FK
        varchar ticket_code UK
        varchar qr_code_hash UK
        numeric price
        varchar checkin_status
        timestamp checked_in_at
        bigint checked_in_by_staff_id FK
    }
    refunds {
        bigint id PK
        bigint order_id FK,UK
        bigint requested_by_id FK
        varchar kind
        integer refund_percent
        numeric amount
        numeric fee
        varchar payment_method
        varchar reason
        jsonb details_json
        timestamp created_at
    }
    orders |o--o| booking_sessions : "order_id"
    showtimes ||--o{ booking_sessions : "showtime_id"
    users ||--o{ booking_sessions : "user_id"
    orders ||--o{ order_products : "order_id"
    products ||--o{ order_products : "product_id"
    cinemas ||--o{ orders : "cinema_id"
    users |o--o{ orders : "customer_id"
    promotions |o--o{ orders : "promotion_id"
    users |o--o{ orders : "served_by_staff_id"
    staff_shifts |o--o{ orders : "shift_id"
    users |o--o{ orders : "staff_id"
    orders ||--o{ payments : "order_id"
    orders |o--o{ point_histories : "order_id"
    orders ||--o| refunds : "order_id"
    users |o--o{ refunds : "requested_by_id"
    booking_sessions |o--o{ seat_holds : "booking_session_id"
    orders |o--o{ seat_holds : "order_id"
    seats ||--o{ seat_holds : "seat_id"
    showtimes ||--o{ seat_holds : "showtime_id"
    users ||--o{ seat_holds : "user_id"
    orders |o--o{ staff_incidents : "order_id"
    users |o--o{ tickets : "checked_in_by_staff_id"
    orders ||--o{ tickets : "order_id"
    seats ||--o{ tickets : "seat_id"
    showtimes ||--o{ tickets : "showtime_id"
```

### 3.2.6. Nhóm bắp nước, combo, khuyến mãi

Bảng trong nhóm: `products`, `combo_items`, `cinema_inventories`, `promotions`. Các bảng ngoài nhóm chỉ hiện tên để thể hiện quan hệ.

```mermaid
erDiagram
    products {
        bigint id PK
        varchar sku UK
        varchar name
        varchar category
        numeric price
        boolean is_combo
        varchar image_url
        varchar status
    }
    combo_items {
        bigint combo_product_id PK,FK
        bigint child_product_id PK,FK
        integer quantity
    }
    cinema_inventories {
        bigint id PK
        bigint cinema_id FK
        bigint product_id FK
        integer stock_quantity
        varchar sale_status
        timestamp updated_at
    }
    promotions {
        bigint id PK
        varchar promo_code UK
        varchar title
        varchar discount_type
        numeric discount_value
        numeric max_discount_amount
        integer usage_limit
        integer used_count
        timestamp start_date
        timestamp end_date
        jsonb conditions_json
        varchar approval_status
        bigint approved_by_manager_id FK
    }
    cinemas ||--o{ cinema_inventories : "cinema_id"
    products ||--o{ cinema_inventories : "product_id"
    products ||--o{ combo_items : "child_product_id"
    products ||--o{ combo_items : "combo_product_id"
    products ||--o{ order_products : "product_id"
    promotions |o--o{ orders : "promotion_id"
    users |o--o{ promotions : "approved_by_manager_id"
```

### 3.2.7. Nhóm vận hành rạp: ca làm, sự cố, đề xuất, nhật ký

Bảng trong nhóm: `staff_shifts`, `staff_incidents`, `approval_requests`, `audit_logs`. Các bảng ngoài nhóm chỉ hiện tên để thể hiện quan hệ.

```mermaid
erDiagram
    staff_shifts {
        bigint id PK
        bigint staff_id FK
        bigint cinema_id FK
        bigint assigned_by_manager_id FK
        timestamp shift_start
        timestamp shift_end
        timestamp actual_start
        varchar status
        numeric opening_cash
        numeric closing_cash
        numeric total_pos_revenue
        bigint confirmed_by_id FK
        bigint closed_by_id FK
        timestamp closed_at
        varchar closing_note
        bigint handed_over_to_shift_id FK
        varchar handoff_note
    }
    staff_incidents {
        bigint id PK
        bigint cinema_id FK
        bigint reporter_id FK
        varchar kind
        varchar description
        bigint auditorium_id FK
        bigint showtime_id FK
        bigint order_id FK
        varchar maintenance_status
        numeric maintenance_cost
        varchar resolution
        bigint resolved_by_id FK
        timestamp resolved_at
        timestamp created_at
    }
    approval_requests {
        bigint id PK
        bigint cinema_id FK
        bigint requested_by_id FK
        varchar request_type
        varchar target_table
        bigint target_record_id
        jsonb payload_json
        varchar status
        bigint reviewed_by_manager_id FK
        timestamp reviewed_at
        text review_note
        timestamp created_at
    }
    audit_logs {
        bigint id PK
        bigint actor_user_id FK
        bigint cinema_id FK
        varchar action
        varchar entity_name
        bigint entity_id
        jsonb old_value_json
        jsonb new_value_json
        varchar ip_address
        timestamp created_at
    }
    cinemas |o--o{ approval_requests : "cinema_id"
    users ||--o{ approval_requests : "requested_by_id"
    users |o--o{ approval_requests : "reviewed_by_manager_id"
    users ||--o{ audit_logs : "actor_user_id"
    cinemas |o--o{ audit_logs : "cinema_id"
    staff_shifts |o--o{ orders : "shift_id"
    auditoriums |o--o{ staff_incidents : "auditorium_id"
    cinemas ||--o{ staff_incidents : "cinema_id"
    orders |o--o{ staff_incidents : "order_id"
    users ||--o{ staff_incidents : "reporter_id"
    users |o--o{ staff_incidents : "resolved_by_id"
    showtimes |o--o{ staff_incidents : "showtime_id"
    users ||--o{ staff_shifts : "assigned_by_manager_id"
    cinemas ||--o{ staff_shifts : "cinema_id"
    users |o--o{ staff_shifts : "closed_by_id"
    users |o--o{ staff_shifts : "confirmed_by_id"
    staff_shifts |o--o{ staff_shifts : "handed_over_to_shift_id"
    users ||--o{ staff_shifts : "staff_id"
```

## 3.3. Ràng buộc toàn vẹn

| Loại ràng buộc | Số lượng | Ghi chú |
| --- | --- | --- |
| Khóa chính | 31 | Cột `id` tự tăng (IDENTITY); riêng `booking_sessions.id` là UUID; `movie_genres` và `combo_items` dùng khóa chính ghép |
| Khóa ngoại | 63 | Không khai báo `ON DELETE CASCADE`, nên không xóa dây chuyền ngoài ý muốn |
| UNIQUE | 22 | Ví dụ: `users.email`, `users.phone`, `orders.order_code`, `tickets.ticket_code`, `refunds.order_id`, `tickets(showtime_id, seat_id)` |
| CHECK | 19 | Giới hạn giá trị các cột trạng thái/phân loại theo enum Java |
| Chỉ mục duy nhất có điều kiện | 1 | `ux_seat_holds_active_seat` trên `seat_holds(showtime_id, seat_id) WHERE status = 'HOLDING'` |
| Chỉ mục thường | 7 | Phục vụ tìm lượt giữ/phiên hết hạn, tra lịch phòng, banner, sự cố |

Các ràng buộc nghiệp vụ quan trọng nhất được bảo đảm ngay ở tầng CSDL:

1. **Một ghế chỉ bán một lần cho mỗi suất**: `UNIQUE(showtime_id, seat_id)` trên `tickets`.
2. **Một ghế chỉ có một lượt giữ đang hiệu lực**: chỉ mục `ux_seat_holds_active_seat`. Chỉ mục này được tạo bởi `BookingIntegrityInitializer` khi ứng dụng khởi động, vì JPA không khai báo được chỉ mục có điều kiện.
3. **Mỗi đơn chỉ hoàn tiền một lần**: `UNIQUE(order_id)` trên `refunds`.
4. **Mỗi đơn chỉ cộng điểm một lần**: `UNIQUE(order_id, reason)` trên `point_histories`, kèm kiểm tra trước trong `LoyaltyService` (lý do `EARN_FROM_ORDER`).

Các ràng buộc phụ thuộc thời gian (không trùng lịch phòng, 15 phút dọn phòng, mốc hoàn tiền, mốc soát vé) được kiểm tra ở tầng service, trong giao dịch có khóa dòng.

## 3.4. Từ điển dữ liệu

Mỗi bảng gồm: tên cột, kiểu dữ liệu PostgreSQL, ràng buộc và ý nghĩa. Các giá trị liệt kê sau "CHECK" là giá trị hợp lệ do CSDL kiểm tra; ghi chú "Giá trị dùng trong code" cho biết các giá trị mà mã nguồn thực sự ghi vào cột.

#### 3.4.1. Bảng `roles` – Vai trò

Bốn vai trò của hệ thống (Customer, Staff, Manager, Admin), tạo sẵn khi khởi động.

| Cột | Kiểu dữ liệu | Ràng buộc | Ý nghĩa |
| --- | --- | --- | --- |
| `id` | integer | PK, tự tăng | Khóa chính |
| `role_name` | varchar(50) | NOT NULL; UNIQUE | Tên vai trò: Customer, Staff, Manager, Admin |
| `permissions_json` | jsonb | — | Dự phòng cho quyền chi tiết (JSON), hiện không dùng để phân quyền |

#### 3.4.2. Bảng `membership_tiers` – Hạng thành viên

Hạng khách hàng thân thiết: Member (0 điểm, hệ số 1,00), Silver (2.000 điểm, 1,20), Gold (5.000 điểm, 1,50).

| Cột | Kiểu dữ liệu | Ràng buộc | Ý nghĩa |
| --- | --- | --- | --- |
| `id` | integer | PK, tự tăng | Khóa chính |
| `tier_name` | varchar(50) | NOT NULL; UNIQUE | Tên hạng |
| `min_points_required` | integer | NOT NULL | Số điểm tích lũy tối thiểu để đạt hạng |
| `points_earn_rate` | numeric(5,2) | NOT NULL | Hệ số nhân điểm khi tích điểm |
| `discount_percent` | numeric(5,2) | — | Phần trăm giảm giá của hạng (cột dự phòng). Giá trị dùng trong code: khởi tạo bằng 0 và không được đọc trong code |
| `is_active` | boolean | NOT NULL | Hạng còn được dùng hay không |

#### 3.4.3. Bảng `users` – Người dùng

Tài khoản của mọi vai trò. Nhân viên và Quản lý được gán vào một rạp.

| Cột | Kiểu dữ liệu | Ràng buộc | Ý nghĩa |
| --- | --- | --- | --- |
| `id` | bigint | PK, tự tăng | Khóa chính |
| `role_id` | integer | FK → `roles`; NOT NULL | Vai trò của tài khoản |
| `tier_id` | integer | FK → `membership_tiers` | Hạng thành viên hiện tại (khách hàng) |
| `assigned_cinema_id` | bigint | FK → `cinemas` | Rạp làm việc (Nhân viên, Quản lý) |
| `preferred_province_id` | integer | FK → `provinces` | Tỉnh/thành ưa thích của khách |
| `full_name` | varchar(100) | NOT NULL | Họ tên |
| `email` | varchar(120) | NOT NULL; UNIQUE | Email đăng nhập, duy nhất |
| `phone` | varchar(20) | NOT NULL; UNIQUE | Số điện thoại, duy nhất |
| `password_hash` | varchar(255) | NOT NULL | Mật khẩu đã băm BCrypt |
| `dob` | date | — | Ngày sinh |
| `work_position` | varchar(80) | — | Chức danh công việc (nhân sự) |
| `current_points` | integer | NOT NULL | Số điểm hiện có |
| `status` | varchar(30) | NOT NULL; CHECK: ACTIVE, LOCKED, PENDING_APPROVAL, ARCHIVED | Trạng thái tài khoản |
| `password_reset_hash` | varchar(64) | UNIQUE | Mã băm của phiên đặt lại mật khẩu (dùng một lần). Giá trị dùng trong code: SHA-256 của token một lần, hiệu lực 5 phút |
| `password_reset_expires` | timestamp | — | Hạn của phiên đặt lại mật khẩu |
| `password_otp_hash` | varchar(100) | — | Mã OTP quên mật khẩu đã băm. Giá trị dùng trong code: OTP 6 chữ số, hiệu lực 10 phút, tối đa 5 lần nhập sai |
| `password_otp_expires` | timestamp | — | Hạn của OTP |
| `password_otp_attempts` | integer | — | Số lần nhập sai OTP |
| `last_lat` | numeric(10,7) | — | Vĩ độ gần nhất của khách (gợi ý rạp gần) |
| `last_lng` | numeric(10,7) | — | Kinh độ gần nhất của khách |
| `created_at` | timestamp | — | Thời điểm tạo |
| `updated_at` | timestamp | — | Thời điểm cập nhật |

#### 3.4.4. Bảng `point_histories` – Lịch sử điểm

Mỗi lần cộng/trừ điểm của khách.

| Cột | Kiểu dữ liệu | Ràng buộc | Ý nghĩa |
| --- | --- | --- | --- |
| `id` | bigint | PK, tự tăng | Khóa chính |
| `user_id` | bigint | FK → `users`; NOT NULL | Khách hàng |
| `order_id` | bigint | FK → `orders` | Đơn liên quan |
| `points_change` | integer | NOT NULL | Số điểm thay đổi (âm là trừ) |
| `balance_after` | integer | NOT NULL | Số dư sau thay đổi |
| `reason` | varchar(50) | NOT NULL | Lý do. Giá trị dùng trong code: `EARN_FROM_ORDER`, `REDEEM_DISCOUNT`, `REFUND_REDEEM`, `REVOKE_EARN` |
| `created_at` | timestamp | — | Thời điểm |

Ràng buộc/chỉ mục trên nhiều cột: UNIQUE(order_id, reason).

#### 3.4.5. Bảng `notifications` – Thông báo

Thông báo gửi tới tài khoản khách hàng.

| Cột | Kiểu dữ liệu | Ràng buộc | Ý nghĩa |
| --- | --- | --- | --- |
| `id` | bigint | PK, tự tăng | Khóa chính |
| `user_id` | bigint | FK → `users`; NOT NULL | Người nhận |
| `type` | varchar(30) | NOT NULL | Loại thông báo. Giá trị dùng trong code: `BOOKING` (phát vé, đổi giờ/hủy suất), `PAYMENT` (hoàn tiền), `PROMOTION` (cộng điểm, lên hạng) |
| `title` | varchar(200) | NOT NULL | Tiêu đề |
| `content` | text | NOT NULL | Nội dung |
| `is_read` | boolean | NOT NULL | Đã đọc hay chưa |
| `created_at` | timestamp | — | Thời điểm tạo |

#### 3.4.6. Bảng `provinces` – Tỉnh/thành

Danh mục tỉnh/thành phố để nhóm rạp.

| Cột | Kiểu dữ liệu | Ràng buộc | Ý nghĩa |
| --- | --- | --- | --- |
| `id` | integer | PK, tự tăng | Khóa chính |
| `code` | varchar(20) | UNIQUE | Mã tỉnh/thành (ví dụ 01 – Hà Nội, 79 – TP. Hồ Chí Minh) |
| `province_name` | varchar(100) | NOT NULL | Tên tỉnh/thành |

#### 3.4.7. Bảng `cinemas` – Rạp

Cụm rạp của chuỗi BB Cinema.

| Cột | Kiểu dữ liệu | Ràng buộc | Ý nghĩa |
| --- | --- | --- | --- |
| `id` | bigint | PK, tự tăng | Khóa chính |
| `province_id` | integer | FK → `provinces`; NOT NULL | Tỉnh/thành của rạp |
| `cinema_name` | varchar(150) | NOT NULL | Tên rạp |
| `address` | varchar(255) | NOT NULL | Địa chỉ |
| `hotline` | varchar(20) | — | Số điện thoại rạp |
| `latitude` | numeric(10,7) | — | Vĩ độ |
| `longitude` | numeric(10,7) | — | Kinh độ |
| `status` | varchar(30) | NOT NULL; CHECK: ACTIVE, MAINTENANCE, ARCHIVED | Trạng thái hoạt động |
| `created_at` | timestamp | — | Thời điểm tạo |

#### 3.4.8. Bảng `auditoriums` – Phòng chiếu

Phòng chiếu thuộc một rạp, kèm kích thước lưới và thông số hiển thị sơ đồ ghế.

| Cột | Kiểu dữ liệu | Ràng buộc | Ý nghĩa |
| --- | --- | --- | --- |
| `id` | bigint | PK, tự tăng | Khóa chính |
| `cinema_id` | bigint | FK → `cinemas`; NOT NULL | Rạp chứa phòng |
| `name` | varchar(100) | NOT NULL | Tên phòng (ví dụ Phòng 01) |
| `total_rows` | integer | NOT NULL | Số hàng của lưới ghế |
| `total_cols` | integer | NOT NULL | Số cột của lưới ghế |
| `seat_width` | integer | — | Độ rộng ô ghế khi hiển thị (px) |
| `seat_height` | integer | — | Chiều cao ô ghế khi hiển thị (px) |
| `column_gap` | integer | — | Khoảng cách giữa các cột (px) |
| `row_gap` | integer | — | Khoảng cách giữa các hàng (px) |
| `screen_position` | varchar(10) | — | Vị trí màn hình trên sơ đồ. Giá trị dùng trong code: `TOP`, `BOTTOM` |
| `status` | varchar(30) | NOT NULL; CHECK: ACTIVE, MAINTENANCE, INACTIVE | Trạng thái phòng |

#### 3.4.9. Bảng `seat_types` – Loại ghế

Loại ghế và phụ thu mặc định: STANDARD (thường), VIP, COUPLE (ghế đôi chiếm 2 ô).

| Cột | Kiểu dữ liệu | Ràng buộc | Ý nghĩa |
| --- | --- | --- | --- |
| `id` | integer | PK, tự tăng | Khóa chính |
| `type_name` | varchar(50) | NOT NULL; UNIQUE | Mã loại ghế, duy nhất |
| `seat_span` | integer | NOT NULL | Số ô ghế chiếm (1: đơn, 2: đôi) |
| `default_surcharge` | numeric(12,2) | NOT NULL | Phụ thu mặc định so với ghế thường, dùng khi tính giá gợi ý |

#### 3.4.10. Bảng `seats` – Ghế

Từng vị trí trên sơ đồ phòng, kể cả lối đi.

| Cột | Kiểu dữ liệu | Ràng buộc | Ý nghĩa |
| --- | --- | --- | --- |
| `id` | bigint | PK, tự tăng | Khóa chính |
| `auditorium_id` | bigint | FK → `auditoriums`; NOT NULL | Phòng chứa ghế |
| `seat_type_id` | integer | FK → `seat_types`; NOT NULL | Loại ghế |
| `row_label` | varchar(5) | NOT NULL | Ký hiệu hàng (A, B, …, AA) |
| `col_number` | integer | NOT NULL | Số ghế trong hàng |
| `grid_x` | integer | NOT NULL | Tọa độ cột trên lưới |
| `grid_y` | integer | NOT NULL | Tọa độ hàng trên lưới |
| `width_units` | integer | — | Độ rộng hiển thị theo số ô |
| `status` | varchar(30) | NOT NULL; CHECK: AVAILABLE, BROKEN, AISLE, BLOCKED | Tình trạng vật lý của vị trí |

Ràng buộc/chỉ mục trên nhiều cột: UNIQUE(auditorium_id, row_label, col_number).

#### 3.4.11. Bảng `genres` – Thể loại

Thể loại phim.

| Cột | Kiểu dữ liệu | Ràng buộc | Ý nghĩa |
| --- | --- | --- | --- |
| `id` | integer | PK, tự tăng | Khóa chính |
| `genre_name` | varchar(100) | NOT NULL; UNIQUE | Tên thể loại, duy nhất |

#### 3.4.12. Bảng `movies` – Phim

Thông tin phim.

| Cột | Kiểu dữ liệu | Ràng buộc | Ý nghĩa |
| --- | --- | --- | --- |
| `id` | bigint | PK, tự tăng | Khóa chính |
| `title` | varchar(200) | NOT NULL | Tên phim |
| `description` | text | — | Nội dung tóm tắt |
| `director` | varchar(150) | — | Đạo diễn |
| `cast_list` | text | — | Diễn viên |
| `duration_minutes` | integer | NOT NULL | Thời lượng (phút) |
| `release_date` | date | — | Ngày khởi chiếu |
| `age_rating` | varchar(10) | NOT NULL | Phân loại độ tuổi: P, K, T13, T16, T18 |
| `poster_url` | varchar(255) | — | Đường dẫn poster (tải lên hoặc URL) |
| `trailer_url` | varchar(255) | — | Đường dẫn trailer YouTube |
| `status` | varchar(30) | NOT NULL; CHECK: COMING_SOON, NOW_SHOWING, ENDED, HIDDEN | Trạng thái phát hành |
| `created_at` | timestamp | — | Thời điểm tạo |

#### 3.4.13. Bảng `movie_genres` – Phim – Thể loại

Bảng nối nhiều–nhiều giữa phim và thể loại.

| Cột | Kiểu dữ liệu | Ràng buộc | Ý nghĩa |
| --- | --- | --- | --- |
| `movie_id` | bigint | PK (ghép); FK → `movies` | Phim |
| `genre_id` | integer | PK (ghép); FK → `genres` | Thể loại |

#### 3.4.14. Bảng `showtimes` – Suất chiếu

Một lần chiếu một phim tại một phòng. Giờ kết thúc = giờ bắt đầu + thời lượng phim.

| Cột | Kiểu dữ liệu | Ràng buộc | Ý nghĩa |
| --- | --- | --- | --- |
| `id` | bigint | PK, tự tăng | Khóa chính |
| `movie_id` | bigint | FK → `movies`; NOT NULL | Phim |
| `auditorium_id` | bigint | FK → `auditoriums`; NOT NULL | Phòng chiếu |
| `start_time` | timestamp | NOT NULL | Giờ bắt đầu (giờ Việt Nam) |
| `end_time` | timestamp | NOT NULL | Giờ kết thúc |
| `format` | varchar(10) | NOT NULL; DEFAULT '2D' | Định dạng 2D/3D |
| `base_price` | numeric(12,2) | NOT NULL | Giá cơ sở (ghế thường) dùng để điền nhanh bảng giá |
| `status` | varchar(30) | NOT NULL; CHECK: SCHEDULED, OPEN_FOR_SALE, CANCELLED, COMPLETED | Trạng thái suất chiếu |
| `created_at` | timestamp | — | Thời điểm tạo |

Ràng buộc/chỉ mục trên nhiều cột: chỉ mục `idx_showtime_auditorium_time` (auditorium_id, start_time, end_time).

#### 3.4.15. Bảng `showtime_prices` – Giá vé theo suất

Giá cuối cùng của từng loại ghế trong một suất (ghế đôi là giá cả cặp).

| Cột | Kiểu dữ liệu | Ràng buộc | Ý nghĩa |
| --- | --- | --- | --- |
| `id` | bigint | PK, tự tăng | Khóa chính |
| `showtime_id` | bigint | FK → `showtimes`; NOT NULL | Suất chiếu |
| `seat_type_id` | integer | FK → `seat_types`; NOT NULL | Loại ghế |
| `price` | numeric(12,2) | NOT NULL | Giá bán |

Ràng buộc/chỉ mục trên nhiều cột: UNIQUE(showtime_id, seat_type_id).

#### 3.4.16. Bảng `homepage_banners` – Banner trang chủ

Banner trượt trên trang chủ khách hàng.

| Cột | Kiểu dữ liệu | Ràng buộc | Ý nghĩa |
| --- | --- | --- | --- |
| `id` | bigint | PK, tự tăng | Khóa chính |
| `movie_id` | bigint | FK → `movies` | Phim liên kết (nếu có) |
| `title` | varchar(80) | NOT NULL | Tiêu đề |
| `subtitle` | varchar(80) | — | Tiêu đề phụ |
| `eyebrow` | varchar(100) | — | Dòng chữ nhỏ phía trên tiêu đề |
| `description` | varchar(180) | — | Mô tả |
| `meta` | varchar(140) | — | Dòng thông tin phụ |
| `badge` | varchar(10) | — | Nhãn nhỏ. Giá trị dùng trong code: P, K, T13, T16, T18 |
| `tone` | varchar(10) | NOT NULL | Tông màu hiển thị. Giá trị dùng trong code: `sand`, `green`, `blue` |
| `image` | varchar(255) | NOT NULL | Ảnh banner |
| `sort_order` | integer | NOT NULL | Thứ tự hiển thị |
| `active` | boolean | NOT NULL | Đang hiển thị |
| `deleted` | boolean | NOT NULL | Đã xóa mềm |
| `version` | bigint | — | Phiên bản (khóa lạc quan). Giá trị dùng trong code: cập nhật/xóa/sắp xếp phải gửi đúng phiên bản, sai → 409 |

Ràng buộc/chỉ mục trên nhiều cột: chỉ mục `idx_home_banner_display` (deleted, active, sort_order).

#### 3.4.17. Bảng `booking_sessions` – Phiên đặt vé

Phiên làm việc của một khách với một suất, từ lúc mở sơ đồ ghế đến khi thanh toán, hủy hoặc hết hạn.

| Cột | Kiểu dữ liệu | Ràng buộc | Ý nghĩa |
| --- | --- | --- | --- |
| `id` | uuid | PK | Khóa chính (UUID) |
| `user_id` | bigint | FK → `users`; NOT NULL | Khách hàng |
| `showtime_id` | bigint | FK → `showtimes`; NOT NULL | Suất chiếu |
| `order_id` | bigint | FK → `orders`; UNIQUE | Đơn hàng sinh ra khi thanh toán (một–một) |
| `started_at` | timestamp | NOT NULL | Thời điểm mở phiên |
| `expires_at` | timestamp | NOT NULL | Hạn phiên |
| `status` | varchar(30) | NOT NULL; CHECK: ACTIVE, CHECKOUT, CANCELLED, EXPIRED | Trạng thái phiên |

Ràng buộc/chỉ mục trên nhiều cột: chỉ mục `idx_booking_session_expiry` (status, expires_at); chỉ mục `idx_booking_session_owner` (showtime_id, user_id, status).

#### 3.4.18. Bảng `seat_holds` – Giữ ghế

Lượt giữ ghế tạm thời trong lúc khách đặt vé.

| Cột | Kiểu dữ liệu | Ràng buộc | Ý nghĩa |
| --- | --- | --- | --- |
| `id` | bigint | PK, tự tăng | Khóa chính |
| `showtime_id` | bigint | FK → `showtimes`; NOT NULL | Suất chiếu |
| `seat_id` | bigint | FK → `seats`; NOT NULL | Ghế được giữ |
| `user_id` | bigint | FK → `users`; NOT NULL | Người giữ |
| `booking_session_id` | uuid | FK → `booking_sessions` | Phiên đặt vé |
| `order_id` | bigint | FK → `orders` | Đơn hàng (khi đã chuyển sang thanh toán) |
| `held_at` | timestamp | NOT NULL | Thời điểm giữ |
| `expires_at` | timestamp | NOT NULL | Hạn giữ |
| `status` | varchar(30) | NOT NULL; CHECK: HOLDING, CONVERTED_TO_TICKET, EXPIRED_RELEASED | Trạng thái lượt giữ |

Ràng buộc/chỉ mục trên nhiều cột: chỉ mục `idx_seat_hold_expiry` (status, expires_at); chỉ mục `idx_seat_hold_lookup` (showtime_id, seat_id, status, expires_at); chỉ mục duy nhất `ux_seat_holds_active_seat` (showtime_id, seat_id) WHERE ((status)::text = 'HOLDING'::text).

#### 3.4.19. Bảng `orders` – Đơn hàng

Đơn mua vé và/hoặc bắp nước, trực tuyến hoặc tại quầy.

| Cột | Kiểu dữ liệu | Ràng buộc | Ý nghĩa |
| --- | --- | --- | --- |
| `id` | bigint | PK, tự tăng | Khóa chính |
| `order_code` | varchar(50) | NOT NULL; UNIQUE | Mã đơn hiển thị cho khách, duy nhất |
| `customer_id` | bigint | FK → `users` | Khách hàng (trống nếu khách mua tại quầy không có tài khoản) |
| `cinema_id` | bigint | FK → `cinemas`; NOT NULL | Rạp bán |
| `order_channel` | varchar(30) | NOT NULL; CHECK: ONLINE_APP, POS_COUNTER | Kênh bán |
| `staff_id` | bigint | FK → `users` | Nhân viên bán (đơn tại quầy) |
| `shift_id` | bigint | FK → `staff_shifts` | Ca làm ghi nhận doanh thu (đơn tại quầy) |
| `promotion_id` | bigint | FK → `promotions` | Voucher đã áp dụng |
| `ticket_subtotal` | numeric(12,2) | NOT NULL | Tổng tiền vé |
| `product_subtotal` | numeric(12,2) | NOT NULL | Tổng tiền bắp nước |
| `discount_amount` | numeric(12,2) | NOT NULL | Số tiền giảm nhờ voucher |
| `points_used` | integer | NOT NULL | Số điểm đã dùng |
| `points_discount_amount` | numeric(12,2) | NOT NULL | Số tiền giảm nhờ điểm |
| `final_amount` | numeric(12,2) | NOT NULL | Số tiền phải trả |
| `payment_status` | varchar(30) | NOT NULL; CHECK: PENDING, PAID, EXPIRED, FAILED, REFUNDED | Trạng thái thanh toán. Giá trị dùng trong code: `FAILED` có trong enum nhưng không được gán; khách hủy đơn chưa thanh toán → `EXPIRED` |
| `expires_at` | timestamp | — | Hạn thanh toán của đơn chờ |
| `demo_payment_token` | uuid | UNIQUE | Mã bí mật dùng trong đường dẫn thanh toán QR mô phỏng |
| `recipient_name` | varchar(100) | — | Tên người nhận vé |
| `recipient_phone` | varchar(20) | — | Số điện thoại người nhận |
| `recipient_email` | varchar(120) | — | Email người nhận |
| `fnb_fulfillment_status` | varchar(30) | NOT NULL; CHECK: NONE, UNCLAIMED, SERVED | Tình trạng giao bắp nước của cả đơn |
| `served_at` | timestamp | — | Thời điểm giao bắp nước |
| `served_by_staff_id` | bigint | FK → `users` | Nhân viên giao bắp nước |
| `created_at` | timestamp | — | Thời điểm tạo |

#### 3.4.20. Bảng `order_products` – Chi tiết bắp nước của đơn

Từng dòng sản phẩm trong đơn.

| Cột | Kiểu dữ liệu | Ràng buộc | Ý nghĩa |
| --- | --- | --- | --- |
| `id` | bigint | PK, tự tăng | Khóa chính |
| `order_id` | bigint | FK → `orders`; NOT NULL | Đơn hàng |
| `product_id` | bigint | FK → `products`; NOT NULL | Sản phẩm |
| `item_name` | varchar(150) | — | Tên sản phẩm tại thời điểm mua |
| `quantity` | integer | NOT NULL | Số lượng |
| `unit_price` | numeric(12,2) | NOT NULL | Đơn giá |
| `total_price` | numeric(12,2) | NOT NULL | Thành tiền |
| `item_status` | varchar(30) | NOT NULL; CHECK: NONE, UNCLAIMED, SERVED | Tình trạng giao |

#### 3.4.21. Bảng `payments` – Thanh toán

Giao dịch thanh toán của đơn.

| Cột | Kiểu dữ liệu | Ràng buộc | Ý nghĩa |
| --- | --- | --- | --- |
| `id` | bigint | PK, tự tăng | Khóa chính |
| `order_id` | bigint | FK → `orders`; NOT NULL | Đơn hàng |
| `payment_method` | varchar(50) | NOT NULL | Phương thức thanh toán. Giá trị dùng trong code: `DEMO_QR` (QR mô phỏng), `CASH_AT_COUNTER` (tiền mặt tại quầy) |
| `amount` | numeric(12,2) | NOT NULL | Số tiền |
| `transaction_ref` | varchar(100) | NOT NULL; UNIQUE | Mã giao dịch, duy nhất. Giá trị dùng trong code: tiền tố `DEMO-`, `POS-`, `POS-QR-`, `RF-` + mã đơn |
| `status` | varchar(30) | NOT NULL | Trạng thái giao dịch. Giá trị dùng trong code: `SUCCESS` (thanh toán), `REFUNDED` (dòng hoàn tiền, số tiền âm) |
| `paid_at` | timestamp | — | Thời điểm thanh toán thành công |
| `gateway_response_json` | jsonb | — | Dữ liệu phản hồi của cổng thanh toán (JSON) |

#### 3.4.22. Bảng `tickets` – Vé

Mỗi ghế đã bán của một suất là một vé.

| Cột | Kiểu dữ liệu | Ràng buộc | Ý nghĩa |
| --- | --- | --- | --- |
| `id` | bigint | PK, tự tăng | Khóa chính |
| `order_id` | bigint | FK → `orders`; NOT NULL | Đơn hàng |
| `showtime_id` | bigint | FK → `showtimes`; NOT NULL | Suất chiếu |
| `seat_id` | bigint | FK → `seats`; NOT NULL | Ghế |
| `ticket_code` | varchar(50) | NOT NULL; UNIQUE | Mã vé, duy nhất. Giá trị dùng trong code: `BB-DEMO-<UUID>` (vé trực tuyến mô phỏng), `BB-TKT-<UUID>` (vé bán tại quầy) |
| `qr_code_hash` | varchar(255) | NOT NULL; UNIQUE | Nội dung băm của mã QR, duy nhất. Giá trị dùng trong code: SHA-256 của mã vé; mã QR trên ảnh vé chứa **mã đơn** |
| `price` | numeric(12,2) | NOT NULL | Giá vé |
| `checkin_status` | varchar(30) | NOT NULL; CHECK: VALID, CHECKED_IN, EXPIRED_SHOWTIME | Trạng thái soát vé. Giá trị dùng trong code: `EXPIRED_SHOWTIME` có trong enum nhưng không được gán; vé quá giờ được nhận biết theo thời gian kết thúc suất |
| `checked_in_at` | timestamp | — | Thời điểm soát vé |
| `checked_in_by_staff_id` | bigint | FK → `users` | Nhân viên soát vé |

Ràng buộc/chỉ mục trên nhiều cột: UNIQUE(showtime_id, seat_id).

#### 3.4.23. Bảng `refunds` – Hoàn tiền

Mỗi đơn được hoàn tối đa một lần.

| Cột | Kiểu dữ liệu | Ràng buộc | Ý nghĩa |
| --- | --- | --- | --- |
| `id` | bigint | PK, tự tăng | Khóa chính |
| `order_id` | bigint | FK → `orders`; NOT NULL; UNIQUE | Đơn được hoàn (duy nhất) |
| `requested_by_id` | bigint | FK → `users` | Người thực hiện |
| `kind` | varchar(30) | NOT NULL | Loại hoàn tiền |
| `refund_percent` | integer | NOT NULL | Phần trăm được hoàn |
| `amount` | numeric(12,2) | NOT NULL | Số tiền hoàn cho khách |
| `fee` | numeric(12,2) | NOT NULL | Phần tiền rạp giữ lại |
| `payment_method` | varchar(50) | NOT NULL | Phương thức hoàn |
| `reason` | varchar(500) | NOT NULL | Lý do |
| `details_json` | jsonb | — | Chi tiết vé/sản phẩm đã hoàn (JSON) |
| `created_at` | timestamp | NOT NULL | Thời điểm hoàn |

#### 3.4.24. Bảng `products` – Sản phẩm

Bắp, nước, đồ ăn vặt, combo và dịch vụ bán kèm.

| Cột | Kiểu dữ liệu | Ràng buộc | Ý nghĩa |
| --- | --- | --- | --- |
| `id` | bigint | PK, tự tăng | Khóa chính |
| `sku` | varchar(50) | NOT NULL; UNIQUE | Mã sản phẩm, duy nhất |
| `name` | varchar(150) | NOT NULL | Tên sản phẩm |
| `category` | varchar(30) | NOT NULL; CHECK: POPCORN, DRINK, SNACK, COMBO, SERVICE | Nhóm sản phẩm |
| `price` | numeric(12,2) | NOT NULL | Đơn giá |
| `is_combo` | boolean | NOT NULL | Có phải combo không |
| `image_url` | varchar(255) | — | Ảnh minh họa |
| `status` | varchar(30) | NOT NULL; CHECK: ACTIVE, OUT_OF_STOCK, DISCONTINUED | Trạng thái kinh doanh |

#### 3.4.25. Bảng `combo_items` – Thành phần combo

Một combo gồm những sản phẩm nào, số lượng bao nhiêu.

| Cột | Kiểu dữ liệu | Ràng buộc | Ý nghĩa |
| --- | --- | --- | --- |
| `combo_product_id` | bigint | PK (ghép); FK → `products` | Sản phẩm combo |
| `child_product_id` | bigint | PK (ghép); FK → `products` | Sản phẩm thành phần |
| `quantity` | integer | NOT NULL | Số lượng thành phần |

#### 3.4.26. Bảng `cinema_inventories` – Tồn kho theo rạp

Số lượng và trạng thái bán của từng sản phẩm tại từng rạp.

| Cột | Kiểu dữ liệu | Ràng buộc | Ý nghĩa |
| --- | --- | --- | --- |
| `id` | bigint | PK, tự tăng | Khóa chính |
| `cinema_id` | bigint | FK → `cinemas`; NOT NULL | Rạp |
| `product_id` | bigint | FK → `products`; NOT NULL | Sản phẩm |
| `stock_quantity` | integer | NOT NULL | Số lượng tồn |
| `sale_status` | varchar(30) | NOT NULL | Trạng thái bán tại rạp |
| `updated_at` | timestamp | — | Thời điểm cập nhật |

Ràng buộc/chỉ mục trên nhiều cột: UNIQUE(cinema_id, product_id).

#### 3.4.27. Bảng `promotions` – Voucher khuyến mãi

Mã giảm giá áp dụng khi thanh toán.

| Cột | Kiểu dữ liệu | Ràng buộc | Ý nghĩa |
| --- | --- | --- | --- |
| `id` | bigint | PK, tự tăng | Khóa chính |
| `promo_code` | varchar(50) | NOT NULL; UNIQUE | Mã voucher, duy nhất |
| `title` | varchar(200) | NOT NULL | Tên chương trình |
| `discount_type` | varchar(30) | NOT NULL | Kiểu giảm. Giá trị dùng trong code: `PERCENTAGE` (giảm %), `FIXED_AMOUNT` (giảm số tiền) |
| `discount_value` | numeric(12,2) | NOT NULL | Giá trị giảm |
| `max_discount_amount` | numeric(12,2) | — | Mức giảm tối đa |
| `usage_limit` | integer | — | Số lượt dùng tối đa |
| `used_count` | integer | NOT NULL | Số lượt đã dùng |
| `start_date` | timestamp | NOT NULL | Bắt đầu hiệu lực |
| `end_date` | timestamp | NOT NULL | Kết thúc hiệu lực |
| `conditions_json` | jsonb | — | Điều kiện áp dụng (JSON). Giá trị dùng trong code: chỉ hỗ trợ khóa `minimumSubtotal` và `cinemaId` |
| `approval_status` | varchar(30) | NOT NULL; CHECK: DRAFT, PENDING_APPROVAL, APPROVED, REJECTED, EXPIRED | Trạng thái phê duyệt |
| `approved_by_manager_id` | bigint | FK → `users` | Người phê duyệt |

#### 3.4.28. Bảng `staff_shifts` – Ca làm

Ca làm của nhân viên tại một rạp, gồm tiền đầu ca/cuối ca và bàn giao.

| Cột | Kiểu dữ liệu | Ràng buộc | Ý nghĩa |
| --- | --- | --- | --- |
| `id` | bigint | PK, tự tăng | Khóa chính |
| `staff_id` | bigint | FK → `users`; NOT NULL | Nhân viên |
| `cinema_id` | bigint | FK → `cinemas`; NOT NULL | Rạp |
| `assigned_by_manager_id` | bigint | FK → `users`; NOT NULL | Quản lý phân ca |
| `shift_start` | timestamp | NOT NULL | Giờ bắt đầu theo lịch |
| `shift_end` | timestamp | NOT NULL | Giờ kết thúc theo lịch |
| `actual_start` | timestamp | — | Giờ thực tế nhận ca |
| `status` | varchar(30) | NOT NULL; CHECK: SCHEDULED, IN_PROGRESS, COMPLETED, ABSENT | Trạng thái ca |
| `opening_cash` | numeric(12,2) | — | Tiền mặt đầu ca |
| `closing_cash` | numeric(12,2) | — | Tiền mặt cuối ca |
| `total_pos_revenue` | numeric(12,2) | — | Doanh thu tại quầy của ca |
| `confirmed_by_id` | bigint | FK → `users` | Người xác nhận nhận ca |
| `closed_by_id` | bigint | FK → `users` | Người chốt ca |
| `closed_at` | timestamp | — | Thời điểm chốt ca |
| `closing_note` | varchar(1000) | — | Ghi chú khi chốt |
| `handed_over_to_shift_id` | bigint | FK → `staff_shifts` | Ca nhận bàn giao |
| `handoff_note` | varchar(1000) | — | Ghi chú bàn giao |

#### 3.4.29. Bảng `staff_incidents` – Sự cố

Sự cố do nhân viên báo và việc bảo trì phòng/ghế.

| Cột | Kiểu dữ liệu | Ràng buộc | Ý nghĩa |
| --- | --- | --- | --- |
| `id` | bigint | PK, tự tăng | Khóa chính |
| `cinema_id` | bigint | FK → `cinemas`; NOT NULL | Rạp |
| `reporter_id` | bigint | FK → `users`; NOT NULL | Người báo |
| `kind` | varchar(30) | NOT NULL; CHECK: SEAT, PAYMENT, COMBO, OPERATIONS, HANDOFF, MAINTENANCE | Loại sự cố |
| `description` | varchar(1000) | NOT NULL | Mô tả |
| `auditorium_id` | bigint | FK → `auditoriums` | Phòng liên quan |
| `showtime_id` | bigint | FK → `showtimes` | Suất liên quan |
| `order_id` | bigint | FK → `orders` | Đơn liên quan |
| `maintenance_status` | varchar(30) | — | Tình trạng bảo trì |
| `maintenance_cost` | numeric(12,2) | — | Chi phí bảo trì |
| `resolution` | varchar(1000) | — | Cách xử lý |
| `resolved_by_id` | bigint | FK → `users` | Người xử lý |
| `resolved_at` | timestamp | — | Thời điểm xử lý |
| `created_at` | timestamp | — | Thời điểm báo |

Ràng buộc/chỉ mục trên nhiều cột: chỉ mục `idx1f6ew24lmp8f2waxas4nue9pr` (cinema_id, resolved_at).

#### 3.4.30. Bảng `approval_requests` – Đề xuất chờ duyệt

Đề xuất của Quản lý gửi Admin: phim hoặc phòng chiếu mới. Quản lý không còn gửi đề xuất suất chiếu hay đổi giờ (tự làm ở mục Lịch chiếu);
Admin vẫn xử lý được các đề xuất suất chiếu cũ còn chờ duyệt.

| Cột | Kiểu dữ liệu | Ràng buộc | Ý nghĩa |
| --- | --- | --- | --- |
| `id` | bigint | PK, tự tăng | Khóa chính |
| `cinema_id` | bigint | FK → `cinemas` | Rạp của người đề xuất |
| `requested_by_id` | bigint | FK → `users`; NOT NULL | Người đề xuất |
| `request_type` | varchar(50) | NOT NULL | Loại đề xuất |
| `target_table` | varchar(50) | NOT NULL | Đối tượng được đề xuất |
| `target_record_id` | bigint | — | Bản ghi đích (ví dụ suất chiếu) |
| `payload_json` | jsonb | — | Nội dung đề xuất (JSON) |
| `status` | varchar(30) | NOT NULL; CHECK: DRAFT, PENDING_APPROVAL, APPROVED, REJECTED, EXPIRED | Trạng thái duyệt |
| `reviewed_by_manager_id` | bigint | FK → `users` | Người duyệt |
| `reviewed_at` | timestamp | — | Thời điểm duyệt |
| `review_note` | text | — | Ghi chú khi duyệt/từ chối |
| `created_at` | timestamp | — | Thời điểm gửi |

#### 3.4.31. Bảng `audit_logs` – Nhật ký thao tác

Ghi lại thao tác quan trọng của nhân sự để tra soát.

| Cột | Kiểu dữ liệu | Ràng buộc | Ý nghĩa |
| --- | --- | --- | --- |
| `id` | bigint | PK, tự tăng | Khóa chính |
| `actor_user_id` | bigint | FK → `users`; NOT NULL | Người thao tác |
| `cinema_id` | bigint | FK → `cinemas` | Rạp liên quan |
| `action` | varchar(50) | NOT NULL | Hành động |
| `entity_name` | varchar(50) | NOT NULL | Loại đối tượng |
| `entity_id` | bigint | NOT NULL | Mã đối tượng |
| `old_value_json` | jsonb | — | Giá trị trước (JSON) |
| `new_value_json` | jsonb | — | Giá trị sau (JSON) |
| `ip_address` | varchar(45) | — | Địa chỉ IP |
| `created_at` | timestamp | — | Thời điểm |

## 3.5. Sơ đồ trạng thái

### 3.5.1. Phiên đặt vé (`booking_sessions.status`)

Phiên đặt vé gom các ghế một khách đang chọn cho một suất chiếu. Phiên có hạn 10 phút và không vượt giờ bắt đầu suất chiếu.

```mermaid
stateDiagram-v2
    [*] --> ACTIVE: Khách mở phiên cho một suất chiếu
    ACTIVE --> ACTIVE: Chọn / đổi / bỏ ghế, hết hạn giữ ghế (ghế được nhả)
    ACTIVE --> CHECKOUT: Tạo đơn chờ thanh toán (checkout)
    ACTIVE --> CANCELLED: Khách hủy phiên
    CHECKOUT --> CANCELLED: Khách hủy đơn chưa thanh toán
    ACTIVE --> EXPIRED: Hết hạn phiên, hoặc suất không còn mở bán
    CHECKOUT --> EXPIRED: Hết hạn giữ ghế mà chưa thanh toán
    CHECKOUT --> [*]: Đơn đã thanh toán (phiên giữ nguyên CHECKOUT)
    CANCELLED --> [*]
    EXPIRED --> [*]
```

Hệ thống không có trạng thái "hoàn tất" riêng cho phiên: phiên của đơn đã thanh toán vẫn ở `CHECKOUT`, còn kết quả mua
được thể hiện ở trạng thái đơn. Chuyển sang `EXPIRED` do `BookingExpiryJob` (15 giây/lần) hoặc do request kế tiếp của khách thực hiện.

### 3.5.2. Lượt giữ ghế (`seat_holds.status`)

```mermaid
stateDiagram-v2
    [*] --> HOLDING: Khách chọn ghế (giữ 5 phút)
    HOLDING --> CONVERTED_TO_TICKET: Đơn được thanh toán, ghế thành vé
    HOLDING --> EXPIRED_RELEASED: Hết hạn, khách bỏ chọn, hủy phiên/đơn, suất bị hủy
    CONVERTED_TO_TICKET --> [*]
    EXPIRED_RELEASED --> [*]
```

Mỗi ghế của một suất chỉ có tối đa một lượt `HOLDING` tại một thời điểm (chỉ mục `ux_seat_holds_active_seat`).

### 3.5.3. Đơn hàng (`orders.payment_status`)

```mermaid
stateDiagram-v2
    [*] --> PENDING: Checkout online / bán tại quầy
    PENDING --> PAID: Xác nhận QR mô phỏng, hoặc nhân viên thu tiền mặt
    PENDING --> EXPIRED: Hết hạn giữ ghế, hoặc khách hủy trước khi trả tiền
    PAID --> REFUNDED: Khách hủy theo chính sách / Quản lý hoàn tiền / suất bị hủy
    EXPIRED --> [*]
    REFUNDED --> [*]
    PAID --> [*]
```

- Đơn bán tại quầy thu tiền mặt được tạo và chuyển sang `PAID` trong cùng một giao dịch.
- Khi đơn sang `EXPIRED`, hệ thống trả lại lượt dùng voucher, tồn kho bắp nước và điểm đã dùng.
- Enum `PaymentStatus` có giá trị `FAILED` nhưng mã nguồn hiện tại không gán giá trị này (thanh toán mô phỏng không có trường hợp thất bại).

Trạng thái giao bắp nước của đơn (`orders.fnb_fulfillment_status`) đi song song: `NONE` (đơn không có combo),
`UNCLAIMED` (đơn có combo, gán khi tạo đơn) → `SERVED` (nhân viên đã giao). Khi hoàn tiền, `UNCLAIMED` trở về `NONE`.

### 3.5.4. Vé (`tickets.checkin_status`)

```mermaid
stateDiagram-v2
    [*] --> VALID: Đơn được thanh toán, mỗi ghế một vé
    VALID --> CHECKED_IN: Nhân viên xác nhận soát vé
    VALID --> [*]: Hoàn tiền (vé bị xóa, ghế được bán lại)
    CHECKED_IN --> [*]: Hết suất chiếu, hoặc Quản lý hoàn tiền / suất bị hủy (vé bị xóa)
```

- Vé hết hiệu lực khi suất chiếu kết thúc. Việc này được kiểm tra theo thời gian lúc soát vé, không lưu thành trạng thái.
  Enum có giá trị `EXPIRED_SHOWTIME` nhưng mã nguồn hiện tại không gán giá trị này.
- Khi hoàn tiền, vé bị xóa khỏi bảng `tickets` để ràng buộc `UNIQUE(showtime_id, seat_id)` cho phép bán lại ghế.
  Thông tin vé cũ được lưu trong `refunds.details_json`.

### 3.5.5. Suất chiếu (`showtimes.status`)

```mermaid
stateDiagram-v2
    [*] --> SCHEDULED: Quản lý tạo suất / Admin tạo suất
    SCHEDULED --> OPEN_FOR_SALE: Mở bán (Admin tạo thì mở bán ngay)
    SCHEDULED --> CANCELLED: Hủy trước giờ kết thúc
    OPEN_FOR_SALE --> CANCELLED: Hủy trước giờ kết thúc (hoàn tiền tự động)
    SCHEDULED --> COMPLETED: Đánh dấu sau giờ kết thúc
    OPEN_FOR_SALE --> COMPLETED: Đánh dấu sau giờ kết thúc
    CANCELLED --> [*]
    COMPLETED --> [*]
```

## 3.6. Biểu đồ tuần tự

### 3.6.1. Đặt vé (chọn ghế và tạo đơn)

```mermaid
sequenceDiagram
    autonumber
    actor K as Khách hàng
    participant UI as Giao diện React
    participant BC as BookingController
    participant CC as CustomerOrderController
    participant BS as BookingService
    participant DB as PostgreSQL

    K->>UI: Chọn suất chiếu
    UI->>BC: POST /api/showtimes/{id}/booking-sessions
    BC->>BS: startSession(showtimeId, email)
    BS->>DB: SELECT auditoriums … FOR UPDATE, rồi showtimes … FOR UPDATE
    BS->>DB: Tìm phiên ACTIVE/CHECKOUT mới nhất của khách cho suất này, chưa có đơn hoặc đơn còn PENDING
    alt Đã có phiên
        BS-->>BC: Trả lại phiên cũ (không đặt lại đồng hồ)
    else Chưa có
        BS->>DB: INSERT booking_sessions (ACTIVE, hạn 10 phút ≤ giờ chiếu)
    end
    BC-->>UI: Phiên + sơ đồ ghế + giá + hạn phiên
    loop Mỗi 15 giây
        UI->>BC: GET /api/booking-sessions/{id}
        BC-->>UI: Trạng thái ghế, hạn phiên, hạn giữ ghế
    end
    K->>UI: Chọn ghế trên sơ đồ, bấm "Xác nhận ghế"
    UI->>BC: PUT /api/booking-sessions/{id}/seats {seatIds}
    BC->>BS: selectSeats(...)
    BS->>DB: Khóa phòng chiếu rồi suất chiếu (FOR UPDATE)
    BS->>DB: Nhả các lượt giữ đã hết hạn
    BS->>BS: Kiểm tra ghế thuộc phòng, trống, có giá, liền nhau, ≥ 2 ghế/hàng khi chọn nhiều hàng
    alt Hợp lệ
        BS->>DB: UPDATE lượt giữ cũ → EXPIRED_RELEASED, INSERT seat_holds (HOLDING, hạn 5 phút)
        BC-->>UI: 200, sơ đồ mới + hạn giữ ghế
    else Ghế không còn trống
        BC-->>UI: 409 "Ghế … không còn trống. Vui lòng chọn lại"
    end
    K->>UI: Chọn combo, voucher, điểm
    UI->>CC: POST /api/customer/booking-sessions/{id}/quote
    CC-->>UI: Tạm tính: vé + combo − voucher − điểm
    K->>UI: Đồng ý điều khoản, bấm "Tạo mã QR thanh toán"
    UI->>BC: POST /api/booking-sessions/{id}/checkout {người nhận, combo, voucher, điểm}
    BC->>BS: checkout(...)
    BS->>DB: Khóa phòng, suất, kiểm tra lại ghế đang giữ, tồn kho, voucher
    BS->>DB: INSERT orders (PENDING, hạn = hạn giữ ghế sớm nhất, demo_payment_token)
    BS->>DB: Trừ tồn kho, tăng lượt dùng voucher, trừ điểm, phiên → CHECKOUT
    BC-->>UI: Đơn chờ thanh toán + mã QR
```

### 3.6.2. Thanh toán QR mô phỏng

```mermaid
sequenceDiagram
    autonumber
    actor K as Khách hàng
    participant UI as Giao diện React (máy tính)
    participant DT as Điện thoại
    participant DP as DemoPaymentController
    participant BS as BookingService
    participant LS as LoyaltyService
    participant CM as CustomerMessages
    participant DB as PostgreSQL
    participant SMTP as Máy chủ SMTP

    UI-->>K: Hiện QR chứa liên kết /pay/demo/{token}
    loop Mỗi 2 giây
        UI->>UI: GET /api/customer/orders/{code} (chờ PAID)
    end
    K->>DT: Quét QR
    DT->>DP: GET /pay/demo/{token} (trang demo-payment.html)
    DT->>DP: GET /api/pay/demo/{token}
    DP->>BS: demoPayment(token)
    BS-->>DT: Mã đơn, số tiền, trạng thái
    K->>DT: Bấm "Xác nhận thanh toán mô phỏng"
    DT->>DP: POST /api/pay/demo/{token} (kèm CSRF, không cần đăng nhập)
    DP->>BS: confirmDemoPayment(token)
    BS->>DB: Khóa phòng chiếu rồi suất chiếu (FOR UPDATE)
    alt Đơn đã PAID
        BS-->>DT: Trả kết quả cũ (không phát thêm vé)
    else Đơn hết hạn / đã hủy
        BS-->>DT: 410 "Đơn đã hết hạn hoặc đã bị hủy"
    else Hợp lệ
        BS->>BS: Kiểm tra lại ghế và giá ghế
        BS->>DB: INSERT payments (DEMO_QR, SUCCESS)
        BS->>DB: INSERT tickets (VALID, mỗi ghế một mã), seat_holds → CONVERTED_TO_TICKET
        BS->>DB: orders → PAID
        BS->>CM: Thông báo "Đã phát vé mô phỏng BB Cinema"
        CM->>DB: INSERT notifications
        CM-->>SMTP: Gửi email kèm ảnh vé PNG (sau khi giao dịch commit, nếu có SMTP)
        BS->>LS: Cộng điểm theo hạng, xét lên hạng
        LS->>DB: INSERT point_histories, UPDATE users, thông báo cộng điểm
        BS-->>DT: Thanh toán thành công
    end
    UI->>UI: Nhận PAID → vẽ lại trang đơn thành vé (QR của đơn)
```

### 3.6.3. Soát vé

```mermaid
sequenceDiagram
    autonumber
    actor NV as Nhân viên
    participant UI as Trang nhân viên (/staff)
    participant SC as StaffOperationsController
    participant SO as StaffOperations
    participant SS as StaffScope
    participant DB as PostgreSQL

    NV->>UI: Quét QR bằng camera / nhập mã đơn hoặc mã vé
    UI->>SC: POST /api/staff/operations/tickets/preview {code, scanDate, demo}
    SC->>SO: scan(email, code, showtimeId = null, scanDate, demo, confirm = false)
    SO->>SS: require(user, "STAFF")
    SS->>DB: Lấy nhân viên và rạp được gán (phải đang hoạt động)
    SO->>DB: Tìm vé theo mã đơn (tất cả vé của đơn) hoặc mã vé
    SO->>SO: Kiểm tra: tồn tại, đúng rạp, đúng ngày, loại vé, suất chưa hủy, đơn chưa hoàn tiền, đã thanh toán, chưa soát, chưa kết thúc, đã tới mốc 45 phút
    SO-->>UI: Kết quả (VALID "Vé hợp lệ. Kiểm tra các ghế rồi xác nhận." / USED / TOO_EARLY / …) + phim, suất, phòng, ghế
    alt Kết quả VALID
        NV->>UI: Bấm xác nhận cho khách vào
        UI->>SC: POST /api/staff/operations/tickets/check-in
        SC->>SO: scan(email, code, showtimeId = null, scanDate, demo, confirm = true)
        SO->>SO: Kiểm tra lại như bước xem trước
        SO->>DB: UPDATE tickets SET checkin_status = CHECKED_IN, checked_in_at, checked_in_by_staff_id
        SO->>DB: INSERT audit_logs (CHECK_IN) cho từng vé
        SO-->>UI: CHECKED_IN "Đã xác nhận cho khách vào rạp"
    else Không hợp lệ
        UI-->>NV: Hiện lý do (ví dụ "Vé đã được kiểm")
    end
```

## 3.7. Danh sách API chính

Quy ước: **Công khai** = không cần đăng nhập; **Đăng nhập** = mọi vai trò đã đăng nhập. Mọi request `POST/PUT/PATCH/DELETE`
đều cần header `X-CSRF-TOKEN` (kể cả API công khai). Tài liệu đầy đủ, có thể gọi thử, ở Swagger UI `/swagger-ui/index.html`.

### 3.7.1. Xác thực và tài khoản

| Phương thức | Đường dẫn | Quyền | Mô tả |
| --- | --- | --- | --- |
| GET | `/api/auth/csrf` | Công khai | Lấy CSRF token |
| POST | `/api/auth/register` | Công khai | Đăng ký tài khoản khách hàng |
| POST | `/api/auth/login` | Công khai | Đăng nhập, tạo phiên |
| POST | `/api/auth/logout` | Công khai (cần CSRF) | Đăng xuất, hủy phiên, trả 204 |
| POST | `/api/auth/password-reset` | Công khai | Gửi OTP quên mật khẩu |
| POST | `/api/auth/password-reset/verify` | Công khai | Xác minh OTP, nhận token đặt lại |
| POST | `/api/auth/password-reset/confirm` | Công khai | Đặt mật khẩu mới |
| GET | `/api/users/me` | Đăng nhập | Thông tin người dùng hiện tại và vai trò |
| GET / PUT | `/api/customer/profile` | CUSTOMER | Xem / sửa hồ sơ |
| PUT | `/api/customer/password` | CUSTOMER | Đổi mật khẩu |
| GET | `/api/customer/notifications` | CUSTOMER | Danh sách thông báo (15/trang) |
| PATCH | `/api/customer/notifications/{id}` | CUSTOMER | Đánh dấu đã đọc |
| GET | `/api/customer/loyalty`, `/api/customer/loyalty/history` | CUSTOMER | Điểm, hạng thành viên và lịch sử điểm |

### 3.7.2. Danh mục công khai

| Phương thức | Đường dẫn | Quyền | Mô tả |
| --- | --- | --- | --- |
| GET | `/api/movies/now-showing`, `/api/movies/coming-soon` | Công khai | Phim đang chiếu / sắp chiếu |
| GET | `/api/movies/list-cinemahomepage` | Công khai | Danh sách rạp cho trang khách hàng |
| GET | `/api/showtimes?cinemaId&movieId` | Công khai | Lịch chiếu của phim tại rạp, nhóm theo ngày và định dạng |
| GET | `/api/showtimes/on-sale-movies?cinemaId` | Công khai | Mã các phim đang có suất mở bán tại rạp |
| GET | `/api/banners` | Công khai | Banner trang chủ |
| GET | `/api/offers/catalog` | Công khai | Combo và dịch vụ đang bán |
| GET | `/api/offers/validate?code&subtotal&cinemaId` | Công khai | Kiểm tra mã giảm giá và số tiền được giảm |
| GET | `/uploads/posters/{filename}` | Công khai | Ảnh poster đã tải lên |

### 3.7.3. Đặt vé, đơn hàng, thanh toán (Khách hàng)

| Phương thức | Đường dẫn | Quyền | Mô tả |
| --- | --- | --- | --- |
| POST | `/api/showtimes/{showtimeId}/booking-sessions` | CUSTOMER | Mở (hoặc dùng lại) phiên đặt vé |
| GET | `/api/showtimes/{showtimeId}/seat-map` | CUSTOMER | Sơ đồ ghế của suất chiếu |
| GET | `/api/booking-sessions/{id}` | CUSTOMER | Trạng thái phiên, ghế, hạn phiên và hạn giữ ghế |
| PUT | `/api/booking-sessions/{id}/seats` | CUSTOMER | Chọn / thay nhóm ghế, giữ 5 phút |
| DELETE | `/api/booking-sessions/{id}/seats` | CUSTOMER | Bỏ chọn, nhả ghế |
| POST | `/api/booking-sessions/{id}/checkout` | CUSTOMER | Tạo đơn chờ thanh toán |
| DELETE | `/api/booking-sessions/{id}` | CUSTOMER | Hủy phiên / đơn chưa thanh toán |
| GET | `/api/customer/cinemas/{cinemaId}/menu` | CUSTOMER | Thực đơn bắp nước của rạp (kèm địa chỉ ảnh từng món) |
| POST | `/api/customer/booking-sessions/{id}/quote` | CUSTOMER | Tạm tính tiền (vé, combo, voucher, điểm) |
| GET | `/api/customer/orders` | CUSTOMER | Danh sách đơn (10/trang) |
| GET | `/api/customer/orders/{code}` | CUSTOMER | Chi tiết đơn, thông tin hoàn tiền dự kiến |
| GET | `/api/customer/orders/{code}/ticket.png` | CUSTOMER | Ảnh vé PNG có mã QR (đơn đã thanh toán) |
| POST | `/api/customer/orders/{code}/email` | CUSTOMER | Gửi lại vé qua email |
| POST | `/api/customer/orders/{code}/cancel` | CUSTOMER | Hủy vé đã thanh toán theo chính sách |
| GET | `/pay/demo/{token}` | Công khai | Trang thanh toán mô phỏng (mở từ QR) |
| GET | `/api/pay/demo/{token}` | Công khai | Thông tin đơn cần thanh toán |
| POST | `/api/pay/demo/{token}` | Công khai | Xác nhận thanh toán mô phỏng |

### 3.7.4. Nhân viên (vai trò STAFF)

Tiền tố `/api/staff/operations` trừ dòng đầu.

| Phương thức | Đường dẫn | Mô tả |
| --- | --- | --- |
| GET | `/api/staff/operations` | Thông tin quầy: rạp, nhân viên, chế độ kiểm vé mô phỏng |
| GET | `/showtimes?date` | Suất chiếu trong ngày của rạp |
| POST | `/tickets/preview`, `/tickets/check-in` | Xem trước / xác nhận soát vé |
| GET | `/orders/{code}` | Tra cứu đơn |
| GET | `/orders/{code}/ticket.png` | Ảnh vé PNG để in tại quầy, cùng mẫu với vé online (đơn đã thanh toán của rạp mình) |
| POST | `/orders/{code}/deliver`, `/orders/{code}/print`, `/orders/{code}/email` | Giao combo, in lại vé, gửi lại vé |
| GET / POST | `/incidents` | Xem / báo sự cố |
| GET | `/handoff?shiftId` | Thông tin bàn giao ca |
| POST | `/shifts/{id}/confirm`, `/shifts/{id}/handoff` | Nhận ca / bàn giao ca |
| GET | `/menu` | Thực đơn bắp nước của rạp |
| POST | `/pos/showtimes/{showtimeId}` | Mở phiên bán vé tại quầy |
| GET / PUT / DELETE | `/pos/{id}`, `/pos/{id}/seats` | Xem phiên, chọn ghế, hủy phiên |
| POST | `/pos/{id}/quote`, `/pos/{id}/cash`, `/pos/{id}/qr` | Tạm tính, thu tiền mặt, tạo QR |
| POST | `/pos/products/quote`, `/pos/products/cash`, `/pos/products/qr` | Bán combo/dịch vụ không kèm vé |
| DELETE | `/pos/products/{code}` | Hủy đơn dịch vụ QR chưa thanh toán |

### 3.7.5. Quản lý rạp (vai trò MANAGER)

Tiền tố `/api/manager/management` trừ khi ghi khác.

| Phương thức | Đường dẫn | Mô tả |
| --- | --- | --- |
| GET | `/overview` | Tổng quan rạp |
| GET / POST | `/employees` | Danh sách / tạo nhân viên |
| PUT, PATCH | `/employees/{id}`, `/employees/{id}/status` | Sửa nhân viên, khóa/mở khóa |
| GET | `/employees/{id}/activity` | Hoạt động của nhân viên |
| GET | `/schedule`, `/schedule/options` | Lịch chiếu 7 ngày kèm cảnh báo, dữ liệu chọn |
| POST | `/showtimes` | Tạo suất chiếu (đã lên lịch) |
| PUT | `/showtimes/{id}` | Sửa / dời suất (đã có vé: chỉ dời giờ trong cùng phòng, cần `reason`) |
| PATCH | `/showtimes/{id}/status` | Mở bán / hủy suất |
| GET | `/checks` | Lượt soát vé |
| GET | `/shifts` | Danh sách ca |
| PUT | `/shifts/{id}` | Dời ca, giao ca cho nhân viên khác (`staffId`), cần `reason` |
| POST | `/shifts/{id}/close`, `/shifts/{id}/absence` | Chốt tiền ca, đánh dấu vắng |
| GET / POST | `/api/manager/operations/shifts` | Danh sách ca / phân ca |
| GET | `/api/manager/operations/staff` | Nhân viên đang hoạt động (để phân ca) |
| GET | `/orders/{code}` | Tra cứu đơn để hoàn tiền |
| POST | `/orders/{code}/refund` | Hoàn tiền 100% |
| GET / PUT | `/inventory`, `/inventory/{id}` | Tồn kho và trạng thái bán sản phẩm |
| GET | `/deliveries?served` | Danh sách giao combo |
| GET / POST | `/rooms` | Danh sách / tạo phòng |
| PUT | `/rooms/{id}/details`, `/rooms/{id}` | Đổi tên phòng, đổi trạng thái phòng |
| GET / PUT | `/rooms/{id}/layout` | Trình thiết kế sơ đồ ghế cho phòng của rạp mình (có kiểm tra phiên bản) |
| POST | `/rooms/{id}/copy-layout` | Nhân bản sơ đồ sang phòng mới của rạp |
| GET | `/rooms/{id}/seats`, `/seats/{id}/impact` | Ghế của phòng, ảnh hưởng khi đổi tình trạng ghế |
| PUT | `/seats/{id}` | Đổi tình trạng ghế |
| GET | `/api/manager/operations/incidents?open` | Sự cố của rạp |
| POST | `/api/manager/operations/incidents/{id}/resolve` | Xử lý sự cố |
| GET / POST / PUT | `/maintenance`, `/maintenance/{id}` | Yêu cầu bảo trì |
| GET | `/report`, `/report/options`, `/report/counter-revenue`, `/report.csv` | Báo cáo, doanh thu quầy, xuất CSV |
| GET | `/audit` | Nhật ký thao tác |
| GET / POST | `/api/manager/catalog-approvals` | Đề xuất phim, phòng chiếu mới |
| GET | `/api/manager/pricing/quote` | Giá gợi ý theo bảng giá |

### 3.7.6. Admin (vai trò ADMIN)

| Phương thức | Đường dẫn | Mô tả |
| --- | --- | --- |
| GET | `/api/admin/overview` | Tổng quan toàn chuỗi |
| GET | `/api/admin/reports/revenue` | Doanh thu, vé, tỷ lệ lấp đầy theo ngày/tuần/tháng, phim, rạp |
| POST | `/api/admin/employees` | Tạo tài khoản nhân sự |
| GET / POST | `/api/admin/genres` | Thể loại |
| PUT / DELETE | `/api/admin/genres/{id}` | Sửa / xóa thể loại |
| GET / POST | `/api/admin/movies` | Danh sách / thêm phim (JSON hoặc multipart kèm poster) |
| GET / PUT | `/api/admin/movies/{id}` | Chi tiết / sửa phim |
| PATCH | `/api/admin/movies/{id}/status` | Đổi trạng thái phim |
| GET / POST | `/api/provinces` | Tỉnh/thành (xem: đăng nhập; thêm: ADMIN) |
| GET / POST | `/api/cinemas` | Rạp (xem: đăng nhập, trừ MANAGER; thêm: ADMIN) |
| GET / PUT | `/api/cinemas/{id}` | Chi tiết / sửa rạp |
| GET / POST | `/api/cinemas/{cinemaId}/auditoriums` | Phòng chiếu của rạp |
| PATCH | `/api/auditoriums/{id}/status` | Trạng thái phòng |
| GET / POST / PUT | `/api/seat-types`, `/api/seat-types/{id}` | Loại ghế và phụ thu |
| POST | `/api/auditoriums/{id}/seats/generate` | Sinh sơ đồ ghế |
| PUT | `/api/auditoriums/{id}/seats` | Tạo sơ đồ ghế |
| GET | `/api/auditoriums/{id}/seat-map` | Xem sơ đồ ghế |
| PATCH | `/api/auditoriums/{id}/seats/{seatId}/status` | Đổi tình trạng ghế |
| GET / PUT | `/api/admin/auditoriums/{id}/layout` | Trình thiết kế sơ đồ ghế (có kiểm tra phiên bản) |
| POST | `/api/admin/auditoriums/{id}/copy-layout` | Sao chép sơ đồ sang phòng mới |
| GET / POST | `/api/admin/showtimes` | Danh sách / tạo suất chiếu (`?proposalId` để duyệt đề xuất suất chiếu cũ còn chờ) |
| GET / PUT | `/api/admin/showtimes/{id}` | Chi tiết / sửa suất chiếu |
| PATCH | `/api/admin/showtimes/{id}/status` | Đổi trạng thái suất chiếu |
| GET | `/api/admin/pricing/quote` | Giá gợi ý theo bảng giá |
| GET / POST | `/api/admin/offers/products` | Sản phẩm bắp nước/combo (JSON hoặc multipart kèm ảnh) |
| PUT | `/api/admin/offers/products/{id}` | Sửa sản phẩm (JSON hoặc multipart kèm ảnh) |
| GET / POST | `/api/admin/offers/vouchers` | Voucher |
| GET / POST | `/api/admin/banners` | Banner (JSON hoặc multipart kèm ảnh) |
| PUT / DELETE | `/api/admin/banners/{id}` | Sửa / xóa banner |
| PUT | `/api/admin/banners/order` | Sắp xếp banner |
| GET | `/api/admin/catalog-approvals` | Danh sách đề xuất nội dung (chờ duyệt xếp trước, kèm lịch sử, tối đa 200) |
| POST | `/api/admin/catalog-approvals/{id}/reject` | Từ chối đề xuất nội dung |

