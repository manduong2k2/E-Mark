package com.Marketplace_Management.Shared.Utils.QueryBuilder;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import com.Marketplace_Management.Shared.QueryBuilderDatabase;

import tools.jackson.databind.ObjectMapper;

class QueryBuilderNestedMappingTest {
    @ParameterizedTest
    @EnumSource(value = RelationshipType.class, names = { "ONE_TO_MANY", "MANY_TO_MANY" })
    void mergesImagesIntoAnExistingVariantWithoutDuplicates(RelationshipType type) {
        QueryBuilder<?> query = query(type, List.of(
                row(1, 10, 100), row(1, 10, 101), row(1, 10, 100)));

        assertEquals(List.of(Map.of("id", 1, "variants", List.of(
                Map.of("id", 10, "images", List.of(Map.of("id", 100), Map.of("id", 101)))))),
                query.get());
    }

    @ParameterizedTest
    @EnumSource(value = RelationshipType.class, names = { "ONE_TO_ONE", "MANY_TO_ONE" })
    void preservesNestedCollectionsUnderASingularRelationship(RelationshipType type) {
        QueryBuilder<?> query = query(type, List.of(
                row(1, 10, 100), row(1, 10, 101), row(1, 10, 100)));

        assertEquals(List.of(Map.of("id", 1, "variants",
                Map.of("id", 10, "images", List.of(Map.of("id", 100), Map.of("id", 101))))),
                query.get());
    }

    @Test
    void keepsNestedCollectionsSeparateAcrossVariantsAndRootsIncludingEmptyJoins() {
        QueryBuilder<?> query = query(RelationshipType.ONE_TO_MANY, List.of(
                row(1, 10, 100), row(1, 11, 110), row(2, 10, 200),
                row(1, 10, 101), row(1, 11, 111), row(2, 10, 201),
                row(1, 12, null), row(3, null, null)));

        assertEquals(List.of(
                Map.of("id", 1, "variants", List.of(
                        Map.of("id", 10, "images", List.of(Map.of("id", 100), Map.of("id", 101))),
                        Map.of("id", 11, "images", List.of(Map.of("id", 110), Map.of("id", 111))),
                        Map.of("id", 12))),
                Map.of("id", 2, "variants", List.of(
                        Map.of("id", 10, "images", List.of(Map.of("id", 200), Map.of("id", 201))))),
                Map.of("id", 3)), query.get());
    }

    private QueryBuilder<?> query(RelationshipType type, List<Map<String, Object>> rows) {
        EntityMetadataRegistry registry = new EntityMetadataRegistry();
        registry.register(new EntityMetadata(Product.class, "products", columns(), Map.of(
                "variants", new RelationshipMetadata("variants", Variant.class, type,
                        "product_variants", "product_id", "variant_id", null)), false));
        registry.register(new EntityMetadata(Variant.class, "variants", columns(), Map.of(
                "images", new RelationshipMetadata("images", Image.class, RelationshipType.ONE_TO_MANY,
                        null, "variant_id", null, null)), false));
        registry.register(new EntityMetadata(Image.class, "images", columns(), Map.of(), false));

        QueryBuilderDatabase database = new QueryBuilderDatabase("products", 0, rows);
        return new QueryBuilder<>(database.dsl(), registry, new ObjectMapper())
                .query(Product.class)
                .select("id")
                .with("variants", variant -> variant.select("id")
                        .with("images", image -> image.select("id")));
    }

    private Map<String, ColumnMetadata> columns() {
        return Map.of("id", new ColumnMetadata("id", "id", Integer.class));
    }

    private Map<String, Object> row(int productId, Integer variantId, Integer imageId) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("products_id", productId);
        row.put("products_variants_id", variantId);
        row.put("products_variants_images_id", imageId);
        return row;
    }

    private static class Product {}
    private static class Variant {}
    private static class Image {}
}
