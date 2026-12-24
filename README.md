# RapNha

Web app riêng tư để xem YouTube cùng bạn bè: đồng bộ video, chat, reaction và video call tối đa 6 người.

Hiện đã có: tạo phòng bằng link YouTube, vào phòng bằng mã vé 6 ký tự, đồng bộ phát/dừng/tua, chat, reaction, hàng đợi video, khoá điều khiển, mời người ra khỏi phòng, video call, vote video tiếp theo, tìm YouTube trong app, tự giảm tiếng phim khi có người nói, chế độ tiết kiệm cho máy yếu, đăng nhập bằng mật khẩu hoặc Google, lịch sử xem, và xem chung video tải từ máy lên.

## Phòng xem hoạt động thế nào

- Server giữ trạng thái chuẩn (video, vị trí, đang phát hay không, thời điểm cập nhật). Client không gửi vị trí của mình, chỉ gửi lệnh như `play`, `pause`, `seek` qua WebSocket `/ws`.
- Mỗi client ước lượng độ lệch đồng hồ với server bằng ping/pong, tự tính vị trí đúng, và chỉ seek khi lệch quá 0,4 giây.
- Quyền chủ phòng đi theo token bí mật lưu trong trình duyệt của người tạo phòng, không theo tên. Mất kết nối thì ghế được giữ 60 giây.
- Video đang xem, vị trí và hàng đợi được lưu vào PostgreSQL (trong vòng 1 giây sau mỗi thay đổi, và 10 giây một lần khi đang phát). Backend khởi động lại trong 60 giây thì phòng phát tiếp, lâu hơn thì dừng ở vị trí đã lưu.
- Ghế, 50 tin chat gần nhất, vote và danh sách người bị mời ra cũng được lưu. Ghế được giữ nếu backend tắt dưới 10 phút, sau đó mỗi người có 60 giây để nối lại. Chat được xoá khi phòng không hoạt động 30 ngày.
- Người bị mời ra bị nhận diện bằng một mã ngẫu nhiên của trình duyệt. Mở tab mới hay đổi tên đều không vào lại được, nhưng cửa sổ ẩn danh hoặc trình duyệt khác thì server không nhận ra. Nếu người đó đã đăng nhập thì account cũng bị chặn khỏi phòng.
- Mỗi người có một vote cho mỗi video trong hàng đợi. Nhiều vote phát trước, bằng nhau thì video thêm trước đứng trước.
- Mỗi IP được tạo 5 phòng liên tiếp rồi 20 giây một phòng, và tra mã 20 lần liên tiếp rồi 2 giây một lần. Quá mức thì nhận HTTP 429.

Code chính nằm ở `backend/src/main/java/com/rapnha/watch/LiveRoom.java` và `frontend/src/app/room/player/player.ts`.

## Video call hoạt động thế nào

- Hình và tiếng đi qua LiveKit, không đi qua backend. Backend chỉ cấp token sống 60 giây cho người đang giữ ghế, và token chỉ vào được đúng phòng đó. API secret không bao giờ xuống trình duyệt.
- Người bị mời ra cũng bị đưa khỏi cuộc gọi. Backend quét 5 giây một lần để đưa ra bất kỳ ai không còn ghế, kể cả khi họ dùng lại token cũ.
- `livekit-client` chỉ được tải khi bấm vào cuộc gọi. Mic và camera luôn tắt cho đến khi người dùng tự bật.
- Webcam gửi 360p, tối đa 20 fps, có simulcast, adaptive stream và dynacast để máy yếu vẫn xem video được.

Code chính nằm ở `backend/src/main/java/com/rapnha/call/CallService.java` và `frontend/src/app/room/call/call.ts`.

### Chế độ "Chỉ xem"

Dành cho người gọi bằng Messenger hoặc app khác: chọn "Chỉ xem" khi mở phòng, hoặc chủ phòng bật/tắt trong phần cài đặt cạnh nút mic. Khi đó app không tải thư viện LiveKit, không xin token và không mở kết nối cuộc gọi nào; phim vẫn đồng bộ, chat và reaction vẫn dùng được. Đang gọi mà bật "Chỉ xem" thì mọi người rời cuộc gọi ngay.

## Đổi clip và clip không phát được

- Trong tab Hàng đợi, dán link rồi bấm "Phát ngay" hoặc "Thêm". Nhận link `watch`, `youtu.be`, Shorts, live; link kèm playlist thì lấy đúng clip đó, link kèm thời điểm (`t=90`, `t=1m30s`) thì phát từ đó.
- YouTube không cho phát (tắt nhúng, đã xoá, riêng tư, giới hạn tuổi, chặn theo nước) thì app báo rõ, kèm nút "Chọn clip khác" và "Mở trên YouTube". Chỉ một người bị chặn thì người kia vẫn xem tiếp và được báo là ai không xem được. Cả phòng đều bị chặn thì sau vài giây tự sang clip tiếp theo trong hàng đợi.

## Tìm YouTube trong app

Trình duyệt gọi backend, backend gọi YouTube Data API v3, nên API key không bao giờ xuống trình duyệt. Chỉ người đang ngồi trong phòng mới tìm được, và kết quả được cache 1 giờ vì quota mặc định chỉ có 100 lượt tìm mỗi ngày. Dữ liệu của API chỉ nằm trong bộ nhớ, không ghi vào database.

Để bật: tạo key ở Google Cloud Console (bật "YouTube Data API v3"), điền `YOUTUBE_API_KEY` trong `.env` rồi chạy lại backend. Không có key thì phần tìm tự ẩn.

## Chế độ riêng tư: hai tài khoản có mật khẩu

Bật bằng `PRIVATE_MODE=true` trong `.env`. Khi đó không có khách, không có đăng ký, không có Google. Mọi API, WebSocket, cuộc gọi và file video đều cần đăng nhập.

- **Đúng hai tài khoản.** Database chỉ có hai chỗ, tài khoản thứ ba bị từ chối. Mật khẩu được lưu dưới dạng hash bcrypt.
- **Mỗi tài khoản một người dùng.** Đăng nhập lần thứ hai bị từ chối khi tài khoản đang được dùng. Tải lại trang hoặc rớt mạng ngắn thì vẫn còn phiên. Phiên kết thúc khi đăng xuất, hoặc khoảng 2 phút sau khi đóng trang. Nếu chưa ai vào thay, trình duyệt cũ mở lại vẫn còn đăng nhập (tối đa 30 ngày).
- **Chống dò mật khẩu.** Sai 5 lần với một tài khoản, hoặc 10 lần từ một IP, thì phải chờ 5 giây, rồi 10, 20 giây… tối đa 5 phút với tài khoản và 15 phút với IP. Không khoá vĩnh viễn, để người khác không cố tình khoá được tài khoản của bạn. Sai tên hay sai mật khẩu đều nhận cùng một câu báo lỗi.
- **Mật khẩu.** Trên máy cá nhân, mật khẩu yếu chỉ bị cảnh báo trong log. Ở production thì cần ít nhất 12 ký tự, không chứa tên đăng nhập và không nằm trong danh sách hay gặp. Muốn bỏ yêu cầu này phải bật `ALLOW_WEAK_PASSWORDS` và điền `ALLOWED_IPS`, nếu không app từ chối chạy.

Trên máy cá nhân, điền `LOCAL_ACCOUNT_1_NAME`, `LOCAL_ACCOUNT_1_PASSWORD` (và số 2) trong `.env`. Backend tạo tài khoản còn thiếu khi khởi động, không ghi đè mật khẩu đã đổi.

Đổi mật khẩu: bấm "Đổi mật khẩu" ở trang chủ, hoặc dùng lệnh quản trị. Lệnh hỏi mật khẩu và không hiện chữ khi gõ:

```powershell
cd backend
.\mvnw.cmd package -DskipTests
java -jar target/backend-0.0.1-SNAPSHOT.jar account set <tên>
java -jar target/backend-0.0.1-SNAPSHOT.jar account end-session <tên>
java -jar target/backend-0.0.1-SNAPSHOT.jar account list
```

`end-session` kết thúc phiên đang dùng, dùng khi máy kia bị mất hoặc bị treo. Lệnh cuối cùng là `account delete <tên>`, xoá luôn lịch sử xem của tài khoản đó.

## Đăng nhập Google và lịch sử

Phần này dùng khi chế độ riêng tư tắt. Đăng nhập là tuỳ chọn, khách vẫn vào phòng bằng tên như thường. Người đã đăng nhập có thêm trang "Phim đã xem", và là chủ của phòng mình tạo trên mọi trình duyệt.

1. Spring Security OAuth2 Client chuyển người dùng sang Google và nhận kết quả ở `/login/oauth2/code/google`. Session chỉ tồn tại trong bước này.
2. Backend tạo refresh token, gửi trong cookie `HttpOnly`, `SameSite=Strict` và chỉ lưu hash vào database. Mỗi refresh token dùng một lần rồi đổi token mới. Token cũ bị dùng lại sau 10 giây thì cả lần đăng nhập đó bị huỷ.
3. Trình duyệt đổi refresh token lấy access token (JWT, 10 phút), chỉ giữ trong bộ nhớ và gửi qua header `Authorization`.

Các API dùng cookie (`/api/auth/...`) cần CSRF token. Các API khác không đọc cookie nên không cần.

App chỉ lưu mã người dùng Google, tên và link ảnh đại diện, không xin email. Lịch sử chỉ lưu video id; tên video được hỏi lại YouTube khi mở trang và cần `YOUTUBE_API_KEY`.

Để bật:

1. Vào Google Cloud Console, mở Google Auth Platform, điền tên app và chọn Audience là External. Khi app còn ở chế độ Testing, thêm email của từng người bạn vào Test users.
2. Tạo Client loại Web application với Authorized redirect URI `http://localhost:4200/login/oauth2/code/google`.
3. Điền `GOOGLE_CLIENT_ID` và `GOOGLE_CLIENT_SECRET` trong `.env` rồi chạy lại backend. Mở app bằng `http://localhost:4200`, không dùng `127.0.0.1`, vì cookie đi theo tên miền.

Code chính nằm ở `backend/src/main/java/com/rapnha/account/` và `frontend/src/app/account/`.

## Video tải lên

Vào tab Hàng đợi, bấm "Tải video từ máy lên". Khi convert xong thì thêm vào hàng đợi, và video được đồng bộ như video YouTube.

1. Trình duyệt khai tên và dung lượng trước. Backend kiểm tra giới hạn rồi mới nhận file, và ghi thẳng xuống ổ đĩa.
2. Bảng `uploaded_video` trong PostgreSQL cũng là hàng đợi convert. Mỗi lúc chỉ convert một video; có thể huỷ hoặc thử lại. Backend tắt giữa chừng thì lần sau convert lại từ đầu.
3. `ffprobe` đọc nội dung thật của file, không tin đuôi file. Sau đó `ffmpeg` tạo HLS với các mức 360p, 720p, 1080p, 2160p, và không bao giờ phóng to.
4. FFmpeg chạy trong container không có mạng, giới hạn CPU và bộ nhớ, và chỉ thấy đúng file đang xử lý. File được đặt tên bằng id ngẫu nhiên.
5. Trình duyệt phát bằng hls.js, chỉ tải khi cần. Trình duyệt không có MediaSource thì dùng HLS có sẵn.

Chỉ người đang ngồi trong phòng tải được playlist và các đoạn video. Rời phòng hoặc bị mời ra thì link hết hiệu lực ngay.

### Đổi chỗ để video và giới hạn dung lượng

Mặc định video nằm trong thư mục `data/` của repo (không được commit), tối đa 2 GB mỗi file. **Video 4K dài chiếm rất nhiều chỗ**, nên hãy chuyển sang ổ đĩa rộng. Sửa các dòng này trong `.env`, rồi chạy lại backend:

```properties
UPLOAD_DIR=D:/RapNhaData
UPLOAD_MAX_FILE_SIZE=20GB
UPLOAD_MAX_TOTAL_SIZE=100GB
UPLOAD_MIN_FREE_SPACE=4GB
```

- `UPLOAD_DIR`: dùng dấu `/`, không dùng `\`. Thư mục được tạo tự động. File đang tải lên và đang convert cũng nằm ở đây, không qua thư mục tạm của Windows.
- `UPLOAD_MAX_FILE_SIZE`: giới hạn của một file.
- `UPLOAD_MAX_TOTAL_SIZE`: giới hạn của tất cả video cộng lại. Trong lúc convert, file gốc và bản convert cùng chiếm chỗ.
- `UPLOAD_MIN_FREE_SPACE`: phần luôn chừa lại trên ổ đĩa. App từ chối file mới, hoặc dừng convert, nếu còn ít hơn mức này.
- Viết số liền với đơn vị (`20GB`, `500MB`), không có dấu cách.

Đổi `UPLOAD_DIR` không tự chuyển video cũ. Muốn giữ chúng thì tắt backend, rồi chép cả hai thư mục con `videos` và `work` sang chỗ mới.

Bản convert lỗi được xoá sau 1 ngày, còn video đã convert xong được giữ đến khi người tải lên hoặc chủ phòng xoá.

Muốn chuyển sang S3 thì viết thêm một class cho interface `VideoStorage`. Code chính nằm ở `backend/src/main/java/com/rapnha/upload/` và `frontend/src/app/room/uploads/`.

Phần đồng bộ trong `player.ts` chỉ làm việc với interface `VideoPlayer`; `youtube-player.ts` và `hls-player.ts` là hai bản cài đặt.

## Tuỳ chọn xem của từng người

Hai tuỳ chọn này nằm trong nút cài đặt cạnh nút camera, chỉ áp dụng cho máy của người bật:

- **Nhỏ tiếng phim khi có người nói:** dùng danh sách người đang nói của LiveKit và API âm lượng của player. Tiếng giảm trong 0,25 giây, giữ thêm 1,2 giây sau câu nói rồi tăng lại từ từ. Trên iPhone, YouTube không cho web chỉnh âm lượng nên tính năng này không có tác dụng.
- **Tiết kiệm cho máy yếu:** không nhận webcam của người khác, gửi webcam 180p, tắt hiệu ứng. App chỉ gợi ý khi máy có vẻ yếu, không bao giờ tự bật.

## Công nghệ

- `backend/`: Spring Boot 4, Java 21, Flyway, PostgreSQL
- `frontend/`: Angular 22 (standalone components, signals)
- `docker-compose.yml`: PostgreSQL và LiveKit dev server
- FFmpeg chạy bằng image `mwader/static-ffmpeg`, được tải tự động ở lần convert đầu tiên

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

## Đưa lên AWS

Một server nhỏ (EC2 t4g.small, 2 GB RAM, Singapore) chỉ bật khi xem, đứng sau một proxy HTTPS đã có sẵn trong cùng VPC. Trình duyệt vào `https://zenzy.dpdns.org/movie/private/duck/watch/`; proxy chuyển phần này tới IP nội bộ của RapNha qua HTTP. Riêng hình và tiếng cuộc gọi đi thẳng tới IP công khai của RapNha, qua 7882/udp, hoặc 7881/tcp khi mạng chặn UDP.

- `docker-compose.prod.yml`: Caddy, backend, PostgreSQL, LiveKit, có giới hạn RAM và health check
- `infra/server`: script `rapnha` trên server (khởi động, tự tắt, sao lưu, cập nhật)
- `infra/outer-proxy`: phần cần thêm vào proxy bên ngoài, cho Caddy và nginx
- `infra/aws`: template CloudFormation và các script PowerShell

Server tự tắt sau 30 phút không có ai trong phòng, hoặc sau 12 giờ; trang web báo trước 5 phút. Tắt là dừng chứ không xoá, dữ liệu còn trên đĩa. Khi tắt vẫn phải trả tiền ổ đĩa 20 GB.

### Cài lần đầu

1. Merge code vào nhánh `main` và chờ GitHub Actions xong. Image nằm ở GitHub Packages; mở từng package (`rapnha/web`, `rapnha/backend`), vào Package settings, đổi sang Public để server tải được. Trong image không có mật khẩu nào.
2. Cài AWS CLI và đăng nhập bằng tài khoản của bạn.
3. Chép `infra/aws/parameters.example.json` thành `parameters.local.json` rồi điền. File này không được đưa lên git. `PrivateIp` là một IP còn trống trong subnet của proxy; `Version` là mã commit đầy đủ trên `main`.
4. Tạo server. Script nói rõ sẽ tạo gì và chờ bạn gõ đồng ý:

   ```powershell
   .\infra\aws\deploy.ps1
   ```

5. Trên proxy, chép `infra/outer-proxy/rapnha.caddy` cạnh Caddyfile, thêm dòng `import` mà script vừa in ra vào trước khối `handle` cuối cùng, rồi chạy `caddy validate` và reload. Đọc chú thích đầu file: khối `header` chung của site có thể phải bỏ qua đường dẫn này thì mic mới dùng được.
6. Trong AWS Billing > Cost allocation tags, bật tag `app`. Budget 5 USD chỉ tính những thứ có tag `app=rapnha`, nên chưa bật thì không có email cảnh báo.
7. Tạo hai tài khoản. Vào EC2 console, chọn server > Connect > Session Manager (chạy ngay trong trình duyệt), rồi:

   ```bash
   sudo rapnha account set <tên>
   ```

   Mật khẩu được hỏi trên màn hình và không hiện ra. Mật khẩu ngắn chỉ được nhận khi `AllowWeakPasswords` là `true`. Đừng đặt mật khẩu qua SSM Run Command, vì AWS lưu lại lịch sử lệnh.
8. Muốn có tìm kiếm YouTube thì tạo SSM parameter `/rapnha/youtube-api-key` loại SecureString trong AWS console, rồi tắt bật lại server.

### Vận hành

| Việc | Lệnh |
| --- | --- |
| Bật, chờ trang trả lời, in link | `.\infra\aws\start.ps1` |
| Tắt ngay | `.\infra\aws\stop.ps1` |
| Xem trạng thái và RAM | `.\infra\aws\status.ps1` |
| Xem IP hiện tại, đổi IP được vào | `.\infra\aws\allow-ips.ps1 <ip1> <ip2>` |
| Lên phiên bản mới nhất trên `main` | `.\infra\aws\update.ps1` |

- Đổi IP thì phải sửa cả dòng `import` trên proxy. IP của wifi nhà có thể tự đổi; 4G thường dùng chung IP và đổi liên tục nên không hợp với cách chặn này.
- Bản mới không chạy được thì server tự quay lại bản cũ.

Các lệnh dưới đây chạy trên server, qua Session Manager:

- Tài khoản bị báo đang dùng ở nơi khác: `sudo rapnha account end-session <tên>`
- Xem, đổi, xoá tài khoản: `sudo rapnha account list`, `set <tên>`, `delete <tên>`
- Sao lưu tự chạy mỗi đêm, hoặc ở lần bật kế tiếp nếu lúc đó server tắt; giữ 14 bản. Sao lưu ngay: `sudo rapnha backup`
- Khôi phục: `sudo rapnha backups` để xem tên file, rồi `sudo rapnha restore <file>`. Server sao lưu bản hiện tại trước khi khôi phục.
- Xem log: `sudo rapnha logs backend`

Bản sao lưu nằm trên cùng ổ đĩa với database: nó cứu được khi xoá nhầm hoặc cập nhật hỏng, không cứu được khi mất ổ đĩa.

### Gỡ bỏ hoàn toàn

Lệnh này xoá server, ổ đĩa và mọi bản sao lưu, không lấy lại được:

```powershell
aws cloudformation delete-stack --stack-name rapnha --region ap-southeast-1
```

Sau đó bỏ dòng `import` trên proxy, và xoá parameter `/rapnha/youtube-api-key` nếu đã tạo.

## Dừng

`Ctrl+C` ở backend và frontend, rồi chạy lệnh sau ở thư mục gốc. Data trong PostgreSQL được giữ lại.

```powershell
docker compose down
```
