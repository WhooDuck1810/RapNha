# RapNha

Web app riêng tư để xem YouTube cùng bạn bè: đồng bộ video, chat, reaction và video call tối đa 6 người.

Hiện đã có: tạo phòng bằng link YouTube, vào phòng bằng mã vé 6 ký tự, đồng bộ phát/dừng/tua, chat, reaction, hàng đợi video, khoá điều khiển và mời người ra khỏi phòng. Video call chưa làm.

## Phòng xem hoạt động thế nào

- Server giữ trạng thái chuẩn (video, vị trí, đang phát hay không, thời điểm cập nhật). Client không gửi vị trí của mình, chỉ gửi lệnh như `play`, `pause`, `seek` qua WebSocket `/ws`.
- Mỗi client ước lượng độ lệch đồng hồ với server bằng ping/pong, tự tính vị trí đúng, và chỉ seek khi lệch quá 0,4 giây.
- Quyền chủ phòng đi theo token bí mật lưu trong trình duyệt của người tạo phòng, không theo tên. Mất kết nối thì ghế được giữ 60 giây.
- Trạng thái đang xem, ghế và chat chỉ nằm trong bộ nhớ của backend. Khởi động lại backend thì phòng vẫn còn nhưng quay về video đầu tiên ở giây 0.

Code chính nằm ở `backend/src/main/java/com/rapnha/watch/LiveRoom.java` và `frontend/src/app/room/player/player.ts`.

## Công nghệ

- `backend/`: Spring Boot 4, Java 21, Flyway, PostgreSQL
- `frontend/`: Angular 22 (standalone components, signals)
- `docker-compose.yml`: PostgreSQL và LiveKit dev server

## Cần cài trước

- JDK 21 trở lên
- Node.js `^22.22.3`, `^24.15.0` hoặc `>=26`
- Docker Desktop (đang mở)

Không cần cài Maven hay Angular CLI, repo đã có `mvnw` và CLI nằm trong `node_modules`.

## Chạy trên máy

Các lệnh dưới đây dùng PowerShell, bắt đầu từ thư mục gốc của repo.

**1. Tạo file `.env`**

```powershell
Copy-Item .env.example .env
```

Nếu port 8080 đã có chương trình khác dùng, sửa `BACKEND_PORT` trong `.env`, ví dụ `8081`. Backend và dev proxy đều đọc giá trị này.

**2. Chạy PostgreSQL và LiveKit**

```powershell
docker compose up -d --wait
```

**3. Chạy backend** (terminal thứ hai)

```powershell
cd backend
.\mvnw.cmd spring-boot:run
```

**4. Chạy frontend** (terminal thứ ba)

```powershell
cd frontend
npm install
npm start
```

Mở <http://localhost:4200>. Cuối trang phải hiện "Máy chủ và database đang chạy".

## Port

Tất cả chỉ mở trên `127.0.0.1` hoặc `localhost`.

| Dịch vụ | Port |
| --- | --- |
| Frontend | 4200 |
| Backend | 8080 (`BACKEND_PORT`) |
| PostgreSQL | 5433 (`DB_PORT`) |
| LiveKit | 7880, 7881, 7882/udp |

PostgreSQL dùng 5433 để không đụng bản cài sẵn trên máy ở 5432.

## Test và build

Integration test của backend tự mở một PostgreSQL riêng bằng Testcontainers, nên cần Docker đang chạy.

```powershell
cd backend
.\mvnw.cmd verify
```

```powershell
cd frontend
npm test -- --watch=false
npm run build
```

## Dừng

`Ctrl+C` ở backend và frontend, rồi chạy lệnh sau ở thư mục gốc. Data trong PostgreSQL được giữ lại.

```powershell
docker compose down
```
