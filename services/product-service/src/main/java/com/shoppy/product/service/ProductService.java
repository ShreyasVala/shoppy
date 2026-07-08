package com.shoppy.product.service;

import com.shoppy.product.dto.ProductRequest;
import com.shoppy.product.dto.ProductResponse;
import com.shoppy.product.exception.NotFoundException;
import com.shoppy.product.model.Product;
import com.shoppy.product.repository.ProductRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class ProductService {

    private final ProductRepository repo;

    public ProductService(ProductRepository repo) { this.repo = repo; }

    public Page<ProductResponse> list(String search, Pageable pageable) {
        Page<Product> page = (search == null || search.isBlank())
                ? repo.findAll(pageable)
                : repo.findByNameContainingIgnoreCase(search, pageable);
        return page.map(ProductResponse::from);
    }

    public ProductResponse get(UUID id) {
        return repo.findById(id).map(ProductResponse::from)
                .orElseThrow(() -> new NotFoundException("Product " + id + " not found"));
    }

    @Transactional
    public ProductResponse create(ProductRequest req) {
        Product p = new Product();
        p.setName(req.name());
        p.setDescription(req.description());
        p.setPrice(req.price());
        return ProductResponse.from(repo.save(p));
    }

    @Transactional
    public ProductResponse update(UUID id, ProductRequest req) {
        Product p = repo.findById(id)
                .orElseThrow(() -> new NotFoundException("Product " + id + " not found"));
        p.setName(req.name());
        p.setDescription(req.description());
        p.setPrice(req.price());
        return ProductResponse.from(p);
    }

    @Transactional
    public void delete(UUID id) {
        if (!repo.existsById(id)) throw new NotFoundException("Product " + id + " not found");
        repo.deleteById(id);
    }
}
