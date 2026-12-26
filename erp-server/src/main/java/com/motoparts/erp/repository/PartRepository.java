package com.motoparts.erp.repository;

import com.motoparts.erp.domain.Part;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface PartRepository extends JpaRepository<Part, Long>,
        JpaSpecificationExecutor<Part> {

    boolean existsByPartCode(String partCode);

    boolean existsByPartCodeAndIdNot(String partCode, Long id);
}
