package com.motoparts.erp.controller;

import com.motoparts.erp.common.ApiResponse;
import com.motoparts.erp.common.PageResult;
import com.motoparts.erp.dto.CreateSupplierRequest;
import com.motoparts.erp.dto.SupplierView;
import com.motoparts.erp.service.SupplierService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/suppliers")
public class SupplierController {

    private final SupplierService service;

    public SupplierController(SupplierService service) {
        this.service = service;
    }

    @GetMapping("/search")
    public ApiResponse<List<SupplierView>> search(@RequestParam(required = false) String name) {
        return ApiResponse.ok(service.search(name));
    }

    @GetMapping("/page")
    public ApiResponse<PageResult<SupplierView>> page(
            @RequestParam(defaultValue = "1") long current,
            @RequestParam(defaultValue = "10") long size,
            @RequestParam(required = false) String name,
            @RequestParam(required = false) Integer status,
            @RequestParam(required = false) String creditRating) {
        return ApiResponse.ok(service.page(current, size, name, status, creditRating));
    }

    @GetMapping("/get/{id}")
    public ApiResponse<SupplierView> get(@PathVariable Long id) {
        return ApiResponse.ok(service.get(id));
    }

    @PostMapping("/create")
    public ApiResponse<SupplierView> create(@Valid @RequestBody CreateSupplierRequest request) {
        return ApiResponse.ok("供应商创建成功", service.create(request));
    }

    @PatchMapping("/update-status/{id}")
    public ApiResponse<SupplierView> updateStatus(@PathVariable Long id,
                                                  @RequestParam Integer status) {
        return ApiResponse.ok(service.updateStatus(id, status));
    }
}
