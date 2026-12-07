package com.Marketplace_Management.Catalog.DTOs.Response;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.Marketplace_Management.Shared.Utils.Helpers.UrlHelper;
import com.Marketplace_Management.Vendor.DTOs.Response.VendorResponse;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor // For Jackson deserialization
@JsonPropertyOrder({ "id", "name", "brand", "categories", "attributes", "description", "status", "vendorId", "variants" })
public class ProductResponse {
    private UUID id;
    private String name;
    private BrandResponse brand;
    private List<CategoryResponse> categories;
    private String description;
    private String status;
    private List<Variant> variants;
    /** Owning store; vendor (details) is only filled in on create */
    private UUID vendorId;
    private VendorResponse vendor;
    private Set<Attribute> attributes;

    public ProductResponse withUrl(String url) {
        if (this.getVariants() != null) {
            this.getVariants().forEach(v -> v.withUrl(url));
        }
        if (this.brand != null) {
            this.brand = this.brand.withUrl(url);
        }
        if(this.categories != null) {
            this.categories.forEach(c -> c.withUrl(url));
        }
        return this;
    }

    public ProductResponse withVendor(VendorResponse vendor) {
        this.vendor = vendor;
        return this;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Variant {
        private UUID id;
        private String name;
        private String sku;
        private int stock;
        private double price;
        private Set<Image> images;
        private Set<AttributeValue> attributeValues;

        @Data
        @Builder
        public static class Image {
            private UUID id;
            private String url;
        }

        public Variant withUrl(String url) {
            if (this.images != null) {
                this.images.forEach(image -> image.setUrl(UrlHelper.toPublicUrl(url, image.getUrl())));
            }
            return this;
        }
    }
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Attribute {
        private Long id;  
        private String code;
        private String name;
        private String icon;
        private String description;
        private Set<AttributeValue> values;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AttributeValue {
        private Long id;
        private String value;
    }
}