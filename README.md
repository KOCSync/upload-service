# upload-service

Cấp chữ ký để **trình duyệt upload thẳng lên Cloudinary**, xác nhận file thật, gắn file vào bản ghi nghiệp vụ và cấp link tải có hạn. File không đi qua service này, không nằm trên VPS hay trong DB. DB chỉ giữ metadata (bảng `files`).

Loại file (khai trong `application.yml`, client chỉ gửi tên):

| purpose | Role | Định dạng | Tối đa | Thư mục Cloudinary |
|---|---|---|---|---|
| `CONTENT_DRAFT` | koc | mp4 | 100 MB (`UPLOAD_DRAFT_MAX_BYTES`) | `<prefix>/drafts/<fileId>` |
| `TASK_SUBMISSION` | koc | jpg, png, jpeg | 10 MB | `<prefix>/task-submissions/<fileId>` |
| `BUSINESS_CERTIFICATE` | business | jpg, png, pdf | 5 MB | `<prefix>/certificates/<fileId>` |

Mọi file ở delivery type **private**: không có link public, chỉ tải được qua link ký có `expires_at`.

## Luồng

```
1. FE → POST /api/v1/uploads {purpose, filename, size, contentType, campaignId?, taskId?}   (JWT)
        ← {fileId, uploadUrl, params, resourceType, maxBytes, expiresAt}
2. FE → POST multipart lên uploadUrl: mọi cặp trong params + file
        (file > 20 MB: chia chunk >= 5 MB, header X-Unique-Upload-Id + Content-Range, mọi chunk gửi cùng params)
3. FE → POST /api/v1/uploads/{fileId}/complete
        → service hỏi Admin API Cloudinary dung lượng / định dạng thật (sai → xoá + REJECTED, 400 UPL_003)
        → đọc 512 byte đầu file qua link ký + header Range (không tải cả video) và kiểm chữ ký file (magic bytes):
          nội dung thật phải thuộc whitelist purpose, khớp đuôi file, khớp định dạng Cloudinary và Content-Type
          khai báo (nếu có, trừ application/octet-stream). Sai → xoá + REJECTED (415 UPL_006); file rỗng → 422 UPL_007
        → READY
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

Mã lỗi: `UPL_001` 404, `UPL_002` 409 (chưa tải xong / hết hạn / sai trạng thái), `UPL_003` 400 (file thật sai dung lượng / định dạng Cloudinary), `UPL_004` 429 (quota), `UPL_005` 503 (Cloudinary chưa cấu hình / lỗi / cầu dao, kể cả không đọc được đầu file — file vẫn PENDING, gọi complete lại), `UPL_006` 415 (nội dung thật không khớp đuôi / loại khai báo / whitelist, vd file exe đổi đuôi .mp4), `UPL_007` 422 (file rỗng), `AUTH_001` 403.

Chữ ký nhận ra: jpg `FF D8 FF`, png `89 50 4E 47 0D 0A 1A 0A`, pdf `%PDF-`, mp4 hộp `ftyp` với brand ISO (isom, iso2…, mp41, mp42, avc1, M4V, dash…). QuickTime (`qt  `), 3gp, HEIC không được nhận là mp4.

## Ghi đè file (event `upload.file-replaced`)

Bản ghi nghiệp vụ đổi sang file mới thì file cũ phải bị xoá, cả trên Cloudinary.

```
1. FE upload file mới → complete (như thường)
2. Service nghiệp vụ: attach file mới (sync) → ghi đè fileId trong bản ghi
   → cùng transaction ghi outbox → publisher gửi Kafka topic upload.file-replaced, key = entityId
3. upload-service consume → file cũ DELETED → destroy trên Cloudinary (lỗi thì job dọn thử lại)
```

Payload:

```json
{"eventId":"…","eventType":"FILE_REPLACED","producer":"business-service",
 "oldFileId":"…","newFileId":"…","entityType":"certificate","entityId":"…",
 "ownerUserId":"…","occurredAt":"2026-11-29T03:00:00Z"}
```

Chỉ xoá khi: file mới đã ATTACHED vào đúng `entityType` / `entityId`, file cũ thuộc cùng bản ghi đó, cả hai cùng chủ (`ownerUserId`) và cùng purpose. Sai một điều kiện thì bỏ qua, ghi log, không thử lại. Event gửi lại (at-least-once) không có tác dụng gì thêm. Lỗi tạm thời (DB) thử lại 3 lần rồi sang `upload.file-replaced.DLT`.

Bật bằng `UPLOAD_FILE_REPLACED_LISTENER_ENABLED=true` + `KAFKA_BOOTSTRAP_SERVERS` (tắt mặc định).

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

- Settings → Security → **Strict transformations**: không cho người ngoài tự tạo biến thể từ file.
- Gói Free giới hạn video 100 MB / file, image / raw 10 MB, Admin API 500 request / giờ (bước complete và job usage dùng Admin API).
