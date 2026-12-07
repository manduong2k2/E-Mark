package com.Marketplace_Management.Catalog.DTOs.Commands.Product;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.web.multipart.MultipartFile;

import com.Marketplace_Management.Shared.DTOs.Commands.BaseCommand;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@Builder
@EqualsAndHashCode(callSuper = true)
public class UpdateProductCommand extends BaseCommand {
    private String name;
    private UUID brandId;
    private String description;
    private List<UUID> categoryIds;
    private List<UpdateProductVariantCommand> variants;
    private String status;
    private List<UpdateProductAttributeCommand> attributes;

    @Data
    @Builder
    public static class UpdateProductAttributeCommand {
        private Long id;
        private String code;
        private String name;
        private String description;
        private MultipartFile icon;
        private boolean removeIcon;
        private List<UpdateProductAttributeValueCommand> values;
    }

    @Data
    @Builder
    public static class UpdateProductAttributeValueCommand {
        private Long id;
        private String value;
    }

    @Data
    @Builder
    @EqualsAndHashCode(callSuper = true)
    public static class UpdateProductVariantCommand extends BaseCommand {
        private UUID id;
        private String name;
        private String sku;
        private double price;
        private int stock;

        private List<UpdateFileCommand> images;
        private Map<String, String> attributeValues;
    }

    @Data
    @Builder
    @EqualsAndHashCode(callSuper = true)
    public static class UploadFilesCommand extends BaseCommand {
        private UUID id;
        private MultipartFile file;
    }

    @Data
    @AllArgsConstructor
    @Builder
    @EqualsAndHashCode(callSuper = false)
    public static class UpdateFileCommand extends BaseCommand {
        private UUID id;
        private MultipartFile file;
    }
}
