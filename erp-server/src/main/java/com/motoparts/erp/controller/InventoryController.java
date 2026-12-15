package com.motoparts.erp.controller;

import com.motoparts.erp.common.ApiResponse;
import com.motoparts.erp.common.PageResult;
import com.motoparts.erp.dto.InventoryView;
import com.motoparts.erp.service.InventoryService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/inventory")
public class InventoryController {

    private final InventoryService service;

    public InventoryController(InventoryService service) {
        this.service = service;
    }

    @GetMapping("/warning")
    public ApiResponse<List<InventoryView>> warning() {
        return ApiResponse.ok(service.warning());
    }

    @GetMapping("/page")
    public ApiResponse<PageResult<InventoryView>> page(
            @RequestParam(defaultValue = "1") long current,
            @RequestParam(defaultValue = "10") long size,
            @RequestParam(required = false) String partName,
            @RequestParam(required = false) String warehouseLocation) {
        return ApiResponse.ok(service.page(current, size, partName, warehouseLocation));
    }

    @GetMapping("/check")
    public ApiResponse<Map<String, Object>> check(@RequestParam Long partId,
                                                  @RequestParam(required = false) Integer quantity) {
        return ApiResponse.ok(service.check(partId, quantity));
    }

    @GetMapping("/get/{id}")
    public ApiResponse<InventoryView> get(@PathVariable Long id) {
        return ApiResponse.ok(service.get(id));
    }

    @PostMapping("/inbound")
    public ApiResponse<InventoryView> inbound(@RequestParam Long partId,
                                              @RequestParam Integer quantity,
                                              @RequestParam(required = false) String warehouseLocation) {
        return ApiResponse.ok("入库成功", service.inbound(partId, quantity, warehouseLocation));
    }

    @PostMapping("/outbound")
    public ApiResponse<InventoryView> outbound(@RequestParam Long partId,
                                               @RequestParam Integer quantity) {
        return ApiResponse.ok("出库成功", service.outbound(partId, quantity));
    }
}
