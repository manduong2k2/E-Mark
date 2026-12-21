package com.Marketplace_Management.Shared.Utils.QueryBuilder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

import org.jooq.Field;
import org.jooq.SQLDialect;
import org.jooq.impl.DSL;
import org.junit.jupiter.api.Test;

import tools.jackson.databind.ObjectMapper;

class QueryBuilderSelectionTest {
    @Test
    void appendsInOrderWithoutDuplicatesAndSelectStillReplaces() {
        var query = query().select("id", "name").addSelect("name", "vendorId", "status")
                .removeSelect("vendorId").addSelect("id");
        assertEquals(List.of("id", "name", "status"), columns(query));
        assertEquals(List.of("name"), columns(query.select("name")));
    }

    @Test
    void removesFromDefaultColumnsAndResolvesTheFinalAlias() {
        var query = query().removeSelect("name", "status").alias("p");
        assertEquals(2, columns(query).size());
        assertEquals(DSL.field(DSL.name("p", "vendor_id")),
                Arrays.stream(query.projectionFields()).filter(f -> f.getName().equals("vendor_id"))
                        .findFirst().orElseThrow());
    }

    @Test
    void nativeFieldsAndPathsCanBeAddedAndRemovedTogether() {
        var label = DSL.inline("sale").as("label");
        var query = query().select(label).addSelect("vendorId", "id").addSelect(label);
        assertEquals(List.of("label", "vendor_id", "id"), columns(query));
        assertEquals(List.of("id"), columns(query.removeSelect(label).removeSelect("vendorId")));
        assertEquals(List.of("id"), columns(query.addSelect(label).removeSelect("label")));
    }

    @Test
    void removingEveryColumnCannotFallBackToSelectingEverything() {
        var query = query().addSelect("id", "name");
        assertThrows(IllegalArgumentException.class, () -> query.removeSelect("id", "name"));
        assertEquals(List.of("id", "name"), columns(query));
    }

    @Test
    void invalidPathsLeaveThePreviousSelectionIntact() {
        var query = query().select("id", "name");
        assertThrows(IllegalArgumentException.class, () -> query.addSelect("status", "unknown"));
        assertThrows(IllegalArgumentException.class, () -> query.removeSelect("name", "unknown"));
        assertThrows(IllegalArgumentException.class, () -> query.select("vendorId", "unknown"));
        assertEquals(List.of("id", "name"), columns(query));
    }

    private List<String> columns(QueryBuilder<?> query) {
        return Arrays.stream(query.projectionFields()).map(Field::getName).toList();
    }

    private QueryBuilder<Product> query() {
        var registry = new EntityMetadataRegistry();
        registry.register(new EntityMetadata(Product.class, "products", Map.of(
                "id", new ColumnMetadata("id", "id", Integer.class),
                "name", new ColumnMetadata("name", "name", String.class),
                "status", new ColumnMetadata("status", "status", String.class),
                "vendorId", new ColumnMetadata("vendorId", "vendor_id", Integer.class)), Map.of(), false));
        return new QueryBuilder<Product>(DSL.using(SQLDialect.POSTGRES), registry, new ObjectMapper())
                .query(Product.class);
    }

    private static class Product {}
}
