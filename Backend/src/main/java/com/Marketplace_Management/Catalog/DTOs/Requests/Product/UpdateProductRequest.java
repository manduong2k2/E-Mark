package com.Marketplace_Management.Catalog.DTOs.Requests.Product;

import java.util.List;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.web.multipart.MultipartFile;

import com.Marketplace_Management.Catalog.Constants.ProductStatusEnum;
import com.Marketplace_Management.Catalog.DTOs.Commands.Product.UpdateProductCommand;
import com.Marketplace_Management.Shared.Annotation.Rules.Distinct;
import com.Marketplace_Management.Shared.Annotation.Rules.Exist;
import com.Marketplace_Management.Shared.Annotation.Rules.In;
import com.Marketplace_Management.Shared.Annotation.Rules.Unique;
import com.Marketplace_Management.Shared.Annotation.Rules.Uuid;

import jakarta.annotation.Nullable;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class UpdateProductRequest {
    @NotBlank(message = "Product name is required")
    @Size(min = 1, max = 100, message = "Product name must be between 1 and 100 characters")
    private String name;

    @NotNull(message = "Brand ID is required")
    @Exist(table = "brands", column = "id", message = "Brand not found", type = UUID.class)
    @Uuid
    private String brandId;

    @Nullable
    @Size(max = 500, message = "Description must be less than 500 characters")
    private String description;

    @Nullable
    @Distinct(message = "Each category ID must be unique")
    private List<@Exist(table = "categories", column = "id", message = "Category not found", type = UUID.class) @Uuid String> categoryIds;

    @In(enumClass = ProductStatusEnum.class, message = "Invalid product status")
    private String status;

    private List<@Valid UpdateProductVariantRequest> variants;

    // Distinguishes removing every option from older clients that omit options.
    private boolean replaceAttributes;

    @Distinct(field = "code", message = "Each option code must be unique")
    private List<@Valid UpdateProductAttributeRequest> attributes;

    @AssertTrue(message = "Each variant must have a unique option combination")
    public boolean isUniqueVariantAttributeValues() {
        if (variants == null) {
            return true;
        }

        Set<Map<String, String>> combinations = new HashSet<>();
        for (var variant : variants) {
            if (variant == null || variant.getAttributeValues() == null || variant.getAttributeValues().isEmpty()) {
                continue;
            }
            if (!combinations.add(variant.getAttributeValues())) {
                return false;
            }
        }
        return true;
    }

    @Data
    public static class UpdateProductAttributeRequest {
        @Positive
        private Long id;

        @NotBlank
        @Size(max = 100)
        private String code;

        @NotBlank
        @Size(max = 100)
        private String name;

        @Size(max = 500)
        private String description;

        private MultipartFile icon;
        private boolean removeIcon;

        @NotEmpty
        @Distinct(field = "value", message = "Each option value must be unique")
        private List<@Valid UpdateProductAttributeValueRequest> values;
    }

    @Data
    public static class UpdateProductAttributeValueRequest {
        @Positive
        private Long id;

        @NotBlank
        @Size(max = 255)
        private String value;
    }

    @Data
    @Unique(table = "product_variants", deletedAtColumn = "deleted_at", column = "sku", message = "Product SKU already exists", ignore = "id")
    public static class UpdateProductVariantRequest {
        @Nullable
        private UUID id;

        @NotBlank(message = "Product name is required")
        @Size(min = 1, max = 100, message = "Product name must be between 1 and 100 characters")
        private String name;

        @NotBlank(message = "Product SKU is required")
        private String sku;

        @NotNull(message = "Price is required")
        @Min(value = 0, message = "Price must be positive")
        private Double price;

        @NotNull(message = "Stock is required")
        @Min(value = 0, message = "Stock must be positive")
        private Integer stock;

        private List<@Valid UpdateFileRequest> images;
        private Map<String, String> attributeValues;
    }

    @Data
    public static class UpdateFileRequest {
        @Nullable
        private UUID id;

        @Nullable
        private MultipartFile file;

        @AssertTrue(message = "Either image ID or file must be provided")
        public boolean isValidImage() {
            return id != null || (file != null && !file.isEmpty());
        }
    }

    @Data
    public static class UploadFilesRequest {
        @Nullable
        private UUID id;

        @NotNull(message = "Files are required")
        private MultipartFile files;
    }

    public UpdateProductCommand validated() {
        return UpdateProductCommand.builder()
                .name(name)
                .brandId(UUID.fromString(brandId))
                .description(description)
                .categoryIds(categoryIds != null ? categoryIds.stream().map(UUID::fromString).toList() : null)
                .status(status)
                .attributes(attributes != null ? attributes.stream()
                        .map(a -> UpdateProductCommand.UpdateProductAttributeCommand.builder()
                                .id(a.getId()).code(a.getCode()).name(a.getName()).description(a.getDescription())
                                .icon(a.getIcon()).removeIcon(a.isRemoveIcon())
                                .values(a.getValues().stream()
                                        .map(v -> UpdateProductCommand.UpdateProductAttributeValueCommand.builder()
                                                .id(v.getId()).value(v.getValue()).build())
                                        .toList())
                                .build())
                        .toList() : replaceAttributes ? List.of() : null)
                .variants(variants != null ? variants.stream()
                        .map(v -> UpdateProductCommand.UpdateProductVariantCommand.builder()
                                .id(v.getId())
                                .name(v.getName())
                                .sku(v.getSku())
                                .price(v.getPrice())
                                .stock(v.getStock())
                                .attributeValues(v.getAttributeValues())
                                .images(v.getImages() != null ? v.getImages().stream()
                                        .map(img -> UpdateProductCommand.UpdateFileCommand.builder()
                                                .id(img.getId())
                                                .file(img.getFile())
                                                .build())
                                        .toList() : List.of())
                                .build())
                        .toList() : null)
                .build();
    }
}
