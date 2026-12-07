package com.Marketplace_Management.Catalog.Services;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;

import com.Marketplace_Management.Catalog.Contracts.IProductAttributeService;
import com.Marketplace_Management.Catalog.Contracts.IProductRepository;
import com.Marketplace_Management.Catalog.Contracts.IProductVariantService;
import com.Marketplace_Management.Catalog.DTOs.Commands.Product.CreateProductCommand;
import com.Marketplace_Management.Catalog.DTOs.Commands.Product.UpdateProductCommand;
import com.Marketplace_Management.Catalog.Entities.Product;
import com.Marketplace_Management.Catalog.Entities.ProductAttribute;
import com.Marketplace_Management.Catalog.Entities.ProductAttributeValue;
import com.Marketplace_Management.Shared.Contracts.IFileService;

@Service
public class ProductAttributeService implements IProductAttributeService {
    private final IFileService fileService;
    private final IProductRepository productRepository;
    private final IProductVariantService productVariantService;

    public ProductAttributeService(IFileService fileService, IProductRepository productRepository,
            IProductVariantService productVariantService) {
        this.fileService = fileService;
        this.productRepository = productRepository;
        this.productVariantService = productVariantService;
    }

    @Override
    public Set<ProductAttribute> createAttributes(Product product,
            List<CreateProductCommand.CreateProductAttributeCommand> commands) throws IOException {
        Set<ProductAttribute> attributes = new HashSet<>();
        for (var command : commands) {
            String icon = command.getIcon() != null
                    ? fileService.uploadFile(command.getIcon(), "catalog/product_attributes") : null;
            ProductAttribute attribute = ProductAttribute.builder()
                    .code(command.getCode())
                    .name(command.getName())
                    .description(command.getDescription())
                    .icon(icon)
                    .product(product)
                    .values(command.getValues().stream()
                            .map(value -> ProductAttributeValue.builder().value(value.getValue()).build())
                            .collect(Collectors.toSet()))
                    .build();
            attribute.getValues().forEach(value -> value.setProductAttribute(attribute));
            attributes.add(attribute);
        }
        return attributes;
    }

    @Override
    public void updateAttributes(Product product,
            List<UpdateProductCommand.UpdateProductAttributeCommand> commands) {
        Set<Long> retainedIds = commands.stream()
                .map(UpdateProductCommand.UpdateProductAttributeCommand::getId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        Set<ProductAttribute> removedAttributes = new HashSet<>();
        Set<Long> removedValueIds = new HashSet<>();
        for (ProductAttribute attribute : product.getAttributes()) {
            if (!retainedIds.contains(attribute.getId())) {
                Set<Long> attributeValueIds = new HashSet<>();
                for (ProductAttributeValue value : attribute.getValues()) {
                    if (value.getId() != null) {
                        attributeValueIds.add(value.getId());
                    }
                }
                removedAttributes.add(attribute);
                removedValueIds.addAll(attributeValueIds);
            }
        }
        productVariantService.removeVariantSelections(product, removedValueIds);
        product.getAttributes().removeAll(removedAttributes);

        Map<Long, ProductAttribute> attributesById = product.getAttributes().stream()
                .filter(attribute -> attribute.getId() != null)
                .collect(Collectors.toMap(ProductAttribute::getId, attribute -> attribute));

        for (var command : commands) {

            if (command.getId() == null) {
                var newAttribute = ProductAttribute.builder()
                        .id(null)
                        .code(command.getCode())
                        .name(command.getName())
                        .description(command.getDescription())
                        .values(command.getValues().stream()
                                .map(valueCommand -> ProductAttributeValue.builder()
                                        .id(null)
                                        .value(valueCommand.getValue())
                                        .build())
                                .collect(Collectors.toSet()))
                        .product(product)
                        .build();
                newAttribute.getValues().forEach(value -> value.setProductAttribute(newAttribute));

                try {
                    String url = command.getIcon() == null ? null
                            : fileService.uploadFile(command.getIcon(), "catalog/product_attributes");
                    newAttribute.setIcon(url);
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }

                product.getAttributes().add(newAttribute);
                continue;
            }

            ProductAttribute currentAttribute = attributesById.get(command.getId());
            if (currentAttribute != null) {
                updateAttribute(currentAttribute, command);
                if (command.getValues() != null) {
                    updateAttributeValues(product, currentAttribute, command.getValues());
                }
            }
        }
    }

    private void updateAttribute(ProductAttribute attribute,
            UpdateProductCommand.UpdateProductAttributeCommand command) {
        if (command.getCode() != null)
            attribute.setCode(command.getCode());
        if (command.getName() != null)
            attribute.setName(command.getName());
        if (command.getDescription() != null)
            attribute.setDescription(command.getDescription());
        try {
            if (command.getIcon() != null) {
                String url = fileService.uploadFile(
                        command.getIcon(), "catalog/product_attributes");
                attribute.setIcon(url);
            } else if (command.isRemoveIcon()) {
                attribute.setIcon(null);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void updateAttributeValues(Product product, ProductAttribute attribute,
            List<UpdateProductCommand.UpdateProductAttributeValueCommand> commands) {
        Set<Long> retainedIds = commands.stream()
                .map(UpdateProductCommand.UpdateProductAttributeValueCommand::getId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Set<ProductAttributeValue> removedValues = attribute.getValues().stream()
                .filter(value -> !retainedIds.contains(value.getId()))
                .collect(Collectors.toSet());

        if (!removedValues.isEmpty()) {
            Set<Long> removedIds = removedValues.stream()
                    .map(ProductAttributeValue::getId)
                    .filter(Objects::nonNull)
                    .collect(Collectors.toSet());
            productVariantService.validateNoVariantsUseRemovedValues(product, removedIds);
            attribute.getValues().removeAll(removedValues);

            Set<String> removedNames = removedValues.stream()
                    .filter(value -> value.getId() != null)
                    .map(ProductAttributeValue::getValue)
                    .collect(Collectors.toSet());
            if (commands.stream().anyMatch(command -> removedNames.contains(command.getValue()))) {
                // Flush removals before reusing a name protected by the unique index.
                productRepository.flush();
            }
        }

        commands.stream().forEach(command -> {
            if (command.getId() == null) {
                var newValue = ProductAttributeValue.builder()
                        .id(null)
                        .value(command.getValue())
                        .productAttribute(attribute)
                        .build();
                attribute.getValues().add(newValue);
                return;
            }

            ProductAttributeValue currentValue = attribute.getValues().stream()
                    .filter(value -> value.getId() != null && value.getId().equals(command.getId()))
                    .findFirst()
                    .orElse(null);

            if (currentValue != null && command.getValue() != null)
                currentValue.setValue(command.getValue());
        });
    }
}
