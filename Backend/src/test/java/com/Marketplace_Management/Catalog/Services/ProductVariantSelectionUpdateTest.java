package com.Marketplace_Management.Catalog.Services;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.ArgumentMatchers.any;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import com.Marketplace_Management.Catalog.Contracts.*;
import com.Marketplace_Management.Catalog.DTOs.Commands.Product.UpdateProductCommand;
import com.Marketplace_Management.Catalog.DTOs.Commands.Product.UpdateProductCommand.UpdateProductAttributeCommand;
import com.Marketplace_Management.Catalog.DTOs.Commands.Product.UpdateProductCommand.UpdateProductAttributeValueCommand;
import com.Marketplace_Management.Catalog.DTOs.Commands.Product.UpdateProductCommand.UpdateProductVariantCommand;
import com.Marketplace_Management.Catalog.Entities.*;
import com.Marketplace_Management.Catalog.Factories.ProductResponseFactory;
import com.Marketplace_Management.Shared.Contracts.*;
import com.Marketplace_Management.Shared.Errors.Exceptions.BadRequestException;
import com.Marketplace_Management.Vendor.Contracts.IVendorService;

@ExtendWith(MockitoExtension.class)
class ProductVariantSelectionUpdateTest {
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
    ProductAttributeValue black;
    ProductAttributeValue white;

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
        product.setBrand(Brand.builder().id(UUID.randomUUID()).name("Brand").build());
        var color = ProductAttribute.builder().id(10L).code("color").name("Color").product(product).build();
        black = ProductAttributeValue.builder().id(11L).value("Black").productAttribute(color).build();
        white = ProductAttributeValue.builder().id(12L).value("White").productAttribute(color).build();
        color.getValues().addAll(List.of(black, white));
        product.getAttributes().add(color);
        variant = ProductVariant.builder().id(UUID.randomUUID()).name("Variant").sku("SKU-1")
                .product(product).images(new ArrayList<>()).build();
        variant.setAttributeValues(new HashSet<>(List.of(black)));
        product.getVariants().add(variant);

        when(productRepository.findById(product.getId())).thenReturn(product);
        when(brandRepository.findById(product.getBrand().getId())).thenReturn(Optional.of(product.getBrand()));
        lenient().when(productRepository.update(product)).thenAnswer(invocation -> {
            // Simulate the generated IDs available on the managed product returned by save/merge.
            var nextId = new AtomicLong(100);
            product.getAttributes().forEach(attribute -> {
                if (attribute.getId() == null) attribute.setId(nextId.incrementAndGet());
                attribute.getValues().forEach(value -> {
                    if (value.getId() == null) value.setId(nextId.incrementAndGet());
                });
            });
            product.getVariants().forEach(current -> {
                if (current.getId() == null) current.setId(UUID.randomUUID());
            });
            return product;
        });
    }

    @Test
    void replacesExistingSelectionsAndKeyWithoutReplacingTheCollection() throws Exception {
        var selections = variant.getAttributeValues();
        var response = service.updateProduct(product.getId(), command(
                variantCommand(variant.getId(), "SKU-1", Map.of("color", "White"))));

        assertSame(selections, variant.getAttributeValues());
        assertEquals(1, selections.size());
        assertSame(white, selections.iterator().next());
        assertEquals("12", variant.getAttributeValuesKey());
        assertEquals(12L, response.getVariants().get(0).getAttributeValues().iterator().next().getId());
    }

    @Test
    void mapsSelectionsForANewVariantAfterItsIdIsGenerated() throws Exception {
        service.updateProduct(product.getId(), command(
                variantCommand(variant.getId(), "SKU-1", null),
                variantCommand(null, "SKU-2", Map.of("color", "White"))));

        var added = product.getVariants().stream().filter(v -> "SKU-2".equals(v.getSku()))
                .findFirst().orElseThrow();
        assertNotNull(added.getId());
        assertSame(white, added.getAttributeValues().iterator().next());
        assertEquals("12", added.getAttributeValuesKey());
        assertSame(black, variant.getAttributeValues().iterator().next());
    }

    @Test
    void buildsTheKeyUsingGeneratedIdsForNewOptionValues() throws Exception {
        var update = command(variantCommand(variant.getId(), "SKU-1",
                Map.of("color", "White", "ram", "8GB")));
        update.setAttributes(List.of(
                UpdateProductAttributeCommand.builder().id(10L).code("color").name("Color").values(List.of(
                        UpdateProductAttributeValueCommand.builder().id(11L).value("Black").build(),
                        UpdateProductAttributeValueCommand.builder().id(12L).value("White").build())).build(),
                UpdateProductAttributeCommand.builder().code("ram").name("RAM").values(List.of(
                        UpdateProductAttributeValueCommand.builder().value("8GB").build())).build()));

        var response = service.updateProduct(product.getId(), update);

        var ram = product.getAttributes().stream().filter(a -> "ram".equals(a.getCode()))
                .findFirst().orElseThrow().getValues().iterator().next();
        assertEquals(102L, ram.getId());
        assertEquals(2, variant.getAttributeValues().size());
        assertTrue(variant.getAttributeValues().stream().anyMatch(value -> value == ram));
        assertEquals("102,12", variant.getAttributeValuesKey());
        assertTrue(response.getVariants().get(0).getAttributeValues().stream().allMatch(v -> v.getId() != null));
    }

    @Test
    void preservesExistingSelectionsWhenTheMappingIsOmitted() throws Exception {
        var selections = variant.getAttributeValues();
        service.updateProduct(product.getId(), command(variantCommand(variant.getId(), "SKU-1", null)));

        assertSame(selections, variant.getAttributeValues());
        assertSame(black, selections.iterator().next());
        assertEquals("11", variant.getAttributeValuesKey());
    }

    @Test
    void clearsSelectionsAndKeyWhenAnEmptyMappingIsProvided() throws Exception {
        var selections = variant.getAttributeValues();
        service.updateProduct(product.getId(), command(variantCommand(variant.getId(), "SKU-1", Map.of())));

        assertSame(selections, variant.getAttributeValues());
        assertTrue(selections.isEmpty());
        assertEquals("", variant.getAttributeValuesKey());
    }

    @Test
    void rejectsAnAttributeCodeOutsideTheProduct() {
        assertThrows(BadRequestException.class, () -> service.updateProduct(product.getId(), command(
                variantCommand(variant.getId(), "SKU-1", Map.of("foreign", "White")))));
        assertSame(black, variant.getAttributeValues().iterator().next());
    }

    @Test
    void rejectsAValueOutsideTheSelectedAttribute() {
        assertThrows(BadRequestException.class, () -> service.updateProduct(product.getId(), command(
                variantCommand(variant.getId(), "SKU-1", Map.of("color", "Unknown")))));
        assertSame(black, variant.getAttributeValues().iterator().next());
    }

    @Test
    void rejectsDeletingAValueWhileItsVariantIsStillPresent() {
        var color = black.getProductAttribute();
        var values = color.getValues();
        var selections = variant.getAttributeValues();
        var update = command();
        update.setVariants(null);
        update.setAttributes(List.of(colorCommand(valueCommand(12L, "White"))));

        assertThrows(BadRequestException.class, () -> service.updateProduct(product.getId(), update));

        assertSame(values, color.getValues());
        assertEquals(2, values.size());
        assertTrue(values.contains(black));
        assertTrue(values.contains(white));
        assertSame(selections, variant.getAttributeValues());
        assertSame(black, selections.iterator().next());
        assertEquals("11", variant.getAttributeValuesKey());
        verify(productRepository, never()).update(any());
    }

    @Test
    void deletesAValueAfterTheRequestRemovesItsVariant() throws Exception {
        var size = ProductAttribute.builder().id(20L).code("size").name("Size").product(product).build();
        var small = ProductAttributeValue.builder().id(21L).value("S").productAttribute(size).build();
        size.getValues().add(small);
        product.getAttributes().add(size);
        variant.setAttributeValues(new HashSet<>(List.of(black, small)));
        var other = ProductVariant.builder().id(UUID.randomUUID()).name("Other").sku("SKU-2")
                .product(product).images(new ArrayList<>()).build();
        other.setAttributeValues(new HashSet<>(List.of(white, small)));
        product.getVariants().add(other);
        var otherSelections = other.getAttributeValues();
        var update = command(variantCommand(other.getId(), "SKU-2", null));
        update.setAttributes(List.of(colorCommand(valueCommand(12L, "White")),
                UpdateProductAttributeCommand.builder().id(20L).code("size").name("Size")
                        .values(List.of(valueCommand(21L, "S"))).build()));

        service.updateProduct(product.getId(), update);

        assertEquals(1, product.getVariants().size());
        assertSame(other, product.getVariants().iterator().next());
        assertFalse(black.getProductAttribute().getValues().contains(black));
        assertSame(otherSelections, other.getAttributeValues());
        assertEquals(2, otherSelections.size());
        assertTrue(otherSelections.stream().anyMatch(value -> value == white));
        assertEquals("12,21", other.getAttributeValuesKey());
    }

    @Test
    void replacesADeletedValueWithANewValueHavingTheSameName() throws Exception {
        var color = black.getProductAttribute();
        var update = command(variantCommand(null, "SKU-NEW", Map.of("color", "Black")));
        update.setAttributes(List.of(colorCommand(valueCommand(null, "Black"), valueCommand(12L, "White"))));
        doAnswer(invocation -> {
            assertEquals(1, color.getValues().size());
            assertSame(white, color.getValues().iterator().next());
            assertTrue(product.getVariants().stream().allMatch(current -> current.getAttributeValues().isEmpty()));
            return null;
        }).when(productRepository).flush();

        service.updateProduct(product.getId(), update);

        var added = product.getVariants().iterator().next();
        assertNotSame(variant, added);
        var replacement = added.getAttributeValues().iterator().next();
        assertNotSame(black, replacement);
        assertEquals(101L, replacement.getId());
        assertEquals("Black", replacement.getValue());
        assertEquals("101", added.getAttributeValuesKey());
        assertFalse(color.getValues().contains(black));
        var order = inOrder(productRepository);
        order.verify(productRepository).findById(product.getId());
        order.verify(productRepository).flush();
        order.verify(productRepository).update(product);
    }

    @Test
    void deletesTheOldValueBeforeRenamingARetainedValueToItsName() throws Exception {
        var color = black.getProductAttribute();
        variant.setAttributeValues(new HashSet<>(List.of(white)));
        var update = command(variantCommand(variant.getId(), "SKU-1", Map.of("color", "Black")));
        update.setAttributes(List.of(colorCommand(valueCommand(12L, "Black"))));
        doAnswer(invocation -> {
            assertFalse(color.getValues().contains(black));
            assertEquals("White", white.getValue());
            assertSame(white, variant.getAttributeValues().iterator().next());
            return null;
        }).when(productRepository).flush();

        service.updateProduct(product.getId(), update);

        assertEquals(1, color.getValues().size());
        assertSame(white, color.getValues().iterator().next());
        assertEquals("Black", white.getValue());
        assertSame(white, variant.getAttributeValues().iterator().next());
        assertEquals("12", variant.getAttributeValuesKey());
    }

    @Test
    void preservesValuesWhenTheValuesListIsOmitted() throws Exception {
        var color = black.getProductAttribute();
        var values = color.getValues();
        var update = command(variantCommand(variant.getId(), "SKU-1", null));
        update.setAttributes(List.of(UpdateProductAttributeCommand.builder().id(10L).code("color")
                .name("Color").build()));

        service.updateProduct(product.getId(), update);

        assertSame(values, color.getValues());
        assertEquals(2, values.size());
        assertSame(black, variant.getAttributeValues().iterator().next());
        assertEquals("11", variant.getAttributeValuesKey());
    }

    @Test
    void removesEveryAttributeAndSelectionWithoutVariantCommands() throws Exception {
        var attributes = product.getAttributes();
        var selections = variant.getAttributeValues();
        var update = command();
        update.setVariants(null);
        update.setAttributes(List.of());

        service.updateProduct(product.getId(), update);

        assertSame(attributes, product.getAttributes());
        assertTrue(attributes.isEmpty());
        assertSame(selections, variant.getAttributeValues());
        assertTrue(selections.isEmpty());
        assertEquals("", variant.getAttributeValuesKey());
    }

    @Test
    void removingAnAttributePreservesOtherOptionsWhenOnlyOneVariantRemains() throws Exception {
        var size = ProductAttribute.builder().id(20L).code("size").name("Size").product(product).build();
        var small = ProductAttributeValue.builder().id(21L).value("S").productAttribute(size).build();
        size.getValues().add(small);
        product.getAttributes().add(size);
        variant.setAttributeValues(new HashSet<>(List.of(black, small)));
        var other = ProductVariant.builder().id(UUID.randomUUID()).name("Other").sku("SKU-2")
                .product(product).images(new ArrayList<>()).build();
        other.setAttributeValues(new HashSet<>(List.of(white, small)));
        product.getVariants().add(other);
        var attributes = product.getAttributes();
        var selections = variant.getAttributeValues();
        var update = command(variantCommand(variant.getId(), "SKU-1", null));
        update.setAttributes(List.of(UpdateProductAttributeCommand.builder().id(20L).code("size").name("Size")
                .values(List.of(valueCommand(21L, "S"))).build()));

        service.updateProduct(product.getId(), update);

        assertSame(attributes, product.getAttributes());
        assertEquals(1, attributes.size());
        assertSame(size, attributes.iterator().next());
        assertSame(selections, variant.getAttributeValues());
        assertEquals(1, selections.size());
        assertSame(small, selections.iterator().next());
        assertEquals("21", variant.getAttributeValuesKey());
        assertEquals(1, product.getVariants().size());
        assertSame(variant, product.getVariants().iterator().next());
    }

    private UpdateProductAttributeCommand colorCommand(UpdateProductAttributeValueCommand... values) {
        return UpdateProductAttributeCommand.builder().id(10L).code("color").name("Color")
                .values(List.of(values)).build();
    }

    private UpdateProductAttributeValueCommand valueCommand(Long id, String value) {
        return UpdateProductAttributeValueCommand.builder().id(id).value(value).build();
    }

    private UpdateProductVariantCommand variantCommand(UUID id, String sku, Map<String, String> selections) {
        return UpdateProductVariantCommand.builder().id(id).name(sku).sku(sku).price(10).stock(1)
                .attributeValues(selections).build();
    }

    private UpdateProductCommand command(UpdateProductVariantCommand... variants) {
        return UpdateProductCommand.builder().name(product.getName()).brandId(product.getBrand().getId())
                .variants(List.of(variants)).build();
    }
}
