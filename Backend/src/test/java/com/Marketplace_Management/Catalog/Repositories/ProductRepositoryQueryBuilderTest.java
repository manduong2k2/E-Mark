package com.Marketplace_Management.Catalog.Repositories;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import com.Marketplace_Management.Catalog.DTOs.Commands.Product.GetListProductCommand;
import com.Marketplace_Management.Catalog.Entities.ProductVariant;
import com.Marketplace_Management.Shared.Constants.UserRole;
import com.Marketplace_Management.Shared.QueryBuilderDatabase;
import com.Marketplace_Management.Shared.Security.UserPrincipal;

import tools.jackson.databind.ObjectMapper;

class ProductRepositoryQueryBuilderTest {
    @AfterEach
    void clearAuthentication() {
        SecurityContextHolder.clearContext();
    }

    static Stream<Arguments> productListRoles() {
        return Stream.of(
                Arguments.of(List.of(), false),
                Arguments.of(List.of(UserRole.USER), false),
                Arguments.of(List.of(UserRole.VENDOR), false),
                Arguments.of(List.of(UserRole.ADMIN), true),
                Arguments.of(List.of(UserRole.USER, UserRole.ADMIN), true));
    }

    @ParameterizedTest
    @MethodSource("productListRoles")
    void allRolesReceiveStatusButOnlyAdminsCanListUnpublishedProducts(List<String> roles, boolean isAdmin) {
        if (!roles.isEmpty()) {
            var authorities = roles.stream().map(SimpleGrantedAuthority::new).toList();
            var principal = new UserPrincipal(UUID.randomUUID(), authorities, "Test");
            SecurityContextHolder.getContext().setAuthentication(
                    new UsernamePasswordAuthenticationToken(principal, null, authorities));
        }

        UUID id = UUID.randomUUID();
        var metadata = QueryBuilderDatabase.metadata();
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("products_id", id);
        row.put("products_name", "Phone");
        String expectedStatus = isAdmin ? "ARCHIVED" : "PUBLISHED";
        row.put("products_status", expectedStatus);
        row.put("products_brand_id", null);
        row.put("products_brand_name", null);
        row.put("products_categories_id", null);
        row.put("products_categories_name", null);
        metadata.require(ProductVariant.class).getColumns().keySet()
                .forEach(column -> row.put("products_variants_" + column, null));
        row.put("products_variants_images_id", null);
        row.put("products_variants_images_url", null);
        QueryBuilderDatabase database = new QueryBuilderDatabase("products", 1, List.of(row));
        ProductRepository repository = new ProductRepository(mock(ProductJpaRepository.class),
                mock(ProductVariantJpaRepository.class), database.dsl(), metadata,
                new ObjectMapper());

        var page = repository.findAll(GetListProductCommand.builder().page(0).size(10).build());

        var product = page.getData().getFirst();
        assertEquals(id, product.getId());
        assertEquals("Phone", product.getName());
        assertEquals(expectedStatus, product.getStatus());
        assertEquals(3, database.calls().size());
        assertTrue(database.calls().getLast().sql().contains("products.status as products_status"));
        for (var call : database.calls()) {
            assertEquals(!isAdmin, call.sql().contains("products.status = ?"), call.sql());
            assertEquals(!isAdmin, call.bindings().contains("PUBLISHED"), call.sql());
        }
    }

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
            assertTrue(where.contains("products.status = ?"), where);
            assertEquals(List.of("PUBLISHED", brandId.toString(), categoryId.toString(), vendorId.toString(),
                    "%phone%", "%phone%", "%phone%"),
                    call.bindings().subList(0, 7).stream().map(String::valueOf).toList());
        }
    }
}
