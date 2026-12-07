package com.Marketplace_Management.Catalog.Factories;

import org.springframework.stereotype.Component;

import com.Marketplace_Management.Catalog.DTOs.Response.BrandResponse;
import com.Marketplace_Management.Catalog.DTOs.Response.CategoryResponse;
import com.Marketplace_Management.Catalog.DTOs.Response.ProductResponse;
import com.Marketplace_Management.Catalog.Entities.Product;

@Component
public class ProductResponseFactory {
    public ProductResponse create(Product product, boolean includeVariants) {
        if (product == null) {
            return null;
        }

        return ProductResponse.builder()
                .id(product.getId())
                .name(product.getName())
                .brand(product.getBrand() != null ? new BrandResponse(product.getBrand()) : null)
                .categories(product.getCategories() != null
                        ? product.getCategories().stream().map(category -> new CategoryResponse(category)).toList()
                        : null)
                .description(product.getDescription())
                .attributes(product.getAttributes() != null
                        ? product.getAttributes().stream().map(attribute -> ProductResponse.Attribute.builder()
                                .id(attribute.getId())
                                .code(attribute.getCode())
                                .name(attribute.getName())
                                .icon(attribute.getIcon())
                                .values(attribute.getValues() != null ? 
                                        attribute.getValues().stream().map(value -> ProductResponse.AttributeValue.builder()
                                                .id(value.getId())
                                                .value(value.getValue())
                                                .build()).collect(java.util.stream.Collectors.toSet()) : null)
                                .description(attribute.getDescription())
                                .build()).collect(java.util.stream.Collectors.toSet()) : null)
                .status(product.getStatus())
                .vendorId(product.getVendorId())
                .variants(includeVariants && product.getVariants() != null ? product.getVariants().stream().map(variant -> ProductResponse.Variant.builder()
                        .id(variant.getId())
                        .name(variant.getName())
                        .sku(variant.getSku())
                        .stock(variant.getStock())
                        .price(variant.getPrice())
                        .images(variant.getImages() != null
                                ? variant.getImages().stream()
                                        .map(image -> ProductResponse.Variant.Image.builder().id(image.getId()).url(image.getUrl()).build())
                                        .collect(java.util.stream.Collectors.toSet())
                                : null)
                        .attributeValues(variant.getAttributeValues() != null ? 
                                variant.getAttributeValues().stream().map(attributeValue -> ProductResponse.AttributeValue.builder()
                                        .id(attributeValue.getId())
                                        .value(attributeValue.getValue())
                                        .build()).collect(java.util.stream.Collectors.toSet()) : null)
                        .build()).toList() : null)
                .build();
    }
}
