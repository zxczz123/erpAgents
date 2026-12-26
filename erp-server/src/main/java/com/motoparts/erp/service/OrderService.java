package com.motoparts.erp.service;

import com.motoparts.erp.common.BusinessException;
import com.motoparts.erp.common.DateRanges;
import com.motoparts.erp.common.PageResult;
import com.motoparts.erp.domain.OrderDetail;
import com.motoparts.erp.domain.Part;
import com.motoparts.erp.domain.PurchaseOrder;
import com.motoparts.erp.dto.CreateOrderRequest;
import com.motoparts.erp.dto.OrderDetailSearchView;
import com.motoparts.erp.dto.OrderStatisticsView;
import com.motoparts.erp.dto.OrderView;
import com.motoparts.erp.repository.OrderDetailRepository;
import com.motoparts.erp.repository.PartRepository;
import com.motoparts.erp.repository.PurchaseOrderRepository;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@Transactional
public class OrderService {

    private static final BigDecimal TOLERANCE = new BigDecimal("0.01");

    private final PurchaseOrderRepository repository;
    private final OrderDetailRepository detailRepository;
    private final PartRepository partRepository;

    public OrderService(PurchaseOrderRepository repository,
                        OrderDetailRepository detailRepository,
                        PartRepository partRepository) {
        this.repository = repository;
        this.detailRepository = detailRepository;
        this.partRepository = partRepository;
    }

    public OrderView create(CreateOrderRequest request) {
        String orderNumber = request.orderNumber().trim();
        if (repository.existsByOrderNumber(orderNumber)) {
            throw BusinessException.conflict("订单号已存在: " + orderNumber);
        }
        PurchaseOrder order = new PurchaseOrder();
        order.setOrderNumber(orderNumber);
        order.setStatus(request.status() == null ? 0 : request.status());
        order.setRemark(request.remark());
        applyDetails(order, request);
        return OrderView.from(repository.save(order), true);
    }

    public OrderView update(Long id, CreateOrderRequest request) {
        PurchaseOrder order = find(id);
        String orderNumber = request.orderNumber().trim();
        if (!order.getOrderNumber().equals(orderNumber) && repository.existsByOrderNumber(orderNumber)) {
            throw BusinessException.conflict("订单号已存在: " + orderNumber);
        }
        order.setOrderNumber(orderNumber);
        if (request.status() != null) {
            order.setStatus(request.status());
        }
        order.setRemark(request.remark());
        applyDetails(order, request);
        return OrderView.from(repository.save(order), true);
    }

    @Transactional(readOnly = true)
    public OrderView get(Long id) {
        return OrderView.from(find(id), true);
    }

    @Transactional(readOnly = true)
    public PageResult<OrderView> page(long current, long size, String orderNumber, Integer status,
                                      String startDate, String endDate) {
        LocalDateTime start = DateRanges.start(startDate);
        LocalDateTime end = DateRanges.endExclusive(endDate);
        PageRequest pageable = PageRequest.of((int) Math.max(current, 1) - 1,
                (int) Math.min(Math.max(size, 1), 200),
                Sort.by(Sort.Direction.DESC, "orderTime").and(Sort.by(Sort.Direction.DESC, "id")));
        Specification<PurchaseOrder> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (orderNumber != null && !orderNumber.isBlank()) {
                predicates.add(cb.like(root.get("orderNumber"), "%" + orderNumber.trim() + "%"));
            }
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (start != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("orderTime"), start));
            }
            if (end != null) {
                predicates.add(cb.lessThan(root.get("orderTime"), end));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
        Page<PurchaseOrder> page = repository.findAll(spec, pageable);
        List<OrderView> records = page.getContent().stream()
                .map(order -> OrderView.from(order, true))
                .toList();
        return PageResult.of(page, records);
    }

    @Transactional(readOnly = true)
    public List<OrderDetailSearchView> searchDetails(String partName, String startDate, String endDate) {
        String keyword = partName == null || partName.isBlank() ? null : partName.trim();
        return detailRepository.searchDetails(keyword,
                        DateRanges.start(startDate), DateRanges.endExclusive(endDate)).stream()
                .map(OrderDetailSearchView::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public OrderStatisticsView statistics(String startDate, String endDate) {
        LocalDateTime start = DateRanges.start(startDate);
        LocalDateTime end = DateRanges.endExclusive(endDate);
        List<PurchaseOrder> orders = repository.findAll((root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (start != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("orderTime"), start));
            }
            if (end != null) {
                predicates.add(cb.lessThan(root.get("orderTime"), end));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        });
        BigDecimal totalAmount = BigDecimal.ZERO;
        Map<Integer, Long> statusCounts = new LinkedHashMap<>();
        Map<Integer, BigDecimal> statusAmounts = new LinkedHashMap<>();
        for (PurchaseOrder order : orders) {
            BigDecimal amount = order.getTotalAmount() == null ? BigDecimal.ZERO : order.getTotalAmount();
            totalAmount = totalAmount.add(amount);
            statusCounts.merge(order.getStatus(), 1L, Long::sum);
            statusAmounts.merge(order.getStatus(), amount, BigDecimal::add);
        }
        return new OrderStatisticsView(orders.size(), totalAmount, statusCounts, statusAmounts);
    }

    public OrderView updateStatus(Long id, Integer status) {
        if (status == null || status < 0 || status > 4) {
            throw BusinessException.badRequest("status 只能为 0-4 之间的整数");
        }
        PurchaseOrder order = find(id);
        order.setStatus(status);
        return OrderView.from(repository.save(order), true);
    }

    private void applyDetails(PurchaseOrder order, CreateOrderRequest request) {
        List<OrderDetail> details = new ArrayList<>();
        BigDecimal calculated = BigDecimal.ZERO;
        for (CreateOrderRequest.OrderItemRequest item : request.orderDetail()) {
            Part part = partRepository.findById(item.partId())
                    .orElseThrow(() -> BusinessException.badRequest("零件不存在: " + item.partId()));
            OrderDetail detail = new OrderDetail();
            detail.setPart(part);
            detail.setQuantity(item.quantity());
            detail.setUnitPrice(item.unitPrice());
            detail.setRemark(item.remark());
            calculated = calculated.add(detail.getAmount());
            details.add(detail);
        }
        if (request.totalAmount().subtract(calculated).abs().compareTo(TOLERANCE) > 0) {
            throw BusinessException.badRequest(
                    "totalAmount 与明细合计不一致: totalAmount=" + request.totalAmount()
                            + ", 明细合计=" + calculated);
        }
        order.setTotalAmount(calculated);
        order.replaceDetails(details);
    }

    private PurchaseOrder find(Long id) {
        return repository.findById(id)
                .orElseThrow(() -> BusinessException.notFound("订单不存在: " + id));
    }
}
