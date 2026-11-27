# upload-service

Cấp chữ ký để **trình duyệt upload thẳng lên Cloudinary**, xác nhận file thật, gắn file vào bản ghi nghiệp vụ và cấp link tải có hạn. File không đi qua service này, không nằm trên VPS hay trong DB. DB chỉ giữ metadata (bảng `files`).

Loại file (khai trong `application.yml`, client chỉ gửi tên):

| purpose | Role | Định dạng | Tối đa | Thư mục Cloudinary |
|---|---|---|---|---|
| `CONTENT_DRAFT` | koc | mp4 | 100 MB (`UPLOAD_DRAFT_MAX_BYTES`) | `<prefix>/drafts/<fileId>` |
| `BUSINESS_CERTIFICATE` | business | jpg, png, pdf | 5 MB | `<prefix>/certificates/<fileId>` |

**Hướng dẫn tích hợp chi tiết (request/response mẫu, code FE, API nội bộ, mã lỗi): [docs/USAGE.md](docs/USAGE.md).**

Mọi file ở delivery type **authenticated**: cả bản gốc lẫn bản biến đổi (đổi cỡ, nén…) đều cần chữ ký, không ai tự tạo biến đổi qua URL được. Service chỉ cấp link tải ký có `expires_at`. Kiểu `private` không dùng nữa vì Cloudinary để bản biến đổi của nó public (kiểm trên dev: `.../image/private/w_100/<public_id>.jpg` trả 200 không cần chữ ký). File `private` cũ vẫn tra / cấp link / xoá được theo cột `delivery_type`.

## Luồng

```
1. FE → POST /api/v1/uploads {purpose, filename, size, contentType, campaignId?, taskId?}   (JWT)
        ← {fileId, uploadUrl, params, resourceType, maxBytes, expiresAt}
2. FE → POST multipart lên uploadUrl: mọi cặp trong params + file
        (file > 20 MB: chia chunk >= 5 MB, header X-Unique-Upload-Id + Content-Range, mọi chunk gửi cùng params)
3. FE → POST /api/v1/uploads/{fileId}/complete
        → service hỏi Admin API Cloudinary dung lượng / định dạng thật → READY, hoặc xoá + REJECTED (400 UPL_003)
4. FE → API nghiệp vụ {…, fileId}  →  service đó gọi POST /api/v1/internal/files/{fileId}/attach
        (kiểm đúng chủ, đúng purpose, đúng campaign / task) → ATTACHED
5. Xem: service nghiệp vụ kiểm quyền → GET /api/v1/internal/files/{fileId}/url?ttl=300 → link có hạn
6. Xoá: DELETE /api/v1/internal/files/{fileId}
```

Sau F5, FE gọi `GET /api/v1/uploads?purpose=&campaignId=&taskId=` để lấy file đã tải lên mà chưa nộp.

## API

| Method | Path | Ai gọi |
|---|---|---|
| POST | `/api/v1/uploads` | KOC, BUSINESS |
| POST | `/api/v1/uploads/{fileId}/complete` | chủ file |
| GET | `/api/v1/uploads/{fileId}` | chủ file |
| GET | `/api/v1/uploads?purpose=&campaignId=&taskId=` | chủ file |
| POST | `/api/v1/internal/files/{fileId}/attach` | content / business (`X-Internal-Secret`, `X-Caller`) |
| GET | `/api/v1/internal/files/{fileId}` | nội bộ |
| GET | `/api/v1/internal/files/{fileId}/url?ttl=&attachment=` | nội bộ |
| DELETE | `/api/v1/internal/files/{fileId}` | nội bộ |

Mã lỗi: `UPL_001` 404, `UPL_002` 409 (chưa tải xong / hết hạn / sai trạng thái), `UPL_003` 400 (file thật sai), `REQ_003` 400 (khai sai lúc xin chữ ký), `UPL_004` 429 (quota), `UPL_005` 503 (Cloudinary chưa cấu hình / lỗi / cầu dao), `AUTH_001` 403.

## Chống spam

- Role theo purpose; `CONTENT_DRAFT` bắt buộc `campaignId`.
- Mỗi người: 10 lần xin chữ ký / phút, 50 / ngày; dung lượng khai báo / ngày theo purpose (2 GB video, 50 MB giấy tờ).
- Mỗi ngữ cảnh (purpose + campaign + task) chỉ 1 file chưa gắn: xin file mới thì file cũ hết hạn. Trần chung 10 file chưa gắn.
- Chữ ký khoá `public_id` + `overwrite=false` + `allowed_formats`: một chữ ký chỉ ra đúng một file.
- Bước complete kiểm số thật; sai thì xoá ngay. Bị từ chối 5 lần / 24 giờ thì khoá xin chữ ký.
- Job dọn (15 phút): PENDING quá hạn, READY chưa gắn quá 24 giờ → EXPIRED; xoá object của mọi file REJECTED / EXPIRED / DELETED.
- Cầu dao (1 giờ): đọc `GET /usage` của Cloudinary, cảnh báo từ 80 %, ngừng cấp chữ ký từ 95 %.

Giới hạn còn lại: Cloudinary không cho đặt dung lượng tối đa trong chữ ký upload, nên một file quá lớn (tới giới hạn gói) vẫn lên được trước khi bước complete xoá.

## Chạy local

```bash
cp .env.example .env   # điền CLOUDINARY_* và DB
./gradlew :apps:bootRun
./gradlew test
```

Swagger: `http://localhost:8091/swagger-ui.html`.

## Cloudinary cần bật

- Settings → Security → **Strict transformations** (nên bật thêm): chặn tạo biến đổi tự do trên mọi file của tài khoản. Không bắt buộc vì file mới ở kiểu `authenticated`.
- Gói Free giới hạn video 100 MB / file, image / raw 10 MB, Admin API 500 request / giờ (bước complete và job usage dùng Admin API).
