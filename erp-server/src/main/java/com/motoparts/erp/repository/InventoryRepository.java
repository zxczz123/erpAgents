package com.motoparts.erp.repository;

import com.motoparts.erp.domain.Inventory;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.Optional;

public interface InventoryRepository extends JpaRepository<Inventory, Long>,
        JpaSpecificationExecutor<Inventory> {

    Optional<Inventory> findByPartId(Long partId);

    boolean existsByPartId(Long partId);
}
