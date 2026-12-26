package com.motoparts.erp.common;

/**
 * 统一响应信封，和 MCP 层/真实 ERP 约定的 {code,message,data} 保持一致。
 * 业务错误也返回 HTTP 200，业务码放在 code 字段里。
 */
public record ApiResponse<T>(int code, String message, T data) {

    public static <T> ApiResponse<T> ok(T data) {
        return new ApiResponse<>(200, "success", data);
    }

    public static <T> ApiResponse<T> ok(String message, T data) {
        return new ApiResponse<>(200, message, data);
    }

    public static <T> ApiResponse<T> error(int code, String message) {
        return new ApiResponse<>(code, message, null);
    }
}
