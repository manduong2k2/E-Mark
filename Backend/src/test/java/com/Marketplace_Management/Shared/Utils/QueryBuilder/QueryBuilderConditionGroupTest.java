package com.Marketplace_Management.Shared.Utils.QueryBuilder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Map;

import org.jooq.Condition;
import org.jooq.SQLDialect;
import org.jooq.impl.DSL;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import tools.jackson.databind.ObjectMapper;

class QueryBuilderConditionGroupTest {
    @Test
    void andGroupKeepsSearchAlternativesInsideOuterFilters() {
        QueryBuilder<Product> query = query().where("vendorId", "=", 7);

        assertSame(query, query.whereGroup(group -> group
                .where("name", "=", "phone")
                .orWhere("status", "=", "featured")));
        query.where("id", "=", 10);

        assertEquals(predicate("products", "vendor_id", 7)
                .and(predicate("products", "name", "phone")
                        .or(predicate("products", "status", "featured")))
                .and(predicate("products", "id", 10)), query.getCondition());
    }

    @Test
    void orGroupKeepsItsAndConditionsTogether() {
        QueryBuilder<Product> query = query().where("vendorId", "=", 7);

        assertSame(query, query.orWhereGroup(group -> group
                .where("name", "=", "phone")
                .where("status", "=", "featured")));
        query.where("id", "=", 10);

        assertEquals(predicate("products", "vendor_id", 7)
                .or(predicate("products", "name", "phone")
                        .and(predicate("products", "status", "featured")))
                .and(predicate("products", "id", 10)), query.getCondition());
    }

    @ParameterizedTest
    @ValueSource(booleans = { false, true })
    void aGroupCanStartTheQueryAndBeginWithOrWhere(boolean orGroup) {
        QueryBuilder<Product> query = query();
        if (orGroup) {
            query.orWhereGroup(group -> group.orWhere("name", "=", "phone")
                    .where("status", "=", "featured"));
        } else {
            query.whereGroup(group -> group.orWhere("name", "=", "phone")
                    .where("status", "=", "featured"));
        }

        assertEquals(predicate("products", "name", "phone")
                .and(predicate("products", "status", "featured")), query.getCondition());
    }

    @Test
    void groupsCanNestAndAcceptNativeJooqConditions() {
        Condition nativeCondition = DSL.field(DSL.name("products", "name"), String.class)
                .likeIgnoreCase("%phone%");
        QueryBuilder<Product> query = query().where("vendorId", "=", 7)
                .whereGroup(group -> group.where(nativeCondition)
                        .orWhereGroup(nested -> nested.where("status", "=", "featured")
                                .whereGroup(inner -> inner.where("id", "=", 10)
                                        .orWhere("id", "=", 11))));

        assertEquals(predicate("products", "vendor_id", 7).and(nativeCondition.or(
                predicate("products", "status", "featured").and(
                        predicate("products", "id", 10).or(predicate("products", "id", 11))))),
                query.getCondition());
    }

    @Test
    void emptyAndSkippedGroupsDoNotChangeTheCondition() {
        QueryBuilder<Product> query = query()
                .whereGroup(group -> {})
                .orWhereGroup(group -> group.when(false, nested -> nested.where("id", "=", 10)));
        assertNull(query.getCondition());

        query.where("vendorId", "=", 7);
        Condition original = query.getCondition();
        query.whereGroup(group -> group.orWhereGroup(nested -> {}))
                .orWhereGroup(group -> {});

        assertSame(original, query.getCondition());
    }

    @Test
    void groupsResolveTheRootAliasAndExistingRelationshipAliases() {
        QueryBuilder<Product> query = query().alias("p")
                .with("brand", brand -> brand.alias("b"))
                .whereGroup(group -> group.where("brand.name", "=", "Acme")
                        .orWhere("name", "=", "phone"));

        assertEquals(predicate("b", "name", "Acme").or(predicate("p", "name", "phone")),
                query.getCondition());
        assertNull(query.getChildren().get("brand").getCondition());
    }

    @Test
    void groupsInsideRelationshipsUseTheChildPath() {
        QueryBuilder<Product> query = query().with("brand", brand -> brand
                .where("id", "=", 3)
                .whereGroup(group -> group.where("name", "=", "Acme")
                        .orWhere("name", "=", "Other")));

        assertNull(query.getCondition());
        assertEquals(predicate("products_brand", "id", 3).and(
                predicate("products_brand", "name", "Acme")
                        .or(predicate("products_brand", "name", "Other"))),
                query.getChildren().get("brand").getCondition());
    }

    @Test
    void failedGroupsLeaveTheOuterConditionIntact() {
        QueryBuilder<Product> query = query().where("vendorId", "=", 7);
        Condition original = query.getCondition();

        assertThrows(IllegalArgumentException.class, () -> query.whereGroup(group -> {
            group.where("name", "=", "phone");
            group.where("unknown", "=", 1);
        }));

        assertSame(original, query.getCondition());
    }

    private QueryBuilder<Product> query() {
        EntityMetadataRegistry registry = new EntityMetadataRegistry();
        Map<String, ColumnMetadata> columns = Map.of(
                "id", new ColumnMetadata("id", "id", Integer.class),
                "vendorId", new ColumnMetadata("vendorId", "vendor_id", Integer.class),
                "name", new ColumnMetadata("name", "name", String.class),
                "status", new ColumnMetadata("status", "status", String.class));
        registry.register(new EntityMetadata(Product.class, "products", columns, Map.of(
                "brand", new RelationshipMetadata("brand", Brand.class, RelationshipType.MANY_TO_ONE,
                        null, "brand_id", null, null)), false));
        registry.register(new EntityMetadata(Brand.class, "brands", columns, Map.of(), false));
        return new QueryBuilder<Product>(DSL.using(SQLDialect.POSTGRES), registry, new ObjectMapper())
                .query(Product.class);
    }

    private Condition predicate(String alias, String column, Object value) {
        return DSL.condition("{0} = {1}", DSL.field(DSL.name(alias, column)), value);
    }

    private static class Product {}
    private static class Brand {}
}
