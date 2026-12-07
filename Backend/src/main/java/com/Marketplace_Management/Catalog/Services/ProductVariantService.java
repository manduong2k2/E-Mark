package com.Marketplace_Management.Catalog.Services;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;

import com.Marketplace_Management.Catalog.Contracts.IProductVariantService;
import com.Marketplace_Management.Catalog.DTOs.Commands.Product.CreateProductCommand;
import com.Marketplace_Management.Catalog.DTOs.Commands.Product.UpdateProductCommand;
import com.Marketplace_Management.Catalog.Entities.Product;
import com.Marketplace_Management.Catalog.Entities.ProductAttribute;
import com.Marketplace_Management.Catalog.Entities.ProductAttributeValue;
import com.Marketplace_Management.Catalog.Entities.ProductVariant;
import com.Marketplace_Management.Shared.Contracts.IFileService;
import com.Marketplace_Management.Shared.Entities.File;
import com.Marketplace_Management.Shared.Errors.Exceptions.BadRequestException;

@Service
public class ProductVariantService implements IProductVariantService {
    private final IFileService fileService;

    public ProductVariantService(IFileService fileService) {
        this.fileService = fileService;
    }

    @Override
    public Set<ProductVariant> createVariants(Product product,
            List<CreateProductCommand.CreateProductVariantCommand> commands) throws IOException {
        Set<ProductVariant> variants = new HashSet<>();
        for (var command : commands) {
            ProductVariant variant = ProductVariant.builder()
                    .name(command.getName())
                    .sku(command.getSku())
                    .price(command.getPrice())
                    .stock(command.getStock())
                    .product(product)
                    .images(new ArrayList<>())
                    .build();
            if (command.getImages() != null) {
                for (var image : command.getImages()) {
                    String url = fileService.uploadFile(image, "catalog/product_variants");
                    variant.getImages().add(new File(null, url, variant));
                }
            }
            variants.add(variant);
        }
        return variants;
    }

    @Override
    public void bindCreatedAttributeValues(Product product,
            List<CreateProductCommand.CreateProductVariantCommand> commands) {
        product.getVariants().forEach(variant -> {
            variant.setProduct(product);

            var variantCommand = commands.stream()
                    .filter(v -> v.getSku().equals(variant.getSku()))
                    .findFirst()
                    .orElseThrow();

            Set<ProductAttributeValue> attributeValues = new HashSet<>();

            if (variantCommand.getAttributeValues() != null) {
                variantCommand.getAttributeValues().forEach((code, value) -> {
                    var attributeValue = product.getAttributes().stream()
                            .filter(a -> a.getCode().equals(code))
                            .flatMap(a -> a.getValues().stream())
                            .filter(v -> v.getValue().equals(value))
                            .findFirst()
                            .orElseThrow(() -> new IllegalArgumentException(
                                    "Invalid attribute value: " + code + "=" + value));

                    attributeValues.add(attributeValue);
                });
            }

            variant.setAttributeValues(attributeValues);
        });
    }

    @Override
    public void updateVariants(Product product, List<UpdateProductCommand.UpdateProductVariantCommand> commands)
            throws IOException {
        if (product.getVariants() == null) {
            product.setVariants(new HashSet<>());
        }
        Map<UUID, ProductVariant> existingVariants = product.getVariants().stream()
                .filter(variant -> variant.getId() != null)
                .collect(Collectors.toMap(ProductVariant::getId, variant -> variant));
        Set<UUID> retainedIds = new HashSet<>();
        List<ProductVariant> newVariants = new ArrayList<>();

        for (var command : commands) {
            ProductVariant variant;
            if (command.getId() == null) {
                variant = ProductVariant.builder().product(product).images(new ArrayList<>()).build();
                newVariants.add(variant);
            } else {
                variant = existingVariants.get(command.getId());
                if (variant == null) {
                    throw new IllegalArgumentException("Variant not found");
                }
                if (!retainedIds.add(command.getId())) {
                    throw new IllegalArgumentException("Duplicate variant ID");
                }
            }
            variant.setName(command.getName());
            variant.setSku(command.getSku());
            variant.setPrice(command.getPrice());
            variant.setStock(command.getStock());

            updateImages(variant, command.getImages());
        }

        // Keep existing entities; remove only omitted variants.
        product.getVariants().removeIf(variant -> !retainedIds.contains(variant.getId()));
        product.getVariants().addAll(newVariants);
    }

    @Override
    public void updateVariantAttributeValues(Product product,
            List<UpdateProductCommand.UpdateProductVariantCommand> commands) {
        Map<String, ProductVariant> variantsBySku = product.getVariants().stream()
                .collect(Collectors.toMap(ProductVariant::getSku, variant -> variant));
        Map<String, Map<String, ProductAttributeValue>> valuesByAttributeCode = product.getAttributes() != null
                ? product.getAttributes().stream()
                        .collect(Collectors.toMap(ProductAttribute::getCode, attribute -> attribute.getValues().stream()
                                .collect(Collectors.toMap(ProductAttributeValue::getValue, value -> value))))
                : Map.of();

        for (var command : commands) {
            if (command.getAttributeValues() == null) {
                continue;
            }

            Set<ProductAttributeValue> selectedValues = new HashSet<>();
            command.getAttributeValues().forEach((code, value) -> {
                Map<String, ProductAttributeValue> values = valuesByAttributeCode.get(code);
                ProductAttributeValue selectedValue = values != null ? values.get(value) : null;
                if (selectedValue == null) {
                    throw new BadRequestException("Invalid attribute value: " + code + "=" + value);
                }
                selectedValues.add(selectedValue);
            });

            ProductVariant variant = variantsBySku.get(command.getSku());
            Set<ProductAttributeValue> attributeValues = variant.getAttributeValues();
            attributeValues.clear();
            attributeValues.addAll(selectedValues);
            variant.setAttributeValues(attributeValues);
        }
    }

    @Override
    public void validateNoVariantsUseRemovedValues(Product product, Set<Long> removedValueIds) {
        if (removedValueIds.isEmpty() || product.getVariants() == null) {
            return;
        }

        boolean stillInUse = product.getVariants().stream()
                .filter(variant -> variant.getAttributeValues() != null && variant.getAttributeValues().stream()
                        .anyMatch(value -> removedValueIds.contains(value.getId())))
                .findAny().isPresent();
        if (stillInUse) {
            throw new BadRequestException("Remove variants using deleted option values before removing those values");
        }
    }

    @Override
    public void validateUniqueVariantCombinations(Product product) {
        if (product.getVariants() == null) {
            return;
        }

        Set<Set<Long>> combinations = new HashSet<>();
        for (ProductVariant variant : product.getVariants()) {
            Set<Long> valueIds = variant.getAttributeValues() == null ? Set.of()
                    : variant.getAttributeValues().stream()
                            .map(ProductAttributeValue::getId)
                            .collect(Collectors.toSet());
            if (!combinations.add(valueIds)) {
                throw new BadRequestException("Each variant must have a unique option combination");
            }
        }
    }

    @Override
    public void removeVariantSelections(Product product, Set<Long> removedValueIds) {
        if (removedValueIds.isEmpty() || product.getVariants() == null) {
            return;
        }

        for (ProductVariant variant : product.getVariants()) {
            Set<ProductAttributeValue> selections = variant.getAttributeValues();
            if (selections != null && selections.removeIf(value -> removedValueIds.contains(value.getId()))) {
                variant.setAttributeValues(selections);
            }
        }
    }

    private void updateImages(ProductVariant variant,
            List<UpdateProductCommand.UpdateFileCommand> commands) throws IOException {
        if (commands == null) {
            return;
        }
        if (variant.getImages() == null) {
            variant.setImages(new ArrayList<>());
        }
        Set<UUID> retainedIds = commands.stream().map(UpdateProductCommand.UpdateFileCommand::getId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        variant.getImages().removeIf(image -> !retainedIds.contains(image.getId()));

        for (var command : commands) {
            if (command.getId() == null) {
                String url = fileService.uploadFile(command.getFile(), "catalog/product_variants");
                variant.getImages().add(new File(null, url, variant));
            } else if (variant.getImages().stream().noneMatch(image -> command.getId().equals(image.getId()))) {
                throw new IllegalArgumentException("Image not found in variant: " + command.getId());
            }
        }
    }
}
