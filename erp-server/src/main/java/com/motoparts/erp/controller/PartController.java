package com.motoparts.erp.controller;

import com.motoparts.erp.common.ApiResponse;
import com.motoparts.erp.common.PageResult;
import com.motoparts.erp.dto.CreatePartRequest;
import com.motoparts.erp.dto.PartView;
import com.motoparts.erp.service.PartService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/parts")
public class PartController {

    private final PartService service;

    public PartController(PartService service) {
        this.service = service;
    }

    @GetMapping("/get/{id}")
    public ApiResponse<PartView> get(@PathVariable Long id) {
        return ApiResponse.ok(service.get(id));
    }

    @GetMapping("/search")
    public ApiResponse<List<PartView>> search(@RequestParam(required = false) String name) {
        return ApiResponse.ok(service.search(name));
    }

    @GetMapping("/supplier/{supplierId}")
    public ApiResponse<List<PartView>> bySupplier(@PathVariable Long supplierId) {
        return ApiResponse.ok(service.bySupplier(supplierId));
    }

    @GetMapping("/page")
    public ApiResponse<PageResult<PartView>> page(
            @RequestParam(defaultValue = "1") long current,
            @RequestParam(defaultValue = "10") long size,
            @RequestParam(required = false) String name,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) Long supplierId) {
        return ApiResponse.ok(service.page(current, size, name, category, supplierId));
    }

    @PostMapping("/create")
    public ApiResponse<PartView> create(@Valid @RequestBody CreatePartRequest request) {
        return ApiResponse.ok("零件创建成功", service.create(request));
    }
}
