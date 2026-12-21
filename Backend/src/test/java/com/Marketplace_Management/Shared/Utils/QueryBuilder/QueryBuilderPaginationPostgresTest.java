package com.Marketplace_Management.Shared.Utils.QueryBuilder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import org.jooq.DSLContext;
import org.jooq.SQLDialect;
import org.jooq.SortOrder;
import org.jooq.impl.DSL;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import tools.jackson.databind.ObjectMapper;

@EnabledIfSystemProperty(named = "querybuilder.test.url", matches = "jdbc:postgresql:.*")
class QueryBuilderPaginationPostgresTest {
    private Connection connection;
    private DSLContext dsl;

    @BeforeEach
    void setUp() throws Exception {
        connection = DriverManager.getConnection(System.getProperty("querybuilder.test.url"),
                System.getProperty("querybuilder.test.user", "qb_test"),
                System.getProperty("querybuilder.test.password", ""));
        dsl = DSL.using(connection, SQLDialect.POSTGRES);
        // Temporary tables are private to this connection and disappear when it closes.
        dsl.execute("create temporary table qb_products (id int primary key, name text, created_at timestamp, deleted_at timestamp)");
        dsl.execute("create temporary table qb_variants (id int primary key, product_id int, price numeric, deleted_at timestamp)");
        dsl.execute("create temporary table qb_tags (id int primary key, product_id int, name text, deleted_at timestamp)");
        dsl.execute("insert into qb_products select n, 'Product ' || lpad(n::text, 2, '0'),"
                + " timestamp '2026-01-01' + n * interval '1 day', null from generate_series(1, 30) n");
        dsl.execute("insert into qb_variants select n * 2, n, n * 10, null from generate_series(1, 30) n");
        dsl.execute("insert into qb_variants select n * 2 + 1, n, case when n = 1 then 10000 else n * 10 + 1 end,"
                + " null from generate_series(1, 30) n");
        dsl.execute("insert into qb_tags select n * 2, n, 'first', null from generate_series(1, 30) n");
        dsl.execute("insert into qb_tags select n * 2 + 1, n, 'second', null from generate_series(1, 30) n");
    }

    @AfterEach
    void tearDown() throws Exception {
        if (connection != null) {
            connection.close();
        }
    }

    @ParameterizedTest
    @EnumSource(value = SortOrder.class, names = { "ASC", "DESC" })
    void variantPricePaginationReturnsFullPagesAndEveryProductOnce(SortOrder direction) {
        QueryBuilder<Product> query = query().orderBy("variants.price", direction.name());

        assertEquals(30, query.count());
        List<Map<String, Object>> first = query.get(12, 0);
        List<Map<String, Object>> second = query.get(12, 12);
        List<Map<String, Object>> third = query.get(12, 24);
        assertEquals(12, first.size());
        assertEquals(12, second.size());
        assertEquals(6, third.size());

        List<Map<String, Object>> all = new ArrayList<>(first);
        all.addAll(second);
        all.addAll(third);
        List<Integer> expected = direction == SortOrder.ASC ? ascendingIds() : descendingPriceIds();
        assertEquals(expected, ids(all));
        assertEquals(ids(second), ids(query.get(12, 12)));
        assertTrue(query.get(12, 36).isEmpty());
        for (Map<String, Object> product : all) {
            assertEquals(2, ((List<?>) product.get("variants")).size());
            assertEquals(2, ((List<?>) product.get("tags")).size());
        }
    }

    @Test
    void nativeSortExpressionsAndNullOrderingWorkWithPagination() {
        dsl.execute("insert into qb_products values (31, 'No variants', timestamp '2026-02-01', null)");
        QueryBuilder<Product> query = query().orderBy(
                DSL.field(DSL.name("qb_products_variants", "price"), BigDecimal.class)
                        .mul(-1).asc().nullsLast());

        List<Map<String, Object>> all = new ArrayList<>();
        all.addAll(query.get(12, 0));
        List<Map<String, Object>> second = query.get(12, 12);
        assertEquals(12, second.size());
        all.addAll(second);
        all.addAll(query.get(12, 24));
        List<Integer> expected = new ArrayList<>(descendingPriceIds());
        expected.add(31);
        assertEquals(expected, ids(all));
    }

    @ParameterizedTest
    @ValueSource(strings = { "name", "createdAt" })
    void rootColumnSortingStillReturnsFullPages(String field) {
        QueryBuilder<Product> query = query().orderBy(field, "ASC");

        assertEquals(ascendingIds().subList(12, 24), ids(query.get(12, 12)));
    }

    @Test
    void equalSortValuesHaveStablePagesUsingTheProductId() {
        dsl.execute("update qb_variants set price = 100");
        dsl.execute("update qb_products set name = 'same'");
        QueryBuilder<Product> query = query().orderBy("variants.price", "ASC").orderBy("name", "ASC");

        assertEquals(ascendingIds().subList(0, 12), ids(query.get(12, 0)));
        assertEquals(ascendingIds().subList(12, 24), ids(query.get(12, 12)));
    }

    private QueryBuilder<Product> query() {
        EntityMetadataRegistry registry = new EntityMetadataRegistry();
        registry.register(new EntityMetadata(Product.class, "qb_products", Map.of(
                "id", new ColumnMetadata("id", "id", Integer.class),
                "name", new ColumnMetadata("name", "name", String.class),
                "createdAt", new ColumnMetadata("createdAt", "created_at", LocalDateTime.class),
                "deleted_at", deletedAt()), Map.of(
                "variants", relationship("variants", Variant.class),
                "tags", relationship("tags", Tag.class)), true));
        registry.register(new EntityMetadata(Variant.class, "qb_variants", Map.of(
                "id", new ColumnMetadata("id", "id", Integer.class),
                "price", new ColumnMetadata("price", "price", BigDecimal.class),
                "deleted_at", deletedAt()), Map.of(), true));
        registry.register(new EntityMetadata(Tag.class, "qb_tags", Map.of(
                "id", new ColumnMetadata("id", "id", Integer.class),
                "name", new ColumnMetadata("name", "name", String.class),
                "deleted_at", deletedAt()), Map.of(), true));
        return new QueryBuilder<Product>(dsl, registry, new ObjectMapper()).query(Product.class)
                .select("id", "name")
                .with("variants", variant -> variant.select("id", "price"))
                .with("tags", tag -> tag.select("id", "name"));
    }

    private RelationshipMetadata relationship(String name, Class<?> target) {
        return new RelationshipMetadata(name, target, RelationshipType.ONE_TO_MANY,
                null, "product_id", null, null);
    }

    private ColumnMetadata deletedAt() {
        return new ColumnMetadata("deletedAt", "deleted_at", LocalDateTime.class);
    }

    private List<Integer> ascendingIds() {
        return IntStream.rangeClosed(1, 30).boxed().toList();
    }

    private List<Integer> descendingPriceIds() {
        List<Integer> expected = new ArrayList<>(List.of(1));
        IntStream.iterate(30, id -> id > 1, id -> id - 1).forEach(expected::add);
        return expected;
    }

    private List<Integer> ids(List<Map<String, Object>> rows) {
        return rows.stream().map(row -> ((Number) row.get("id")).intValue()).toList();
    }

    private static class Product {}
    private static class Variant {}
    private static class Tag {}
}
