package com.Marketplace_Management.Catalog.Contracts;

import java.io.IOException;
import java.util.List;
import java.util.Set;

import com.Marketplace_Management.Catalog.DTOs.Commands.Product.CreateProductCommand.CreateProductAttributeCommand;
import com.Marketplace_Management.Catalog.DTOs.Commands.Product.UpdateProductCommand.UpdateProductAttributeCommand;
import com.Marketplace_Management.Catalog.Entities.Product;
import com.Marketplace_Management.Catalog.Entities.ProductAttribute;

public interface IProductAttributeService {
    Set<ProductAttribute> createAttributes(Product product, List<CreateProductAttributeCommand> commands) throws IOException;

    void updateAttributes(Product product, List<UpdateProductAttributeCommand> commands);
}
