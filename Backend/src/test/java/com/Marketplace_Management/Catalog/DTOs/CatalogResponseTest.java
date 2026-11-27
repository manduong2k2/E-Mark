package com.Marketplace_Management.Catalog.DTOs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.Marketplace_Management.Catalog.DTOs.Response.ProductVariantResponse;
import com.Marketplace_Management.Catalog.Entities.Brand;
import com.Marketplace_Management.Catalog.Entities.Category;
import com.Marketplace_Management.Catalog.Entities.Product;
import com.Marketplace_Management.Catalog.Entities.ProductVariant;
import com.Marketplace_Management.Catalog.Factories.ProductResponseFactory;
import com.Marketplace_Management.Shared.Entities.File;

import tools.jackson.databind.json.JsonMapper;

class CatalogResponseTest {
    private final ProductResponseFactory responseFactory = new ProductResponseFactory();

    @Test
    void responsesSerializeDtosWithoutTraversingEntityBackReferences() {
        Product product = new Product();
        product.setId(UUID.randomUUID());
        product.setName("Product");
        product.setBrand(Brand.builder().id(UUID.randomUUID()).name("Brand").image("uploads/brand.png").build());
        product.setCategories(new HashSet<>());
        Category parent = Category.builder().id(UUID.randomUUID()).name("Parent").build();
        Category child = Category.builder().id(UUID.randomUUID()).name("Child").parent(parent).build();
        parent.getChildren().add(child);
        product.getCategories().add(parent);
        product.setVariants(new HashSet<>());
        ProductVariant variant = ProductVariant.builder().id(UUID.randomUUID()).name("Variant")
                .price(12.5).stock(3).product(product).images(new ArrayList<>()).build();
        variant.getImages().add(new File(UUID.randomUUID(), "uploads/variant.png", variant));
        product.getVariants().add(variant);
        JsonMapper mapper = JsonMapper.builder().build();

        var detail = mapper.valueToTree(responseFactory.create(product, true).withUrl("http://api"));
        assertEquals(product.getId().toString(), detail.path("id").asString());
        assertEquals("http://api/uploads/brand.png", detail.path("brand").path("image").asString());
        assertEquals(12.5, detail.path("variants").path(0).path("price").asDouble());
        assertEquals("http://api/uploads/variant.png", detail.path("variants").path(0).path("images").path(0).path("url").asString());
        assertEquals(parent.getId().toString(), detail.path("categories").path(0).path("children").path(0).path("parentId").asString());
        assertFalse(detail.path("variants").path(0).has("product"));
        assertFalse(detail.path("variants").path(0).path("images").path(0).has("entity"));

        var variantDetail = mapper.valueToTree(new ProductVariantResponse(variant).withUrl("http://api"));
        assertEquals("http://api/uploads/variant.png", variantDetail.path("images").path(0).asString());
        assertEquals(product.getId().toString(), variantDetail.path("product").path("id").asString());
        assertEquals(product.getName(), variantDetail.path("product").path("name").asString());
        assertEquals("http://api/uploads/brand.png", variantDetail.path("product").path("brand").path("image").asString());
        assertEquals(parent.getId().toString(), variantDetail.path("product").path("categories").path(0).path("children").path(0).path("parentId").asString());
        assertTrue(variantDetail.path("product").path("variants").isNull());
        assertFalse(variantDetail.path("product").path("categories").path(0).has("parent"));
        assertEquals("uploads/variant.png", variant.getImages().get(0).getUrl());
        assertEquals("uploads/brand.png", product.getBrand().getImage());
    }

    @Test
    void factoryCanExcludeVariantsWithoutChangingTheProduct() {
        Product product = Product.builder().id(UUID.randomUUID()).name("Product")
                .description("Description").status("PUBLISHED").vendorId(UUID.randomUUID()).build();
        ProductVariant variant = ProductVariant.builder().id(UUID.randomUUID()).name("Variant")
                .product(product).build();
        product.getVariants().add(variant);

        var response = responseFactory.create(product, false);

        assertEquals(product.getId(), response.getId());
        assertEquals(product.getDescription(), response.getDescription());
        assertEquals(product.getStatus(), response.getStatus());
        assertEquals(product.getVendorId(), response.getVendorId());
        assertNull(response.getVariants());
        assertEquals(1, product.getVariants().size());
        assertSame(variant, product.getVariants().iterator().next());
    }

    @Test
    void factoryHandlesMissingProductAndOptionalRelations() {
        assertNull(responseFactory.create(null, true));

        Product product = Product.builder().id(UUID.randomUUID()).name("Product")
                .brand(null).categories(null).variants(null).build();
        var response = responseFactory.create(product, true).withUrl("http://api");

        assertEquals(product.getId(), response.getId());
        assertNull(response.getBrand());
        assertNull(response.getCategories());
        assertNull(response.getVariants());
    }

    @Test
    void variantResponseHandlesMissingVariantAndOptionalRelations() {
        var empty = new ProductVariantResponse((ProductVariant) null).withUrl("http://api");
        assertNull(empty.getId());
        assertNull(empty.getProduct());
        assertNull(empty.getImages());

        ProductVariant variant = ProductVariant.builder().id(UUID.randomUUID()).name("Variant")
                .product(null).images(null).build();
        var response = new ProductVariantResponse(variant).withUrl("http://api");

        assertEquals(variant.getId(), response.getId());
        assertNull(response.getProduct());
        assertNull(response.getImages());

        Product product = Product.builder().id(UUID.randomUUID()).name("Product")
                .brand(null).categories(null).build();
        variant.setProduct(product);
        var nestedProduct = new ProductVariantResponse(variant).withUrl("http://api").getProduct();

        assertEquals(product.getId(), nestedProduct.getId());
        assertNull(nestedProduct.getBrand());
        assertNull(nestedProduct.getCategories());
        assertNull(nestedProduct.getVariants());
    }
}
