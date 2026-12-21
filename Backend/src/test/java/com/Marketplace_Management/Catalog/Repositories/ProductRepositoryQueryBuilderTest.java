package com.Marketplace_Management.Catalog.Repositories;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.Marketplace_Management.Catalog.DTOs.Commands.Product.GetListProductCommand;
import com.Marketplace_Management.Shared.QueryBuilderDatabase;

import tools.jackson.databind.ObjectMapper;

class ProductRepositoryQueryBuilderTest {
    @Test
    void searchAlternativesStayGroupedAfterBrandCategoryAndVendorFilters() {
        UUID brandId = UUID.randomUUID();
        UUID categoryId = UUID.randomUUID();
        UUID vendorId = UUID.randomUUID();
        QueryBuilderDatabase database = new QueryBuilderDatabase("products", 0, List.of());
        ProductRepository repository = new ProductRepository(mock(ProductJpaRepository.class),
                mock(ProductVariantJpaRepository.class), database.dsl(), QueryBuilderDatabase.metadata(),
                new ObjectMapper());

        var page = repository.findAll(GetListProductCommand.builder()
                .page(0).size(10).brandId(brandId).categoryIds(List.of(categoryId))
                .vendorId(vendorId).search("phone").build());

        assertTrue(page.getData().isEmpty());
        assertEquals(2, database.calls().size());
        for (var call : database.calls()) {
            String where = call.sql().substring(call.sql().indexOf(" where "));
            assertTrue(where.contains("and (cast(products.name as varchar) like ?"
                    + " or cast(products_variants.name as varchar) like ?"
                    + " or cast(products_brand.name as varchar) like ?)"), where);
            assertTrue(where.contains("products_brand.id ="), where);
            assertTrue(where.contains("products_categories.id"), where);
            assertTrue(where.contains("products.vendor_id ="), where);
            assertEquals(List.of(brandId.toString(), categoryId.toString(), vendorId.toString(),
                    "%phone%", "%phone%", "%phone%"),
                    call.bindings().subList(0, 6).stream().map(String::valueOf).toList());
        }
    }
}
