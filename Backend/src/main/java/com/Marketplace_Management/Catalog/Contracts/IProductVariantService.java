package com.Marketplace_Management.Catalog.Contracts;

import java.io.IOException;
import java.util.List;
import java.util.Set;

import com.Marketplace_Management.Catalog.DTOs.Commands.Product.CreateProductCommand.CreateProductVariantCommand;
import com.Marketplace_Management.Catalog.DTOs.Commands.Product.UpdateProductCommand.UpdateProductVariantCommand;
import com.Marketplace_Management.Catalog.Entities.Product;
import com.Marketplace_Management.Catalog.Entities.ProductVariant;

public interface IProductVariantService {
    Set<ProductVariant> createVariants(Product product, List<CreateProductVariantCommand> commands) throws IOException;

    void bindCreatedAttributeValues(Product product, List<CreateProductVariantCommand> commands);

    void updateVariants(Product product, List<UpdateProductVariantCommand> commands) throws IOException;

    void updateVariantAttributeValues(Product product, List<UpdateProductVariantCommand> commands);

    void validateNoVariantsUseRemovedValues(Product product, Set<Long> removedValueIds);

    void validateUniqueVariantCombinations(Product product);

    void removeVariantSelections(Product product, Set<Long> removedValueIds);
}
