package com.motoparts.erp.dto;

import com.motoparts.erp.domain.Inventory;

import java.time.LocalDateTime;

public record InventoryView(
        Long id,
        Long partId,
        String partCode,
        String partName,
        String model,
        Integer currentQuantity,
        Integer safetyStock,
        String warehouseLocation,
        boolean warning,
        LocalDateTime updatedAt
) {

    public static InventoryView from(Inventory inventory) {
        Integer current = inventory.getCurrentQuantity() == null ? 0 : inventory.getCurrentQuantity();
        Integer safety = inventory.getSafetyStock() == null ? 0 : inventory.getSafetyStock();
        return new InventoryView(
                inventory.getId(),
                inventory.getPart().getId(),
                inventory.getPart().getPartCode(),
                inventory.getPart().getName(),
                inventory.getPart().getModel(),
                current,
                safety,
                inventory.getWarehouseLocation(),
                current < safety,
                inventory.getUpdatedAt());
    }
}
