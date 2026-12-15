package com.motoparts.erp.controller;

import com.motoparts.erp.common.ApiResponse;
import com.motoparts.erp.common.PageResult;
import com.motoparts.erp.dto.CreateOrderRequest;
import com.motoparts.erp.dto.OrderDetailSearchView;
import com.motoparts.erp.dto.OrderStatisticsView;
import com.motoparts.erp.dto.OrderView;
import com.motoparts.erp.service.OrderService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/orders")
public class OrderController {

    private final OrderService service;

    public OrderController(OrderService service) {
        this.service = service;
    }

    @PostMapping("/create")
    public ApiResponse<OrderView> create(@Valid @RequestBody CreateOrderRequest request) {
        return ApiResponse.ok("订单创建成功", service.create(request));
    }

    @PutMapping("/update/{id}")
    public ApiResponse<OrderView> update(@PathVariable Long id,
                                         @Valid @RequestBody CreateOrderRequest request) {
        return ApiResponse.ok("订单更新成功", service.update(id, request));
    }

    @GetMapping("/page")
    public ApiResponse<PageResult<OrderView>> page(
            @RequestParam(defaultValue = "1") long current,
            @RequestParam(defaultValue = "10") long size,
            @RequestParam(required = false) String orderNumber,
            @RequestParam(required = false) Integer status,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate) {
        return ApiResponse.ok(service.page(current, size, orderNumber, status, startDate, endDate));
    }

    @GetMapping("/get/{id}")
    public ApiResponse<OrderView> get(@PathVariable Long id) {
        return ApiResponse.ok(service.get(id));
    }

    @GetMapping("/search-details")
    public ApiResponse<List<OrderDetailSearchView>> searchDetails(
            @RequestParam(required = false) String partName,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate) {
        return ApiResponse.ok(service.searchDetails(partName, startDate, endDate));
    }

    @GetMapping("/statistics")
    public ApiResponse<OrderStatisticsView> statistics(
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate) {
        return ApiResponse.ok(service.statistics(startDate, endDate));
    }

    @PatchMapping("/update-status/{id}")
    public ApiResponse<OrderView> updateStatus(@PathVariable Long id,
                                               @RequestParam Integer status) {
        return ApiResponse.ok(service.updateStatus(id, status));
    }
}
