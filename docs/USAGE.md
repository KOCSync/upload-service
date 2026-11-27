# Hướng dẫn sử dụng upload-service

Tài liệu cho 2 nhóm người dùng:
- **FE (trình duyệt):** xin chữ ký, upload thẳng lên Cloudinary, xác nhận, rồi gửi `fileId` cho API nghiệp vụ.
- **Service nội bộ (content-service, business-service):** gắn file vào bản ghi, lấy link xem, xoá file.

Base URL:
- Dev: `https://api-ko-sync.io.vn/upload`
- Local: `http://localhost:8091`

Mọi thời gian trả về theo ISO-8601 UTC.

## 1. Phía FE

### 1.1 Xin chữ ký

```http
POST /api/v1/uploads
Authorization: Bearer <JWT role KOC hoặc BUSINESS>
Content-Type: application/json

{
  "purpose": "CONTENT_DRAFT",
  "filename": "video-review.mp4",
  "size": 52428800,
  "contentType": "video/mp4",
  "campaignId": "6f1c…",
  "taskId": "a2b3…"
}
```

| Trường | Bắt buộc | Ghi chú |
|---|---|---|
| `purpose` | có | `CONTENT_DRAFT` (KOC) hoặc `BUSINESS_CERTIFICATE` (doanh nghiệp) |
| `filename` | có | Đuôi file phải nằm trong danh sách cho phép (`jpeg` được tính là `jpg`) |
| `size` | có | Số byte, phải ≤ giới hạn của purpose |
| `contentType` | không | Chỉ lưu lại để tham khảo |
| `campaignId` | có với `CONTENT_DRAFT` | |
| `taskId` | không | Nên gửi nếu có, vì attach sẽ kiểm lại đúng task |

Response `201`:

```json
{
  "fileId": "0b6e…",
  "uploadUrl": "https://api.cloudinary.com/v1_1/<cloud>/video/upload",
  "params": {
    "allowed_formats": "mp4",
    "overwrite": "false",
    "public_id": "ko-sync/dev/drafts/0b6e…",
    "timestamp": "1795…",
    "type": "authenticated",
    "api_key": "…",
    "signature": "…"
  },
  "resourceType": "video",
  "maxBytes": 104857600,
  "expiresAt": "2026-11-27T12:00:00Z"
}
```

Mỗi ngữ cảnh (purpose + campaign + task) chỉ giữ 1 file chưa nộp. Xin chữ ký mới thì file cũ cùng ngữ cảnh chuyển sang `EXPIRED`.

### 1.2 Upload lên Cloudinary

Gửi `multipart/form-data` lên `uploadUrl`:
- **Mọi cặp trong `params` giữ nguyên, không sửa, không thêm.** Thêm trường nào cũng làm sai chữ ký.
- Thêm trường `file`.

Không gửi kèm JWT của hệ thống lên Cloudinary.

File ≤ 20 MB, gửi 1 lần:

```ts
const form = new FormData();
Object.entries(ticket.params).forEach(([k, v]) => form.append(k, v));
form.append("file", file);
await axios.post(ticket.uploadUrl, form, {
  timeout: 0,
  onUploadProgress: (e) => onProgress?.(e.loaded / (e.total ?? file.size)),
});
```

File > 20 MB, chia chunk:
- Mỗi chunk ≥ 5 MB, trừ chunk cuối. Gợi ý dùng 20 MB.
- Mọi chunk gửi lại đủ `params`.
- Mọi chunk dùng chung header `X-Unique-Upload-Id`.

```ts
const CHUNK = 20 * 1024 * 1024;
const uploadId = crypto.randomUUID();
for (let start = 0; start < file.size; start += CHUNK) {
  const end = Math.min(start + CHUNK, file.size);
  const form = new FormData();
  Object.entries(ticket.params).forEach(([k, v]) => form.append(k, v));
  form.append("file", file.slice(start, end));
  await axios.post(ticket.uploadUrl, form, {
    timeout: 0,
    headers: {
      "X-Unique-Upload-Id": uploadId,
      "Content-Range": `bytes ${start}-${end - 1}/${file.size}`,
    },
    onUploadProgress: (e) => onProgress?.((start + e.loaded) / file.size),
  });
}
```

Response của Cloudinary không cần lưu. Service tự hỏi lại Cloudinary ở bước sau.

### 1.3 Xác nhận

```http
POST /api/v1/uploads/{fileId}/complete
Authorization: Bearer <JWT>
```

Phải gọi trước `expiresAt` (mặc định 2 giờ sau khi xin chữ ký). Service hỏi Cloudinary dung lượng và định dạng thật của file:
- **File đúng:** `200`, `status: "READY"`.
- **File sai** (quá dung lượng, sai định dạng): service xoá file, trả `400 UPL_003`, `status` thành `REJECTED`. Lúc này phải xin chữ ký mới.

`FileResponse`:

```json
{
  "fileId": "0b6e…",
  "purpose": "CONTENT_DRAFT",
  "status": "READY",
  "originalFilename": "video-review.mp4",
  "format": "mp4",
  "bytes": 52428800,
  "durationSec": 61.5,
  "campaignId": "6f1c…",
  "taskId": "a2b3…",
  "expiresAt": null,
  "createdAt": "2026-11-27T10:00:00Z"
}
```

`expiresAt` chỉ có giá trị khi `status` là `PENDING`.

### 1.4 Gửi `fileId` cho API nghiệp vụ

Ví dụ nộp draft: gửi `{ …, "fileId": "0b6e…" }` cho content-service. File `READY` mà chưa nộp trong 24 giờ sẽ bị dọn.

### 1.5 Sau khi F5

```http
GET /api/v1/uploads?purpose=CONTENT_DRAFT&campaignId=6f1c…&taskId=a2b3…
```

Trả danh sách file `PENDING` và `READY` của chính người gọi trong ngữ cảnh đó, dùng để hiện lại file đã tải mà chưa nộp.

`GET /api/v1/uploads/{fileId}` xem 1 file. File của người khác trả `404`.

### 1.6 Hàm gợi ý cho FE

```ts
export async function uploadFile(
  purpose: "CONTENT_DRAFT" | "BUSINESS_CERTIFICATE",
  file: File,
  ctx: { campaignId?: string; taskId?: string } = {},
  onProgress?: (ratio: number) => void,
): Promise<string> {
  const { data: ticket } = await api.post("/upload/api/v1/uploads", {
    purpose, filename: file.name, size: file.size, contentType: file.type, ...ctx,
  });
  await sendToCloudinary(ticket, file, onProgress);   // 1.2
  await api.post(`/upload/api/v1/uploads/${ticket.fileId}/complete`);
  return ticket.fileId;                                // gửi cho API nghiệp vụ
}
```

Kiểm tra trước ở client cho khớp server (server vẫn kiểm lại):

| purpose | Đuôi | Tối đa (dev) |
|---|---|---|
| `CONTENT_DRAFT` | mp4 | 100 MB |
| `BUSINESS_CERTIFICATE` | jpg, jpeg, png, pdf | 5 MB |

## 2. Phía service nội bộ

Header bắt buộc:
- `X-Internal-Secret: <UPLOAD_INTERNAL_SECRET>`: secret chung, ≥ 32 ký tự. Nếu upload-service chưa cấu hình secret thì mọi API nội bộ trả `404`.
- `X-Caller: content-service` (khuyến nghị): ghi vào `updated_by`.

Địa chỉ trong cụm:

```
http://upload-service.dev-upload-service.svc.cluster.local/upload
```

Traefik chặn `/upload/api/v1/internal/**` từ internet.

### 2.1 Gắn file vào bản ghi

Gọi trong lúc xử lý API nghiệp vụ, sau khi đã có `entityId`:

```http
POST /api/v1/internal/files/{fileId}/attach
X-Internal-Secret: …
X-Caller: content-service
Content-Type: application/json

{
  "ownerUserId": "<sub trong JWT của người gọi API nghiệp vụ>",
  "purpose": "CONTENT_DRAFT",
  "entityType": "CONTENT_DRAFT",
  "entityId": "<id bản ghi draft>",
  "campaignId": "6f1c…",
  "taskId": "a2b3…"
}
```

Upload-service kiểm:
- đúng chủ file,
- đúng purpose,
- đúng `campaignId` và `taskId` như lúc xin chữ ký (nếu lúc đó có gửi),
- file đang `READY`.

Kết quả:
- **Lỗi kiểm quyền:** `403 AUTH_001`.
- **Sai trạng thái** (chưa complete, hết hạn, đã gắn vào bản ghi khác): `409 UPL_002`.
- **Thành công:** `InternalFileResponse`, `status: "ATTACHED"`.

Gọi lại cùng `entityType` và `entityId` thì trả lại kết quả cũ, không lỗi, nên retry an toàn.

Thứ tự nên làm trong service nghiệp vụ:
1. Lưu bản ghi.
2. Gọi attach.
3. Nếu attach lỗi, rollback transaction và trả lỗi cho FE.
4. Lưu `file_id` vào bản ghi. **Không lưu URL**, vì URL có hạn.

### 2.2 Lấy link xem / tải

```http
GET /api/v1/internal/files/{fileId}/url?ttl=300&attachment=false
```

- Service nghiệp vụ **tự kiểm quyền người xem trước khi gọi**.
- `ttl` tính bằng giây, mặc định 300. Dưới 60 thì thành 60, trên 3600 thì thành 3600 (`UPLOAD_MAX_URL_TTL`).
- `attachment=true` để trình duyệt tải về thay vì mở.
- Chỉ cấp link cho file `READY` hoặc `ATTACHED`, còn lại trả `409`.

```json
{ "url": "https://api.cloudinary.com/v1_1/<cloud>/video/download?…&expires_at=…", "expiresAt": "…" }
```

Trả `url` cho FE dùng ngay, không cache lâu hơn `expiresAt`.

### 2.3 Xem metadata

`GET /api/v1/internal/files/{fileId}` trả `InternalFileResponse`:
- `ownerUserId`, `purpose`, `status`,
- `originalFilename`, `contentType`, `format`, `bytes`, `durationSec`,
- `campaignId`, `taskId`, `entityType`, `entityId`,
- `readyAt`, `attachedAt`.

### 2.4 Xoá

```http
DELETE /api/v1/internal/files/{fileId}
X-Caller: content-service
```

- Trả `204`.
- Gọi lại không lỗi (idempotent).
- File chuyển `DELETED` và bị xoá trên Cloudinary. Nếu xoá trên Cloudinary lỗi, job dọn 15 phút sẽ thử lại.

## 3. Trạng thái file

```
PENDING ──complete OK──▶ READY ──attach──▶ ATTACHED ──delete──▶ DELETED
   │                       │
   │ quá 2 giờ             │ quá 24 giờ không attach
   ▼                       ▼
EXPIRED                 EXPIRED
   ▲
   └─ xin chữ ký mới cùng ngữ cảnh

PENDING ──complete, file sai──▶ REJECTED (đã xoá trên Cloudinary)
```

## 4. Mã lỗi

Body lỗi: `{timestamp, code, status, error, message, errors?}`. `message` là tiếng Việt, hiện thẳng cho người dùng được.

| Code | HTTP | Khi nào | FE nên làm |
|---|---|---|---|
| `UPL_001` | 404 | Không có file, hoặc file của người khác | Xin chữ ký lại |
| `UPL_002` | 409 | Chưa upload xong, phiên hết hạn, sai trạng thái | Upload lại từ đầu |
| `UPL_003` | 400 | Bước complete: file thật trên Cloudinary sai định dạng / quá dung lượng (đã bị xoá) | Báo lỗi, cho chọn file khác |
| `REQ_003` | 400 | Lúc xin chữ ký: sai đuôi, `size` quá giới hạn, thiếu `campaignId` | Báo lỗi, cho chọn file khác |
| `REQ_001` / `REQ_002` | 400 | Thiếu trường / body sai JSON (`errors` ghi trường nào) | Sửa request |
| `UPL_004` | 429 | Quota: 10 lần/phút, 50/ngày, dung lượng/ngày, 10 file chưa nộp, 5 lần bị từ chối/24 giờ | Hiện `message`, thử lại sau |
| `UPL_005` | 503 | Cloudinary chưa cấu hình, lỗi, hoặc kho sắp đầy (≥ 95 %) | Báo thử lại sau |
| `AUTH_001` | 403 | Sai role, sai chủ, sai campaign/task, sai internal secret | |

## 5. Cấu hình hay chỉnh

Đầy đủ trong `.env.example`.

| Biến | Mặc định | Ý nghĩa |
|---|---|---|
| `UPLOAD_DRAFT_MAX_BYTES` | 100MB | Tối đa 1 video draft (gói Free Cloudinary: 100 MB) |
| `UPLOAD_CERTIFICATE_MAX_BYTES` | 5MB | Tối đa 1 file giấy tờ |
| `UPLOAD_DRAFT_DAILY_BYTES` / `UPLOAD_CERTIFICATE_DAILY_BYTES` | 2GB / 50MB | Dung lượng khai báo / người / ngày |
| `UPLOAD_PER_MINUTE` / `UPLOAD_PER_DAY` | 10 / 50 | Lần xin chữ ký / người |
| `UPLOAD_MAX_UNATTACHED` | 10 | File chưa nộp tối đa / người |
| `UPLOAD_PENDING_TTL` / `UPLOAD_READY_TTL` | PT2H / PT24H | Hạn complete / hạn attach |
| `UPLOAD_MAX_URL_TTL` | PT1H | Hạn tối đa của link xem |
| `UPLOAD_FOLDER_PREFIX` | ko-sync/local | Tách môi trường trên cùng tài khoản Cloudinary |
