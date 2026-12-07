package com.Marketplace_Management.Catalog.Factories;

import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.Marketplace_Management.Catalog.Constants.ProductStatusEnum;
import com.Marketplace_Management.Catalog.Contracts.IBrandRepository;
import com.Marketplace_Management.Catalog.Contracts.ICategoryRepository;
import com.Marketplace_Management.Catalog.Contracts.IProductAttributeService;
import com.Marketplace_Management.Catalog.Contracts.IProductFactory;
import com.Marketplace_Management.Catalog.Contracts.IProductVariantService;
import com.Marketplace_Management.Catalog.DTOs.Commands.Product.CreateProductCommand;
import com.Marketplace_Management.Catalog.Entities.Brand;
import com.Marketplace_Management.Catalog.Entities.Category;
import com.Marketplace_Management.Catalog.Entities.Product;
import com.Marketplace_Management.Shared.Errors.Exceptions.ResourceNotFoundException;
import com.Marketplace_Management.Shared.Security.SecurityUtils;
import com.Marketplace_Management.Vendor.Contracts.IVendorService;
import com.Marketplace_Management.Vendor.DTOs.Response.VendorResponse;

@Component
public class ProductFactory implements IProductFactory {
    private final IBrandRepository brandRepository;
    private final ICategoryRepository categoryRepository;
    private final IVendorService vendorService;
    private final IProductAttributeService productAttributeService;
    private final IProductVariantService productVariantService;

    public ProductFactory(IBrandRepository brandRepository, ICategoryRepository categoryRepository,
            IVendorService vendorService, IProductAttributeService productAttributeService,
            IProductVariantService productVariantService) {
        this.brandRepository = brandRepository;
        this.categoryRepository = categoryRepository;
        this.vendorService = vendorService;
        this.productAttributeService = productAttributeService;
        this.productVariantService = productVariantService;
    }

    @Override
    public Product create(CreateProductCommand command) throws IOException {
        VendorResponse vendor = command.getVendorId() != null && SecurityUtils.isAdmin()
                ? vendorService.getById(command.getVendorId())
                : vendorService.getByUser(SecurityUtils.currentUserId());
        if (vendor == null) {
            throw new ResourceNotFoundException("Vendor not found");
        }

        Product product = Product.builder()
                .name(command.getName())
                .description(command.getDescription())
                .brand(findBrand(command.getBrandId()))
                .categories(findCategories(command.getCategoryIds()))
                .status(command.getStatus() != null ? command.getStatus() : ProductStatusEnum.PUBLISHED.name())
                .vendorId(vendor.getId())
                .build();
        product.setAttributes(productAttributeService.createAttributes(product, command.getAttributes()));
        product.setVariants(productVariantService.createVariants(product, command.getVariants()));
        return product;
    }

    private Brand findBrand(UUID brandId) {
        return brandRepository.findById(brandId)
                .orElseThrow(() -> new ResourceNotFoundException("Brand not found"));
    }

    private Set<Category> findCategories(List<UUID> categoryIds) {
        Set<Category> categories = new HashSet<>();
        if (categoryIds != null) {
            for (UUID categoryId : categoryIds) {
                categories.add(categoryRepository.findById(categoryId)
                        .orElseThrow(() -> new ResourceNotFoundException("Category not found")));
            }
        }
        return categories;
    }
}
