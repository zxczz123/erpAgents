package com.motoparts.erp.service;

import com.motoparts.erp.common.BusinessException;
import com.motoparts.erp.common.PageResult;
import com.motoparts.erp.domain.Part;
import com.motoparts.erp.dto.CreatePartRequest;
import com.motoparts.erp.dto.PartView;
import com.motoparts.erp.repository.PartRepository;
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
public class PartService {

    private final PartRepository repository;
    private final SupplierRepository supplierRepository;

    public PartService(PartRepository repository, SupplierRepository supplierRepository) {
        this.repository = repository;
        this.supplierRepository = supplierRepository;
    }

    public PartView create(CreatePartRequest request) {
        if (repository.existsByPartCode(request.partCode().trim())) {
            throw BusinessException.conflict("零件编码已存在: " + request.partCode());
        }
        if (request.supplierId() != null && !supplierRepository.existsById(request.supplierId())) {
            throw BusinessException.badRequest("供应商不存在: " + request.supplierId());
        }
        Part part = new Part();
        part.setPartCode(request.partCode().trim());
        part.setName(request.name().trim());
        part.setModel(request.model());
        part.setSpecification(request.specification());
        part.setUnit(request.unit());
        part.setPurchasePrice(request.purchasePrice());
        part.setSuggestedRetailPrice(request.suggestedRetailPrice());
        part.setStockWarningValue(request.stockWarningValue());
        part.setSupplierId(request.supplierId());
        part.setCategory(request.category());
        part.setDescription(request.description());
        return PartView.from(repository.save(part));
    }

    @Transactional(readOnly = true)
    public PartView get(Long id) {
        return PartView.from(find(id));
    }

    @Transactional(readOnly = true)
    public List<PartView> search(String name) {
        String keyword = name == null ? "" : name.trim();
        Specification<Part> spec = (root, query, cb) -> keyword.isEmpty()
                ? cb.conjunction()
                : cb.like(root.get("name"), "%" + keyword + "%");
        return repository.findAll(spec, Sort.by(Sort.Direction.ASC, "id")).stream()
                .map(PartView::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<PartView> bySupplier(Long supplierId) {
        return repository.findAll((root, query, cb) -> cb.equal(root.get("supplierId"), supplierId),
                        Sort.by(Sort.Direction.ASC, "id")).stream()
                .map(PartView::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public PageResult<PartView> page(long current, long size, String name, String category,
                                     Long supplierId) {
        PageRequest pageable = PageRequest.of((int) Math.max(current, 1) - 1,
                (int) Math.min(Math.max(size, 1), 200), Sort.by(Sort.Direction.ASC, "id"));
        Specification<Part> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (name != null && !name.isBlank()) {
                predicates.add(cb.like(root.get("name"), "%" + name.trim() + "%"));
            }
            if (category != null && !category.isBlank()) {
                predicates.add(cb.equal(root.get("category"), category.trim()));
            }
            if (supplierId != null) {
                predicates.add(cb.equal(root.get("supplierId"), supplierId));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
        Page<Part> page = repository.findAll(spec, pageable);
        List<PartView> records = page.getContent().stream().map(PartView::from).toList();
        return PageResult.of(page, records);
    }

    Part find(Long id) {
        return repository.findById(id)
                .orElseThrow(() -> BusinessException.notFound("零件不存在: " + id));
    }
}
