# RapNha

Web app riêng tư để xem YouTube cùng bạn bè: đồng bộ video, chat, reaction và video call tối đa 6 người.

Hiện đã có: tạo phòng bằng link YouTube, vào phòng bằng mã vé 6 ký tự, đồng bộ phát/dừng/tua, chat, reaction, hàng đợi video, khoá điều khiển, mời người ra khỏi phòng và video call.

## Phòng xem hoạt động thế nào

- Server giữ trạng thái chuẩn (video, vị trí, đang phát hay không, thời điểm cập nhật). Client không gửi vị trí của mình, chỉ gửi lệnh như `play`, `pause`, `seek` qua WebSocket `/ws`.
- Mỗi client ước lượng độ lệch đồng hồ với server bằng ping/pong, tự tính vị trí đúng, và chỉ seek khi lệch quá 0,4 giây.
- Quyền chủ phòng đi theo token bí mật lưu trong trình duyệt của người tạo phòng, không theo tên. Mất kết nối thì ghế được giữ 60 giây.
- Video đang xem, vị trí và hàng đợi được lưu vào PostgreSQL (trong vòng 1 giây sau mỗi thay đổi, và 10 giây một lần khi đang phát). Backend khởi động lại trong 60 giây thì phòng phát tiếp, lâu hơn thì dừng ở vị trí đã lưu.
- Ghế, chat và danh sách người bị mời ra chỉ nằm trong bộ nhớ của backend, nên mất khi khởi động lại.
- Mỗi IP được tạo 5 phòng liên tiếp rồi 20 giây một phòng, và tra mã 20 lần liên tiếp rồi 2 giây một lần. Quá mức thì nhận HTTP 429.

Code chính nằm ở `backend/src/main/java/com/rapnha/watch/LiveRoom.java` và `frontend/src/app/room/player/player.ts`.

## Video call hoạt động thế nào

- Hình và tiếng đi qua LiveKit, không đi qua backend. Backend chỉ cấp token sống 60 giây cho người đang giữ ghế, và token chỉ vào được đúng phòng đó. API secret không bao giờ xuống trình duyệt.
- Người bị mời ra cũng bị đưa khỏi cuộc gọi. Backend quét 5 giây một lần để đưa ra bất kỳ ai không còn ghế, kể cả khi họ dùng lại token cũ.
- `livekit-client` chỉ được tải khi bấm vào cuộc gọi. Mic và camera luôn tắt cho đến khi người dùng tự bật.
- Webcam gửi 360p, tối đa 20 fps, có simulcast, adaptive stream và dynacast để máy yếu vẫn xem video được.

Code chính nằm ở `backend/src/main/java/com/rapnha/call/CallService.java` và `frontend/src/app/room/call/call.ts`.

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

Mở <http://localhost:4200>. Đầu trang phải hiện "Máy chủ và database đang chạy".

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
