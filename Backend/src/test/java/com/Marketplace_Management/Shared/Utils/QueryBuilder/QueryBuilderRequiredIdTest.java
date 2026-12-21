package com.Marketplace_Management.Shared.Utils.QueryBuilder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import com.Marketplace_Management.Shared.QueryBuilderDatabase;

import tools.jackson.databind.ObjectMapper;

class QueryBuilderRequiredIdTest {
    @ParameterizedTest
    @EnumSource(RelationshipType.class)
    void childProjectionWithoutAnIdThrows(RelationshipType type) {
        Map<String, Object> row = row();
        row.put("products_variants_name", "Variant");
        QueryBuilder<?> query = query(type, row)
                .with("variants", variant -> variant.select("name"));

        assertMissingId(query, "products_variants_id");
    }

    @ParameterizedTest
    @EnumSource(RelationshipType.class)
    void missingIdProjectionIsRejectedEvenWhenTheJoinedColumnsAreNull(RelationshipType type) {
        Map<String, Object> row = row();
        row.put("products_variants_name", null);
        QueryBuilder<?> query = query(type, row)
                .with("variants", variant -> variant.select("name"));

        assertMissingId(query, "products_variants_id");
    }

    @ParameterizedTest
    @EnumSource(RelationshipType.class)
    void nestedChildProjectionsAlsoRequireAnId(RelationshipType type) {
        Map<String, Object> row = row();
        row.put("products_variants_id", 10);
        row.put("products_variants_images_name", "Image");
        QueryBuilder<?> query = query(type, row)
                .with("variants", variant -> variant.select("id")
                        .with("images", image -> image.select("name")));

        assertMissingId(query, "products_variants_images_id");
    }

    @ParameterizedTest
    @EnumSource(RelationshipType.class)
    void anAbsentLeftJoinedChildWithItsIdSelectedIsAllowed(RelationshipType type) {
        Map<String, Object> row = row();
        row.put("products_variants_id", null);
        row.put("products_variants_name", null);
        QueryBuilder<?> query = query(type, row)
                .with("variants", variant -> variant.select("id", "name"));

        assertEquals(List.of(Map.of("id", 1)), query.get());
    }

    private void assertMissingId(QueryBuilder<?> query, String fieldName) {
        RuntimeException exception = assertThrows(RuntimeException.class, query::get);
        assertInstanceOf(IllegalArgumentException.class, exception.getCause());
        assertTrue(exception.getCause().getMessage().contains(fieldName));
    }

    private QueryBuilder<?> query(RelationshipType type, Map<String, Object> row) {
        EntityMetadataRegistry registry = new EntityMetadataRegistry();
        registry.register(new EntityMetadata(Product.class, "products", columns(), Map.of(
                "variants", new RelationshipMetadata("variants", Variant.class, type,
                        "product_variants", "product_id", "variant_id", null)), false));
        registry.register(new EntityMetadata(Variant.class, "variants", columns(), Map.of(
                "images", new RelationshipMetadata("images", Image.class, RelationshipType.ONE_TO_MANY,
                        null, "variant_id", null, null)), false));
        registry.register(new EntityMetadata(Image.class, "images", columns(), Map.of(), false));
        QueryBuilderDatabase database = new QueryBuilderDatabase("products", 0, List.of(row));
        return new QueryBuilder<>(database.dsl(), registry, new ObjectMapper())
                .query(Product.class).select("id");
    }

    private Map<String, ColumnMetadata> columns() {
        return Map.of("id", new ColumnMetadata("id", "id", Integer.class),
                "name", new ColumnMetadata("name", "name", String.class));
    }

    private Map<String, Object> row() {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("products_id", 1);
        return row;
    }

    private static class Product {}
    private static class Variant {}
    private static class Image {}
}
