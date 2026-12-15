package com.motoparts.erp.service;

import com.motoparts.erp.common.BusinessException;
import com.motoparts.erp.common.PageResult;
import com.motoparts.erp.domain.Inventory;
import com.motoparts.erp.domain.Part;
import com.motoparts.erp.dto.InventoryView;
import com.motoparts.erp.repository.InventoryRepository;
import com.motoparts.erp.repository.PartRepository;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Service
@Transactional
public class InventoryService {

    private final InventoryRepository repository;
    private final PartRepository partRepository;

    public InventoryService(InventoryRepository repository, PartRepository partRepository) {
        this.repository = repository;
        this.partRepository = partRepository;
    }

    @Transactional(readOnly = true)
    public List<InventoryView> warning() {
        Specification<Inventory> spec = (root, query, cb) ->
                cb.lessThan(root.get("currentQuantity"), root.get("safetyStock"));
        return repository.findAll(spec, Sort.by(Sort.Direction.ASC, "id")).stream()
                .map(InventoryView::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public PageResult<InventoryView> page(long current, long size, String partName,
                                          String warehouseLocation) {
        PageRequest pageable = PageRequest.of((int) Math.max(current, 1) - 1,
                (int) Math.min(Math.max(size, 1), 200), Sort.by(Sort.Direction.ASC, "id"));
        Specification<Inventory> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (partName != null && !partName.isBlank()) {
                predicates.add(cb.like(root.join("part").get("name"), "%" + partName.trim() + "%"));
            }
            if (warehouseLocation != null && !warehouseLocation.isBlank()) {
                predicates.add(cb.equal(root.get("warehouseLocation"), warehouseLocation.trim()));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
        Page<Inventory> page = repository.findAll(spec, pageable);
        List<InventoryView> records = page.getContent().stream().map(InventoryView::from).toList();
        return PageResult.of(page, records);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> check(Long partId, Integer quantity) {
        if (partId == null) {
            throw BusinessException.badRequest("partId 不能为空");
        }
        int requested = quantity == null ? 1 : quantity;
        Inventory inventory = repository.findByPartId(partId).orElse(null);
        int available = inventory == null ? 0 : inventory.getCurrentQuantity();
        return Map.of(
                "partId", partId,
                "currentQuantity", available,
                "requestedQuantity", requested,
                "sufficient", available >= requested);
    }

    @Transactional(readOnly = true)
    public InventoryView get(Long id) {
        return InventoryView.from(repository.findById(id)
                .orElseThrow(() -> BusinessException.notFound("库存记录不存在: " + id)));
    }

    public InventoryView inbound(Long partId, Integer quantity, String warehouseLocation) {
        int delta = requirePositive(quantity);
        Inventory inventory = repository.findByPartId(partId)
                .orElseGet(() -> createInventory(partId, warehouseLocation));
        inventory.setCurrentQuantity(inventory.getCurrentQuantity() + delta);
        if (warehouseLocation != null && !warehouseLocation.isBlank()) {
            inventory.setWarehouseLocation(warehouseLocation.trim());
        }
        return InventoryView.from(repository.save(inventory));
    }

    public InventoryView outbound(Long partId, Integer quantity) {
        int delta = requirePositive(quantity);
        Inventory inventory = repository.findByPartId(partId)
                .orElseThrow(() -> BusinessException.badRequest("该零件没有库存记录: " + partId));
        if (inventory.getCurrentQuantity() < delta) {
            throw BusinessException.badRequest("库存不足: 当前 " + inventory.getCurrentQuantity()
                    + "，需要 " + delta);
        }
        inventory.setCurrentQuantity(inventory.getCurrentQuantity() - delta);
        return InventoryView.from(repository.save(inventory));
    }

    private Inventory createInventory(Long partId, String warehouseLocation) {
        Part part = partRepository.findById(partId)
                .orElseThrow(() -> BusinessException.badRequest("零件不存在: " + partId));
        Inventory inventory = new Inventory();
        inventory.setPart(part);
        inventory.setCurrentQuantity(0);
        inventory.setSafetyStock(part.getStockWarningValue() == null ? 0 : part.getStockWarningValue());
        inventory.setWarehouseLocation(warehouseLocation == null ? "默认仓库" : warehouseLocation.trim());
        return inventory;
    }

    private int requirePositive(Integer quantity) {
        if (quantity == null || quantity <= 0) {
            throw BusinessException.badRequest("quantity 必须是正整数");
        }
        return quantity;
    }
}
