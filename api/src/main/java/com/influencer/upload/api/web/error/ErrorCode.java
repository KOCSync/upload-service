package com.influencer.upload.api.web.error;

import org.springframework.http.HttpStatus;

/** Mã lỗi HTTP của upload-service. */
public enum ErrorCode {

    AUTH_001("AUTH_001", HttpStatus.FORBIDDEN, "Forbidden"),
    /** Không có file / không phải file của người gọi. */
    UPL_001("UPL_001", HttpStatus.NOT_FOUND, "Not Found"),
    /** Trạng thái file không cho thao tác này (vd chưa tải xong, đã hết hạn). */
    UPL_002("UPL_002", HttpStatus.CONFLICT, "Conflict"),
    /** File thật sai dung lượng / định dạng — đã xoá. */
    UPL_003("UPL_003", HttpStatus.BAD_REQUEST, "Bad Request"),
    /** Vượt rate limit / quota. */
    UPL_004("UPL_004", HttpStatus.TOO_MANY_REQUESTS, "Too Many Requests"),
    /** Cloudinary chưa cấu hình / lỗi / cầu dao dung lượng đang ngắt. */
    UPL_005("UPL_005", HttpStatus.SERVICE_UNAVAILABLE, "Service Unavailable"),
    /** Nội dung thật (magic bytes) không khớp đuôi file / Content-Type / định dạng được nhận — đã xoá. */
    UPL_006("UPL_006", HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Unsupported Media Type"),
    /** File rỗng (0 byte) — đã xoá. */
    UPL_007("UPL_007", HttpStatus.UNPROCESSABLE_ENTITY, "Unprocessable Entity"),
    NOT_FOUND("NOT_FOUND", HttpStatus.NOT_FOUND, "Not Found"),
    REQ_001("REQ_001", HttpStatus.BAD_REQUEST, "Bad Request"),
    REQ_002("REQ_002", HttpStatus.BAD_REQUEST, "Bad Request"),
    REQ_003("REQ_003", HttpStatus.BAD_REQUEST, "Bad Request"),
    REQ_004("REQ_004", HttpStatus.METHOD_NOT_ALLOWED, "Method Not Allowed"),
    REQ_005("REQ_005", HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Unsupported Media Type"),
    REQ_006("REQ_006", HttpStatus.NOT_ACCEPTABLE, "Not Acceptable"),
    SYS_001("SYS_001", HttpStatus.INTERNAL_SERVER_ERROR, "Internal Server Error");

    private final String code;
    private final HttpStatus status;
    private final String error;

    ErrorCode(String code, HttpStatus status, String error) {
        this.code = code;
        this.status = status;
        this.error = error;
    }

    public String getCode() {
        return code;
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getError() {
        return error;
    }
}
