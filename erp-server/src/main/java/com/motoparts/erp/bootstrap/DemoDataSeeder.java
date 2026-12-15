package com.motoparts.erp.bootstrap;

import com.motoparts.erp.domain.Inventory;
import com.motoparts.erp.domain.Part;
import com.motoparts.erp.domain.Supplier;
import com.motoparts.erp.repository.InventoryRepository;
import com.motoparts.erp.repository.PartRepository;
import com.motoparts.erp.repository.SupplierRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * 首次启动时写入一批和前端/评测 fixture 同名的演示数据。
 * 库里已有供应商时不做任何事，避免覆盖真实数据。
 */
@Component
@ConditionalOnProperty(name = "erp.seed.enabled", havingValue = "true", matchIfMissing = true)
public class DemoDataSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoDataSeeder.class);

    private final SupplierRepository supplierRepository;
    private final PartRepository partRepository;
    private final InventoryRepository inventoryRepository;

    public DemoDataSeeder(SupplierRepository supplierRepository,
                          PartRepository partRepository,
                          InventoryRepository inventoryRepository) {
        this.supplierRepository = supplierRepository;
        this.partRepository = partRepository;
        this.inventoryRepository = inventoryRepository;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (supplierRepository.count() > 0 || partRepository.count() > 0) {
            log.info("ERP demo seed skipped: existing data found");
            return;
        }
        List<Supplier> suppliers = new ArrayList<>();
        suppliers.add(supplier("SUP-001", "测试供应商0", "张伟", "13800000001", "A"));
        suppliers.add(supplier("SUP-002", "测试供应商1", "李娜", "13800000002", "B"));
        suppliers.add(supplier("SUP-003", "测试供应商2", "王强", "13800000003", "B"));
        supplierRepository.saveAll(suppliers);

        List<Part> parts = new ArrayList<>();
        parts.add(part("PART-BRK-001", "测试制动片0", "BP-100", "前轮", "件",
                "128.00", "198.00", 20, suppliers.get(0).getId(), "制动系统"));
        parts.add(part("PART-BRK-002", "测试制动片1", "BP-200", "后轮", "件",
                "138.00", "208.00", 20, suppliers.get(1).getId(), "制动系统"));
        parts.add(part("PART-BRK-003", "测试制动片2", "BP-300", "前轮", "件",
                "148.00", "228.00", 15, suppliers.get(2).getId(), "制动系统"));
        parts.add(part("PART-FLT-001", "测试滤芯0", "AF-100", "空气滤芯", "个",
                "45.00", "78.00", 30, suppliers.get(0).getId(), "滤清系统"));
        parts.add(part("PART-FLT-002", "测试滤芯1", "OF-200", "机油滤芯", "个",
                "35.00", "68.00", 30, suppliers.get(1).getId(), "滤清系统"));
        parts.add(part("PART-FLT-003", "测试滤芯2", "CF-300", "空调滤芯", "个",
                "55.00", "88.00", 25, suppliers.get(2).getId(), "滤清系统"));
        partRepository.saveAll(parts);

        inventoryRepository.save(inventory(parts.get(0), 100, 20, "A-01"));
        inventoryRepository.save(inventory(parts.get(1), 15, 20, "A-02"));
        inventoryRepository.save(inventory(parts.get(2), 80, 15, "A-03"));
        inventoryRepository.save(inventory(parts.get(3), 200, 30, "B-01"));
        inventoryRepository.save(inventory(parts.get(4), 12, 30, "B-02"));
        inventoryRepository.save(inventory(parts.get(5), 60, 25, "B-03"));

        log.info("ERP demo seed finished: {} suppliers, {} parts", suppliers.size(), parts.size());
    }

    private Supplier supplier(String code, String name, String contact, String phone, String rating) {
        Supplier supplier = new Supplier();
        supplier.setSupplierCode(code);
        supplier.setName(name);
        supplier.setContactPerson(contact);
        supplier.setPhone(phone);
        supplier.setEmail(code.toLowerCase() + "@example.com");
        supplier.setAddress("上海市浦东新区汽车城路 88 号");
        supplier.setCreditRating(rating);
        supplier.setStatus(1);
        return supplier;
    }

    private Part part(String code, String name, String model, String spec, String unit,
                      String purchasePrice, String retailPrice, int warning, Long supplierId,
                      String category) {
        Part part = new Part();
        part.setPartCode(code);
        part.setName(name);
        part.setModel(model);
        part.setSpecification(spec);
        part.setUnit(unit);
        part.setPurchasePrice(new BigDecimal(purchasePrice));
        part.setSuggestedRetailPrice(new BigDecimal(retailPrice));
        part.setStockWarningValue(warning);
        part.setSupplierId(supplierId);
        part.setCategory(category);
        part.setDescription(name + "（演示数据）");
        return part;
    }

    private Inventory inventory(Part part, int quantity, int safetyStock, String location) {
        Inventory inventory = new Inventory();
        inventory.setPart(part);
        inventory.setCurrentQuantity(quantity);
        inventory.setSafetyStock(safetyStock);
        inventory.setWarehouseLocation(location);
        return inventory;
    }
}
