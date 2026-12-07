package com.Marketplace_Management.Catalog.Factories;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;

import com.Marketplace_Management.Catalog.Contracts.IBrandRepository;
import com.Marketplace_Management.Catalog.Contracts.ICategoryRepository;
import com.Marketplace_Management.Catalog.Contracts.IProductRepository;
import com.Marketplace_Management.Catalog.DTOs.Commands.Product.CreateProductCommand;
import com.Marketplace_Management.Catalog.DTOs.Commands.Product.CreateProductCommand.CreateProductAttributeCommand;
import com.Marketplace_Management.Catalog.DTOs.Commands.Product.CreateProductCommand.CreateProductAttributeValueCommand;
import com.Marketplace_Management.Catalog.DTOs.Commands.Product.CreateProductCommand.CreateProductVariantCommand;
import com.Marketplace_Management.Catalog.Entities.Brand;
import com.Marketplace_Management.Catalog.Services.ProductAttributeService;
import com.Marketplace_Management.Catalog.Services.ProductVariantService;
import com.Marketplace_Management.Shared.Contracts.IFileService;
import com.Marketplace_Management.Shared.Security.SecurityUtils;
import com.Marketplace_Management.Vendor.Contracts.IVendorService;
import com.Marketplace_Management.Vendor.DTOs.Response.VendorResponse;

@ExtendWith(MockitoExtension.class)
class ProductFactoryEntityTest {
    @Mock IBrandRepository brands;
    @Mock IVendorService vendors;
    @Mock IFileService files;

    ProductFactory factory;
    CreateProductCommand command;
    UUID userId = UUID.randomUUID();
    MockMultipartFile icon = new MockMultipartFile("icon", new byte[]{1});
    MockMultipartFile image = new MockMultipartFile("image", new byte[]{2});

    @BeforeEach
    void setup() {
        var variants = new ProductVariantService(files);
        var attributes = new ProductAttributeService(files, mock(IProductRepository.class), variants);
        factory = new ProductFactory(brands, mock(ICategoryRepository.class), vendors, attributes, variants);

        var brand = Brand.builder().id(UUID.randomUUID()).build();
        when(brands.findById(brand.getId())).thenReturn(Optional.of(brand));
        var vendor = new VendorResponse();
        vendor.setId(UUID.randomUUID());
        when(vendors.getByUser(userId)).thenReturn(vendor);
        command = CreateProductCommand.builder().name("Shirt").brandId(brand.getId())
                .attributes(List.of(CreateProductAttributeCommand.builder().code("color").name("Color").icon(icon)
                        .values(List.of(CreateProductAttributeValueCommand.builder().value("Black").build())).build()))
                .variants(List.of(CreateProductVariantCommand.builder().sku("BLACK").images(List.of(image)).build()))
                .build();
    }

    @Test
    void createsAttributesAndVariantsWithTheirOwningReferencesAndUploads() throws IOException {
        when(files.uploadFile(icon, "catalog/product_attributes")).thenReturn("icons/color.png");
        when(files.uploadFile(image, "catalog/product_variants")).thenReturn("images/black.png");

        try (var security = mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::currentUserId).thenReturn(userId);
            var product = factory.create(command);
            var color = product.getAttributes().iterator().next();
            var black = color.getValues().iterator().next();
            var variant = product.getVariants().iterator().next();
            var photo = variant.getImages().getFirst();
            assertSame(product, color.getProduct());
            assertSame(color, black.getProductAttribute());
            assertSame(product, variant.getProduct());
            assertSame(variant, photo.getEntity());
            assertEquals("Black", black.getValue());
            assertEquals("BLACK", variant.getSku());
            assertEquals("icons/color.png", color.getIcon());
            assertEquals("images/black.png", photo.getUrl());
        }
    }

    @Test
    void propagatesUploadFailureToTheTransactionCaller() throws IOException {
        var failure = new IOException("upload failed");
        when(files.uploadFile(icon, "catalog/product_attributes")).thenReturn("icons/color.png");
        when(files.uploadFile(image, "catalog/product_variants")).thenThrow(failure);
        try (var security = mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::currentUserId).thenReturn(userId);
            assertSame(failure, assertThrows(IOException.class, () -> factory.create(command)));
        }
    }
}
