package com.motoparts.erp.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateSupplierRequest(
        @NotBlank(message = "supplierCode 不能为空")
        @Size(max = 64) String supplierCode,
        @NotBlank(message = "name 不能为空")
        @Size(max = 128) String name,
        @Size(max = 64) String contactPerson,
        @Size(max = 32) String phone,
        @Email(message = "email 格式不正确") @Size(max = 128) String email,
        @Size(max = 255) String address,
        @Size(max = 8) String creditRating,
        Integer status
) {
}
