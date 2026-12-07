package com.Marketplace_Management.Catalog.Services;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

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
import com.Marketplace_Management.Catalog.DTOs.Commands.Product.UpdateProductCommand.UpdateProductVariantCommand;
import com.Marketplace_Management.Catalog.Entities.*;
import com.Marketplace_Management.Catalog.Factories.ProductResponseFactory;
import com.Marketplace_Management.Shared.Contracts.*;
import com.Marketplace_Management.Shared.Errors.Exceptions.BadRequestException;
import com.Marketplace_Management.Vendor.Contracts.IVendorService;

@ExtendWith(MockitoExtension.class)
class ProductAttributeRemovalGuardTest {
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
    ProductAttribute color;
    ProductAttribute size;
    ProductVariant first;
    ProductVariant second;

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
        product.setBrand(Brand.builder().id(UUID.randomUUID()).name("Brand").build());
        product.setAttributes(new HashSet<>());
        product.setVariants(new HashSet<>());
        color = ProductAttribute.builder().id(10L).code("color").name("Color").product(product).build();
        size = ProductAttribute.builder().id(20L).code("size").name("Size").product(product).build();
        var black = ProductAttributeValue.builder().id(11L).value("Black").productAttribute(color).build();
        var white = ProductAttributeValue.builder().id(12L).value("White").productAttribute(color).build();
        var small = ProductAttributeValue.builder().id(21L).value("S").productAttribute(size).build();
        color.getValues().addAll(List.of(black, white));
        size.getValues().add(small);
        product.getAttributes().addAll(List.of(color, size));
        first = ProductVariant.builder().id(UUID.randomUUID()).name("First").sku("SKU-1")
                .product(product).images(new ArrayList<>()).build();
        second = ProductVariant.builder().id(UUID.randomUUID()).name("Second").sku("SKU-2")
                .product(product).images(new ArrayList<>()).build();
        first.setAttributeValues(new HashSet<>(List.of(black, small)));
        second.setAttributeValues(new HashSet<>(List.of(white, small)));
        product.getVariants().addAll(List.of(first, second));
        when(productRepository.findById(product.getId())).thenReturn(product);
        when(brandRepository.findById(product.getBrand().getId())).thenReturn(Optional.of(product.getBrand()));
        when(productRepository.update(product)).thenReturn(product);
    }

    @Test
    void rejectsDeletingAnAttributeWhenRemainingCombinationsDuplicate() {
        var error = assertThrows(BadRequestException.class, () -> service.updateProduct(product.getId(), command(
                List.of(attribute(size)))));

        assertEquals("Each variant must have a unique option combination", error.getMessage());
        assertEquals(2, product.getVariants().size());
        verifyNoInteractions(fileService, eventPublisher);
    }

    @Test
    void rejectsDeletingEveryAttributeWhenMultipleVariantsWouldHaveEmptyCombinations() {
        assertThrows(BadRequestException.class, () -> service.updateProduct(product.getId(), command(List.of())));

        assertEquals(2, product.getVariants().size());
        verifyNoInteractions(eventPublisher);
    }

    @Test
    void permitsEditingAttributesWhenNoAttributeIsRemoved() throws Exception {
        var updateColor = attribute(color);
        updateColor.setName("Updated color");

        service.updateProduct(product.getId(), command(List.of(updateColor, attribute(size))));

        assertEquals("Updated color", color.getName());
        assertEquals(2, product.getAttributes().size());
        assertEquals(2, product.getVariants().size());
        assertEquals("11,21", first.getAttributeValuesKey());
        assertEquals("12,21", second.getAttributeValuesKey());
        verify(productRepository).update(product);
    }

    @Test
    void permitsDeletingAttributesWhenNoVariantsRemain() throws Exception {
        product.getVariants().clear();

        service.updateProduct(product.getId(), command(List.of()));

        assertTrue(product.getAttributes().isEmpty());
        assertTrue(product.getVariants().isEmpty());
        verify(productRepository).update(product);
    }

    @Test
    void permitsDeletingAnAttributeUsedByMultipleVariantsWhenRemainingCombinationsAreUnique() throws Exception {
        service.updateProduct(product.getId(), command(List.of(attribute(color))));

        assertEquals(2, product.getVariants().size());
        assertEquals(1, product.getAttributes().size());
        assertSame(color, product.getAttributes().iterator().next());
        assertEquals("11", first.getAttributeValuesKey());
        assertEquals("12", second.getAttributeValuesKey());
        verify(productRepository).update(product);
    }

    @Test
    void permitsDeletingAnUnusedAttributeFromAProductWithMultipleVariants() throws Exception {
        var material = ProductAttribute.builder().id(30L).code("material").name("Material").product(product).build();
        material.getValues().add(ProductAttributeValue.builder().id(31L).value("Cotton")
                .productAttribute(material).build());
        product.getAttributes().add(material);
        service.updateProduct(product.getId(), command(List.of(attribute(color), attribute(size))));

        assertFalse(product.getAttributes().contains(material));
        assertEquals(2, product.getAttributes().size());
        assertEquals(2, product.getVariants().size());
        assertEquals("11,21", first.getAttributeValuesKey());
        assertEquals("12,21", second.getAttributeValuesKey());
    }

    @Test
    void permitsDeletingAnAttributeWhenOnlyOneVariantRemains() throws Exception {
        product.getVariants().remove(second);

        service.updateProduct(product.getId(), command(List.of(attribute(size))));

        assertFalse(product.getAttributes().contains(color));
        assertEquals("21", first.getAttributeValuesKey());
        assertEquals(1, product.getVariants().size());
    }

    @Test
    void rejectsDeletingSizeUntilTheFrontendRemovesOneWhiteVariant() {
        setupFourVariantExample();

        assertThrows(BadRequestException.class,
                () -> service.updateProduct(product.getId(), command(List.of(attribute(color)))));

        assertEquals(4, product.getVariants().size());
        verifyNoInteractions(eventPublisher);
    }

    @Test
    void permitsDeletingSizeAfterTheFrontendRemovesOneWhiteVariant() throws Exception {
        var remaining = setupFourVariantExample();
        var update = command(List.of(attribute(color)));
        update.setVariants(remaining.stream().map(this::variantCommand).toList());

        service.updateProduct(product.getId(), update);

        assertEquals(3, product.getVariants().size());
        assertEquals(1, product.getAttributes().size());
        assertSame(color, product.getAttributes().iterator().next());
        assertEquals(new HashSet<>(List.of("11", "12", "13")), product.getVariants().stream()
                .map(ProductVariant::getAttributeValuesKey).collect(java.util.stream.Collectors.toSet()));
    }

    @Test
    void rejectsAProvidedMappingThatDuplicatesAnOmittedMapping() {
        var update = command(List.of(attribute(color), attribute(size)));
        var changed = variantCommand(first);
        changed.setAttributeValues(Map.of("color", "White", "size", "S"));
        update.setVariants(List.of(changed, variantCommand(second)));

        assertThrows(BadRequestException.class, () -> service.updateProduct(product.getId(), update));

        assertEquals(2, product.getVariants().size());
        verifyNoInteractions(eventPublisher);
    }

    private List<ProductVariant> setupFourVariantExample() {
        var black = color.getValues().stream().filter(value -> "Black".equals(value.getValue())).findFirst().orElseThrow();
        var white = color.getValues().stream().filter(value -> "White".equals(value.getValue())).findFirst().orElseThrow();
        var blue = ProductAttributeValue.builder().id(13L).value("Blue").productAttribute(color).build();
        color.getValues().add(blue);
        var medium = ProductAttributeValue.builder().id(22L).value("M").productAttribute(size).build();
        var large = ProductAttributeValue.builder().id(23L).value("L").productAttribute(size).build();
        size.getValues().addAll(List.of(medium, large));
        first.setAttributeValues(new HashSet<>(List.of(black, size.getValues().stream()
                .filter(value -> value.getId().equals(21L)).findFirst().orElseThrow())));
        second.setAttributeValues(new HashSet<>(List.of(white, large)));
        var blueMedium = ProductVariant.builder().id(UUID.randomUUID()).name("Blue M").sku("SKU-BLUE-M")
                .product(product).images(new ArrayList<>()).build();
        blueMedium.setAttributeValues(new HashSet<>(List.of(blue, medium)));
        var whiteMedium = ProductVariant.builder().id(UUID.randomUUID()).name("White M").sku("SKU-WHITE-M")
                .product(product).images(new ArrayList<>()).build();
        whiteMedium.setAttributeValues(new HashSet<>(List.of(white, medium)));
        product.getVariants().addAll(List.of(blueMedium, whiteMedium));
        return List.of(first, blueMedium, second);
    }

    private UpdateProductVariantCommand variantCommand(ProductVariant variant) {
        return UpdateProductVariantCommand.builder().id(variant.getId()).name(variant.getName()).sku(variant.getSku())
                .price(10).stock(1).build();
    }

    private UpdateProductAttributeCommand attribute(ProductAttribute attribute) {
        return UpdateProductAttributeCommand.builder().id(attribute.getId()).code(attribute.getCode())
                .name(attribute.getName()).build();
    }

    private UpdateProductCommand command(List<UpdateProductAttributeCommand> attributes) {
        return UpdateProductCommand.builder().name(product.getName()).brandId(product.getBrand().getId())
                .attributes(attributes).build();
    }
}
