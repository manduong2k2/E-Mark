package com.Marketplace_Management.Catalog.Services;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import java.util.*;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.*;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import com.Marketplace_Management.Catalog.Contracts.*;
import com.Marketplace_Management.Catalog.DTOs.Commands.Product.UpdateProductCommand;
import com.Marketplace_Management.Catalog.DTOs.Commands.Product.UpdateProductCommand.UpdateProductAttributeCommand;
import com.Marketplace_Management.Catalog.DTOs.Commands.Product.UpdateProductCommand.UpdateProductAttributeValueCommand;
import com.Marketplace_Management.Catalog.Entities.*;
import com.Marketplace_Management.Catalog.Factories.ProductResponseFactory;
import com.Marketplace_Management.Shared.Contracts.*;
import com.Marketplace_Management.Shared.Errors.Exceptions.BadRequestException;
import com.Marketplace_Management.Vendor.Contracts.IVendorService;

@ExtendWith(MockitoExtension.class)
class ProductOptionsUpdateTest {
    @Mock IProductRepository productRepository;
    @Mock IBrandRepository brandRepository;
    @Mock ICategoryRepository categoryRepository;
    @Mock IEventPublisher eventPublisher;
    @Mock IFileService fileService;
    @Mock IVendorService vendorService;
    @Mock IProductFactory productFactory;
    @Spy ProductResponseFactory productResponseFactory;
    ProductService service;
    Product product;
    ProductVariant variant;
    ProductAttribute color;

    @BeforeEach
    void setup() {
        var variantService = new ProductVariantService(fileService);
        var attributeService = new ProductAttributeService(fileService, productRepository, variantService);
        service = new ProductService(productRepository, eventPublisher, vendorService, productFactory,
                brandRepository, categoryRepository, productResponseFactory, attributeService, variantService);
        ReflectionTestUtils.setField(service, "baseUrl", "http://api");
        product = new Product();
        product.setId(UUID.randomUUID());
        product.setName("Product");
        product.setStatus("PUBLISHED");
        product.setAttributes(new HashSet<>());
        product.setVariants(new HashSet<>());
        product.setBrand(Brand.builder().id(UUID.randomUUID()).name("Apple").build());
        color = ProductAttribute.builder().id(10L).code("color").name("Color")
                .icon("uploads/color.png").product(product).build();
        var black = ProductAttributeValue.builder().id(11L).value("Black").productAttribute(color).build();
        color.getValues().add(black);
        product.getAttributes().add(color);
        variant = ProductVariant.builder().id(UUID.randomUUID()).name("Variant").sku("SKU")
                .product(product).images(new ArrayList<>()).build();
        variant.setAttributeValues(new HashSet<>(List.of(black)));
        product.getVariants().add(variant);
        when(productRepository.findById(product.getId())).thenReturn(product);
        when(brandRepository.findById(product.getBrand().getId())).thenReturn(Optional.of(product.getBrand()));
    }

    void persist() {
        var ids = new AtomicLong(100);
        when(productRepository.update(product)).thenAnswer(invocation -> {
            product.getAttributes().forEach(attribute -> {
                if (attribute.getId() == null) attribute.setId(ids.incrementAndGet());
                attribute.getValues().forEach(value -> {
                    if (value.getId() == null) value.setId(ids.incrementAndGet());
                });
            });
            return product;
        });
    }

    UpdateProductAttributeCommand attribute(Long id, String code, UpdateProductAttributeValueCommand... values) {
        return UpdateProductAttributeCommand.builder().id(id).code(code).name(code).values(List.of(values)).build();
    }

    UpdateProductAttributeValueCommand value(Long id, String text) {
        return UpdateProductAttributeValueCommand.builder().id(id).value(text).build();
    }

    UpdateProductCommand command(List<UpdateProductAttributeCommand> attributes, Map<String, String> selections) {
        return UpdateProductCommand.builder().name(product.getName()).brandId(product.getBrand().getId())
                .attributes(attributes).variants(List.of(UpdateProductCommand.UpdateProductVariantCommand.builder()
                        .id(variant.getId()).name(variant.getName()).sku(variant.getSku()).price(10).stock(2)
                        .attributeValues(selections).build())).build();
    }

    @Test
    void addOptionPreservesExistingIdsAndIconAndRebuildsSelections() throws Exception {
        persist();
        var attributes = product.getAttributes();
        var selections = variant.getAttributeValues();
        service.updateProduct(product.getId(), command(List.of(
                attribute(10L, "color", value(11L, "Black")),
                attribute(null, "ram", value(null, "8GB"))), Map.of("color", "Black", "ram", "8GB")));
        assertSame(attributes, product.getAttributes());
        assertSame(selections, variant.getAttributeValues());
        assertSame(color, product.getAttributes().stream().filter(a -> a.getId().equals(10L)).findFirst().orElseThrow());
        assertEquals("uploads/color.png", color.getIcon());
        assertEquals(2, selections.size());
        assertEquals("102,11", variant.getAttributeValuesKey());
        assertTrue(selections.stream().allMatch(v -> v.getProductAttribute().getProduct() == product));
        verifyNoInteractions(fileService);
    }

    @Test
    void removeOptionAndReplaceItWithTheSameCodeDoesNotReuseOldValues() throws Exception {
        persist();
        service.updateProduct(product.getId(), command(List.of(
                attribute(null, "color", value(null, "White"))), Map.of("color", "White")));
        assertFalse(product.getAttributes().contains(color));
        assertEquals("White", variant.getAttributeValues().iterator().next().getValue());
        assertEquals("102", variant.getAttributeValuesKey());
        var order = inOrder(productRepository);
        order.verify(productRepository).findById(product.getId());
        order.verify(productRepository, times(2)).flush();
        order.verify(productRepository).save(product);
    }

    @Test
    void removeEveryOptionClearsVariantLinksAndKeys() throws Exception {
        when(productRepository.update(product)).thenReturn(product);
        service.updateProduct(product.getId(), command(List.of(), null));
        assertTrue(product.getAttributes().isEmpty());
        assertTrue(variant.getAttributeValues().isEmpty());
        assertEquals("", variant.getAttributeValuesKey());
    }

    @Test
    void addValueAndRemoveOldValueMapsToTheNewPersistedId() throws Exception {
        persist();
        service.updateProduct(product.getId(), command(List.of(
                attribute(10L, "color", value(null, "White"))), Map.of("color", "White")));
        assertSame(color, product.getAttributes().iterator().next());
        assertEquals(1, color.getValues().size());
        assertEquals("White", color.getValues().iterator().next().getValue());
        assertEquals("101", variant.getAttributeValuesKey());
    }

    @Test
    void rejectForeignOptionAndValueIdsBeforePersistingChanges() {
        persist();
        assertThrows(BadRequestException.class, () -> service.updateProduct(product.getId(), command(
                List.of(attribute(999L, "color", value(null, "Black"))), Map.of("color", "Black"))));
        assertThrows(BadRequestException.class, () -> service.updateProduct(product.getId(), command(
                List.of(attribute(10L, "color", value(999L, "Black"))), Map.of("color", "Black"))));
        verify(productRepository, never()).save(any());
        verify(productRepository, never()).flush();
    }

    @Test
    void rejectIncompleteVariantSelections() {
        persist();
        assertThrows(BadRequestException.class, () -> service.updateProduct(product.getId(), command(List.of(
                attribute(10L, "color", value(11L, "Black")),
                attribute(null, "ram", value(null, "8GB"))), Map.of("color", "Black"))));
        verify(productRepository, never()).update(any());
    }

    @Test
    void removeExistingIconOnlyWhenExplicitlyRequested() throws Exception {
        persist();
        var update = attribute(10L, "color", value(11L, "Black"));
        update.setRemoveIcon(true);
        service.updateProduct(product.getId(), command(List.of(update), Map.of("color", "Black")));
        assertNull(color.getIcon());
    }

    @Test
    void rejectOptionSnapshotWithoutVariantsBeforeClearingExistingSelections() {
        persist();
        var update = UpdateProductCommand.builder().name(product.getName()).brandId(product.getBrand().getId())
                .attributes(List.of()).build();
        assertThrows(BadRequestException.class, () -> service.updateProduct(product.getId(), update));
        update.setVariants(List.of());
        assertThrows(BadRequestException.class, () -> service.updateProduct(product.getId(), update));
        assertEquals(1, variant.getAttributeValues().size());
        verify(productRepository, never()).save(any());
        verify(productRepository, never()).flush();
    }
}
