package com.Marketplace_Management.Catalog.Services;

import java.io.IOException;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.Marketplace_Management.Catalog.Constants.ProductStatusEnum;
import com.Marketplace_Management.Catalog.Contracts.IBrandRepository;
import com.Marketplace_Management.Catalog.Contracts.ICategoryRepository;
import com.Marketplace_Management.Catalog.Contracts.IProductAttributeService;
import com.Marketplace_Management.Catalog.Contracts.IProductFactory;
import com.Marketplace_Management.Catalog.Contracts.IProductRepository;
import com.Marketplace_Management.Catalog.Contracts.IProductService;
import com.Marketplace_Management.Catalog.Contracts.IProductVariantService;
import com.Marketplace_Management.Catalog.DTOs.Commands.Product.CreateProductCommand;
import com.Marketplace_Management.Catalog.DTOs.Commands.Product.GetListProductCommand;
import com.Marketplace_Management.Catalog.DTOs.Commands.Product.UpdateProductCommand;
import com.Marketplace_Management.Catalog.DTOs.Response.ProductResponse;
import com.Marketplace_Management.Catalog.DTOs.Response.ProductShortResponse;
import com.Marketplace_Management.Catalog.DTOs.Response.ProductVariantResponse;
import com.Marketplace_Management.Catalog.Entities.Category;
import com.Marketplace_Management.Catalog.Entities.Product;
import com.Marketplace_Management.Catalog.Entities.ProductVariant;
import com.Marketplace_Management.Catalog.Events.ProductArchivedEvent;
import com.Marketplace_Management.Catalog.Events.ProductDeletedEvent;
import com.Marketplace_Management.Catalog.Factories.ProductResponseFactory;
import com.Marketplace_Management.Shared.Configuration.RabbitMqQueues.ProductQueueConfig;
import com.Marketplace_Management.Shared.Contracts.IEventPublisher;
import com.Marketplace_Management.Shared.DTOs.Responses.PaginatedResponse;
import com.Marketplace_Management.Shared.Errors.Exceptions.ResourceNotFoundException;
import com.Marketplace_Management.Shared.Events.EventOptions;
import com.Marketplace_Management.Shared.Security.SecurityUtils;
import com.Marketplace_Management.Vendor.Contracts.IVendorService;
import com.Marketplace_Management.Vendor.DTOs.Response.VendorResponse;

@Service
public class ProductService implements IProductService {
    private final IProductRepository productRepository;
    private final IBrandRepository brandRepository;
    private final ICategoryRepository categoryRepository;
    private final IEventPublisher eventPublisher;
    private final IVendorService vendorService;
    private final IProductFactory productFactory;
    private final ProductResponseFactory productResponseFactory;
    private final IProductAttributeService productAttributeService;
    private final IProductVariantService productVariantService;

    @Value("${spring.application.base-url}")
    private String baseUrl;

    public ProductService(IProductRepository productRepository, IEventPublisher eventPublisher,
            IVendorService vendorService, IProductFactory productFactory,
            IBrandRepository brandRepository, ICategoryRepository categoryRepository,
            ProductResponseFactory productResponseFactory, IProductAttributeService productAttributeService,
            IProductVariantService productVariantService) {
        this.productRepository = productRepository;
        this.brandRepository = brandRepository;
        this.categoryRepository = categoryRepository;
        this.eventPublisher = eventPublisher;
        this.vendorService = vendorService;
        this.productFactory = productFactory;
        this.productResponseFactory = productResponseFactory;
        this.productAttributeService = productAttributeService;
        this.productVariantService = productVariantService;
    }

    // @Cacheable(value = "products", key = "#command.page + '_' + #command.size +
    // '_' + #command.search + '_' + #command.categoryIds + '_' + #command.brandId")
    @Override
    @Transactional(readOnly = true)
    public PaginatedResponse<ProductShortResponse> getAll(GetListProductCommand command) {

        return productRepository.findAll(command).map(product -> product.withUrl(baseUrl));
    }

    @Override
    @Transactional(readOnly = true)
    @Cacheable(value = "product", key = "#productId")
    public ProductResponse getById(UUID productId) {
        Product product = productRepository.findById(productId);

        if (product == null) {
            throw new ResourceNotFoundException("Product not found");
        }

        ProductResponse response = this.productResponseFactory.create(product, true).withUrl(baseUrl);
        VendorResponse vendor = vendorService.getById(product.getVendorId());
        response.setVendor(vendor);

        return response;
    }

    @Override
    @Transactional(rollbackFor = IOException.class)
    public ProductResponse createProduct(CreateProductCommand command) throws IOException {

        VendorResponse vendor = command.getVendorId() != null && SecurityUtils.isAdmin()
                ? vendorService.getById(command.getVendorId())
                : vendorService.getByUser(SecurityUtils.currentUserId());
        if (vendor == null) {
            throw new ResourceNotFoundException("Vendor not found");
        }

        Product product = productFactory.create(command);

        Product persistedProduct = productRepository.save(product);

        productVariantService.bindCreatedAttributeValues(persistedProduct, command.getVariants());

        Product savedProduct = productRepository.save(persistedProduct);

        return this.productResponseFactory.create(savedProduct, true).withUrl(baseUrl).withVendor(vendor);
    }

    @Override
    @Transactional(rollbackFor = IOException.class)
    @CacheEvict(value = "product", key = "#productId")
    public ProductResponse updateProduct(UUID productId, UpdateProductCommand command) throws IOException {
        Product product = productRepository.findById(productId);
        if (product == null) {
            throw new ResourceNotFoundException("Product not found");
        }

        updateProductDetails(product, command);
        updateCategories(product, command.getCategoryIds());

        if (command.getVariants() != null) {
            productVariantService.updateVariants(product, command.getVariants());
        }

        if (command.getAttributes() != null) {
            productAttributeService.updateAttributes(product, command.getAttributes());
        }

        Product savedProduct = productRepository.update(product);

        if (command.getVariants() != null) {
            // New attribute values need their generated IDs before rebuilding variant keys.
            productVariantService.updateVariantAttributeValues(savedProduct, command.getVariants());
        }
        productVariantService.validateUniqueVariantCombinations(savedProduct);

        if ("ARCHIVED".equals(product.getStatus())) {
            eventPublisher.publish(
                    new ProductArchivedEvent(product.getId()),
                    new EventOptions(ProductQueueConfig.PRODUCT_ARCHIVED_QUEUE, false));
        }

        return this.productResponseFactory.create(savedProduct, true).withUrl(baseUrl);
    }

    @Override
    @Transactional
    @CacheEvict(value = "product", key = "#productId")
    public void deleteProduct(UUID productId) {
        productRepository.delete(productId);
        ProductDeletedEvent event = new ProductDeletedEvent(productId);
        eventPublisher.publish(event, new EventOptions(ProductQueueConfig.PRODUCT_DELETED_QUEUE, false));
    }

    @Override
    public List<String> getAllStatus() {
        return Arrays.stream(ProductStatusEnum.values()).map(ProductStatusEnum::name).collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public ProductVariantResponse getProductVariant(UUID productVariantId) {
        ProductVariant productVariant = productRepository.findVariantById(productVariantId);
        return productVariant != null ? new ProductVariantResponse(productVariant).withUrl(baseUrl) : null;
    }

    // region Product update

    private void updateProductDetails(Product product, UpdateProductCommand command) {
        product.setName(command.getName());
        product.setDescription(command.getDescription());
        product.setBrand(brandRepository.findById(command.getBrandId())
                .orElseThrow(() -> new ResourceNotFoundException("Brand not found")));
        if (command.getStatus() != null) {
            product.setStatus(command.getStatus());
        }
    }

    private void updateCategories(Product product, List<UUID> categoryIds) {
        Set<Category> categories = categoryIds == null || categoryIds.isEmpty()
                ? new HashSet<>()
                : new HashSet<>(categoryRepository.findByIds(categoryIds));

        if (product.getCategories() == null) {
            product.setCategories(categories);
        } else {
            product.getCategories().clear();
            product.getCategories().addAll(categories);
        }
    }

    // endregion

}
