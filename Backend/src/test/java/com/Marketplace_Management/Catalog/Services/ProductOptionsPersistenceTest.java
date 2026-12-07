package com.Marketplace_Management.Catalog.Services;

import static org.junit.jupiter.api.Assertions.*;

import java.util.*;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import com.Marketplace_Management.Catalog.DTOs.Commands.Product.UpdateProductCommand;
import com.Marketplace_Management.Catalog.DTOs.Commands.Product.UpdateProductCommand.UpdateProductAttributeCommand;
import com.Marketplace_Management.Catalog.DTOs.Commands.Product.UpdateProductCommand.UpdateProductAttributeValueCommand;
import com.Marketplace_Management.Catalog.Entities.*;

import jakarta.persistence.EntityManager;

// Uses the local PostgreSQL schema and rolls the entire fixture back after the test.
@SpringBootTest(properties = {
        "spring.rabbitmq.listener.simple.auto-startup=false",
        "spring.rabbitmq.listener.direct.auto-startup=false",
        "spring.jpa.hibernate.ddl-auto=none",
        "spring.liquibase.enabled=false",
        "spring.jpa.show-sql=false",
        "debug=false",
        "logging.level.org.springframework=OFF",
        "logging.level.org.hibernate.SQL=OFF"
})
@Transactional
@EnabledIfEnvironmentVariable(named = "RUN_LOCAL_DB_TESTS", matches = "true")
class ProductOptionsPersistenceTest {
    @Autowired EntityManager em;
    @Autowired ProductService service;

    @Test
    void addRemoveAndReplaceOptionsPersistWithoutStaleLinksOrUniqueCodeConflicts() throws Exception {
        Brand brand = Brand.builder().name("Option update test " + UUID.randomUUID()).build();
        em.persist(brand);
        Product product = new Product();
        product.setName("Option update fixture");
        product.setStatus("PUBLISHED");
        product.setAttributes(new HashSet<>());
        product.setVariants(new HashSet<>());
        product.setBrand(brand);
        ProductAttribute color = ProductAttribute.builder().code("color").name("Color").product(product)
                .icon("uploads/test-color.png").build();
        ProductAttributeValue black = ProductAttributeValue.builder().value("Black").productAttribute(color).build();
        color.getValues().add(black);
        product.getAttributes().add(color);
        ProductVariant variant = ProductVariant.builder().name("Test variant").sku("OPTIONS-" + UUID.randomUUID())
                .price(10).stock(1).product(product).images(new ArrayList<>()).build();
        product.getVariants().add(variant);
        em.persist(product);
        em.flush();
        variant.setAttributeValues(new HashSet<>(List.of(black)));
        em.flush();
        UUID productId = product.getId();
        UUID variantId = variant.getId();
        Long colorId = color.getId();
        Long blackId = black.getId();

        service.updateProduct(productId, command(product, variant, List.of(
                attribute(colorId, "color", value(blackId, "Black")),
                attribute(null, "ram", value(null, "8GB"))), Map.of("color", "Black", "ram", "8GB")));
        em.flush();
        em.clear();
        product = em.find(Product.class, productId);
        variant = em.find(ProductVariant.class, variantId);
        assertEquals(2, product.getAttributes().size());
        assertEquals(2, variant.getAttributeValues().size());
        assertTrue(variant.getAttributeValues().stream().anyMatch(v -> v.getId().equals(blackId)));
        assertEquals("uploads/test-color.png", product.getAttributes().stream()
                .filter(a -> a.getId().equals(colorId)).findFirst().orElseThrow().getIcon());

        // Remove the existing color option, then add a new option with the same code.
        service.updateProduct(productId, command(product, variant, List.of(
                attribute(null, "color", value(null, "White"))), Map.of("color", "White")));
        em.flush();
        em.clear();
        product = em.find(Product.class, productId);
        variant = em.find(ProductVariant.class, variantId);
        assertEquals(1, product.getAttributes().size());
        assertNotEquals(colorId, product.getAttributes().iterator().next().getId());
        assertEquals("White", variant.getAttributeValues().iterator().next().getValue());
        assertEquals(1L, ((Number) em.createNativeQuery(
                "SELECT count(*) FROM product_variant_attribute_values WHERE variant_id = :id", Long.class)
                .setParameter("id", variantId).getSingleResult()).longValue());

        service.updateProduct(productId, command(product, variant, List.of(), Map.of()));
        em.flush();
        em.clear();
        assertTrue(em.find(Product.class, productId).getAttributes().isEmpty());
        assertTrue(em.find(ProductVariant.class, variantId).getAttributeValues().isEmpty());
        assertEquals("", em.find(ProductVariant.class, variantId).getAttributeValuesKey());
        assertEquals(0L, ((Number) em.createNativeQuery(
                "SELECT count(*) FROM product_variant_attribute_values WHERE variant_id = :id", Long.class)
                .setParameter("id", variantId).getSingleResult()).longValue());
    }

    private UpdateProductAttributeCommand attribute(Long id, String code, UpdateProductAttributeValueCommand value) {
        return UpdateProductAttributeCommand.builder().id(id).code(code).name(code).values(List.of(value)).build();
    }

    private UpdateProductAttributeValueCommand value(Long id, String value) {
        return UpdateProductAttributeValueCommand.builder().id(id).value(value).build();
    }

    private UpdateProductCommand command(Product product, ProductVariant variant,
            List<UpdateProductAttributeCommand> attributes, Map<String, String> selections) {
        return UpdateProductCommand.builder().name(product.getName()).brandId(product.getBrand().getId())
                .attributes(attributes).variants(List.of(UpdateProductCommand.UpdateProductVariantCommand.builder()
                        .id(variant.getId()).name(variant.getName()).sku(variant.getSku()).price(10).stock(1)
                        .attributeValues(selections).images(List.of()).build())).build();
    }
}
