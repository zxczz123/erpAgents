package com.motoparts.erp.service;

import com.motoparts.erp.common.BusinessException;
import com.motoparts.erp.common.PageResult;
import com.motoparts.erp.domain.Supplier;
import com.motoparts.erp.dto.CreateSupplierRequest;
import com.motoparts.erp.dto.SupplierView;
import com.motoparts.erp.repository.SupplierRepository;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

@Service
@Transactional
public class SupplierService {

    private final SupplierRepository repository;

    public SupplierService(SupplierRepository repository) {
        this.repository = repository;
    }

    public SupplierView create(CreateSupplierRequest request) {
        if (repository.existsBySupplierCode(request.supplierCode().trim())) {
            throw BusinessException.conflict("供应商编码已存在: " + request.supplierCode());
        }
        Supplier supplier = new Supplier();
        supplier.setSupplierCode(request.supplierCode().trim());
        supplier.setName(request.name().trim());
        supplier.setContactPerson(request.contactPerson());
        supplier.setPhone(request.phone());
        supplier.setEmail(request.email());
        supplier.setAddress(request.address());
        supplier.setCreditRating(request.creditRating());
        supplier.setStatus(request.status() == null ? 1 : request.status());
        return SupplierView.from(repository.save(supplier));
    }

    @Transactional(readOnly = true)
    public SupplierView get(Long id) {
        return SupplierView.from(find(id));
    }

    @Transactional(readOnly = true)
    public List<SupplierView> search(String name) {
        String keyword = name == null ? "" : name.trim();
        Specification<Supplier> spec = (root, query, cb) -> keyword.isEmpty()
                ? cb.conjunction()
                : cb.like(root.get("name"), "%" + keyword + "%");
        return repository.findAll(spec, Sort.by(Sort.Direction.ASC, "id")).stream()
                .map(SupplierView::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public PageResult<SupplierView> page(long current, long size, String name,
                                         Integer status, String creditRating) {
        PageRequest pageable = PageRequest.of((int) Math.max(current, 1) - 1,
                (int) Math.min(Math.max(size, 1), 200), Sort.by(Sort.Direction.ASC, "id"));
        Specification<Supplier> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (name != null && !name.isBlank()) {
                predicates.add(cb.like(root.get("name"), "%" + name.trim() + "%"));
            }
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (creditRating != null && !creditRating.isBlank()) {
                predicates.add(cb.equal(root.get("creditRating"), creditRating.trim()));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
        Page<Supplier> page = repository.findAll(spec, pageable);
        List<SupplierView> records = page.getContent().stream().map(SupplierView::from).toList();
        return PageResult.of(page, records);
    }

    public SupplierView updateStatus(Long id, Integer status) {
        if (status == null || (status != 0 && status != 1)) {
            throw BusinessException.badRequest("status 只能为 0（停止合作）或 1（合作中）");
        }
        Supplier supplier = find(id);
        supplier.setStatus(status);
        return SupplierView.from(repository.save(supplier));
    }

    private Supplier find(Long id) {
        return repository.findById(id)
                .orElseThrow(() -> BusinessException.notFound("供应商不存在: " + id));
    }
}
