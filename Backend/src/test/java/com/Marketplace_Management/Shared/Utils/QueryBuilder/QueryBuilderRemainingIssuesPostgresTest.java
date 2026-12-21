package com.Marketplace_Management.Shared.Utils.QueryBuilder;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Connection;
import java.sql.DriverManager;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.jooq.DSLContext;
import org.jooq.SQLDialect;
import org.jooq.impl.DSL;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import tools.jackson.databind.ObjectMapper;

/** Regression tests for count, expression and required-ID projection behavior. */
@EnabledIfSystemProperty(named = "querybuilder.test.url", matches = "jdbc:postgresql:.*")
class QueryBuilderRemainingIssuesPostgresTest {
    private Connection connection;
    private DSLContext dsl;

    @BeforeEach
    void setUp() throws Exception {
        connection = DriverManager.getConnection(System.getProperty("querybuilder.test.url"),
                System.getProperty("querybuilder.test.user", "qb_test"),
                System.getProperty("querybuilder.test.password", ""));
        dsl = DSL.using(connection, SQLDialect.POSTGRES);
        // Each test uses only connection-local tables, removed when the connection closes.
        dsl.execute("create temporary table qb_roots (id int primary key, name text)");
        dsl.execute("create temporary table qb_items (id int primary key, root_id int, name text)");
        dsl.execute("create temporary table qb_tags (id int primary key, root_id int, name text)");
        dsl.execute("create temporary table qb_details (id int primary key, item_id int, root_id int, tag_id int, name text, deleted_at timestamp)");
        dsl.execute("create temporary table qb_notes (id int primary key, detail_id int, name text)");
        dsl.execute("create temporary table qb_root_tags (root_id int, tag_id int)");
        dsl.execute("insert into qb_roots values (1, 'Phone')");
        dsl.execute("insert into qb_items values (10, 1, 'Same name'), (11, 1, 'Same name')");
        dsl.execute("insert into qb_tags values (20, 1, 'A'), (21, 1, 'B'), (22, 1, 'C')");
        dsl.execute("insert into qb_details values (30, 10, 1, 20, 'First', null),"
                + " (31, 10, 1, 20, 'Second', null), (32, 11, 1, 21, 'Third', null),"
                + " (33, 10, 1, 20, 'Deleted', timestamp '2026-01-01')");
        dsl.execute("insert into qb_notes values (40, 30, 'A'), (41, 30, 'B'), (42, 31, 'C')");
        dsl.execute("insert into qb_root_tags values (1, 20), (1, 21), (1, 22)");
    }

    @AfterEach
    void tearDown() throws Exception {
        if (connection != null) {
            connection.close();
        }
    }

    @Test
    void ordinaryProjectionAndASingleRelationshipCountWork() {
        Map<String, Object> row = query().withCount("items", item -> {}).get().getFirst();

        assertEquals(1, row.get("id"));
        assertEquals("Phone", row.get("name"));
        assertEquals(2L, ((Number) row.get("itemsCount")).longValue());
    }

    @Test
    void countsAreNotMultipliedByOtherRelationships() {
        Map<String, Object> row = query()
                .withCount("items", item -> {})
                .withCount("tags", tag -> {})
                .get().getFirst();

        assertAll(
                () -> assertEquals(2L, ((Number) row.get("itemsCount")).longValue()),
                () -> assertEquals(3L, ((Number) row.get("tagsCount")).longValue()));
    }

    @Test
    void nestedCountsAreSelectedAndMappedForEachChild() {
        Map<String, Object> row = query().with("items", item -> item.select("id", "name")
                .withCount("details", detail -> {})).get().getFirst();
        List<?> items = (List<?>) row.get("items");
        Map<?, ?> first = (Map<?, ?>) items.stream()
                .filter(item -> Integer.valueOf(10).equals(((Map<?, ?>) item).get("id")))
                .findFirst().orElseThrow();

        assertEquals(2L, ((Number) first.get("detailsCount")).longValue());
    }

    @Test
    void aRelationshipCanBeLoadedAndCountedAtTheSameTime() {
        Map<String, Object> row = query().with("items", item -> item.select("id", "name")
                .withCount("details", detail -> {}))
                .withCount("items", item -> {}).get().getFirst();

        assertEquals(2L, count(row, "itemsCount"));
        assertEquals(2, ((List<?>) row.get("items")).size());
        assertEquals(2L, count(child(row, "items", 10), "detailsCount"));
        assertEquals(1L, count(child(row, "items", 11), "detailsCount"));
    }

    @Test
    void rootAndSiblingNodesCanUseTheSameCountName() {
        Map<String, Object> row = query().withCount("details", detail -> {})
                .with("items", item -> item.select("id")
                        .withCount("details", detail -> {}))
                .with("tags", tag -> tag.select("id")
                        .withCount("details", detail -> {}))
                .get().getFirst();

        assertEquals(3L, count(row, "detailsCount"));
        assertEquals(2L, count(child(row, "items", 10), "detailsCount"));
        assertEquals(1L, count(child(row, "items", 11), "detailsCount"));
        assertEquals(2L, count(child(row, "tags", 20), "detailsCount"));
        assertEquals(1L, count(child(row, "tags", 21), "detailsCount"));
        assertEquals(0L, count(child(row, "tags", 22), "detailsCount"));
    }

    @Test
    void countsWorkAtDeeperLevelsOfTheLoadedTree() {
        Map<String, Object> row = query().with("items", item -> item.select("id")
                .withCount("details", detail -> {})
                .with("details", detail -> detail.select("id")
                        .withCount("notes", note -> {}))).get().getFirst();

        Map<?, ?> firstItem = child(row, "items", 10);
        assertEquals(2L, count(firstItem, "detailsCount"));
        assertEquals(2L, count(child(firstItem, "details", 30), "notesCount"));
        assertEquals(1L, count(child(firstItem, "details", 31), "notesCount"));
        assertEquals(0L, count(child(child(row, "items", 11), "details", 32), "notesCount"));
    }

    @Test
    void countCallbacksFilterTheCountWithoutFilteringLoadedChildren() {
        Map<String, Object> row = query().withCount("details", detail -> detail.where("name", "=", "First"))
                .with("items", item -> item.select("id")
                        .withCount("details", detail -> detail.where("name", "=", "First")))
                .get().getFirst();

        assertEquals(1L, count(row, "detailsCount"));
        assertEquals(2, ((List<?>) row.get("items")).size());
        assertEquals(1L, count(child(row, "items", 10), "detailsCount"));
        assertEquals(0L, count(child(row, "items", 11), "detailsCount"));
    }

    @Test
    void countCallbacksCanIncludeSoftDeletedRows() {
        Map<String, Object> row = query().withCount("details", detail -> detail.withDeleted())
                .with("items", item -> item.select("id")
                        .withCount("details", detail -> detail.withDeleted()))
                .get().getFirst();

        assertEquals(4L, count(row, "detailsCount"));
        assertEquals(3L, count(child(row, "items", 10), "detailsCount"));
        assertEquals(1L, count(child(row, "items", 11), "detailsCount"));
    }

    @Test
    void aManyToManyRelationshipCanBeLoadedAndCounted() {
        Map<String, Object> row = query().with("labels", label -> label.select("id"))
                .withCount("labels", label -> {})
                .with("items", item -> item.select("id")
                        .withCount("details", detail -> {}))
                .get().getFirst();

        assertEquals(3L, count(row, "labelsCount"));
        assertEquals(3, ((List<?>) row.get("labels")).size());
        assertEquals(2L, count(child(row, "items", 10), "detailsCount"));
    }

    @Test
    void emptyRelationshipsReturnZeroWithoutCreatingPhantomChildren() {
        dsl.execute("insert into qb_roots values (2, 'Empty')");
        Map<String, Object> row = query().where("id", "=", 2)
                .withCount("items", item -> {})
                .with("items", item -> item.select("id")
                        .withCount("details", detail -> {}))
                .get().getFirst();

        assertEquals(2, row.get("id"));
        assertEquals("Empty", row.get("name"));
        assertEquals(0L, count(row, "itemsCount"));
        assertFalse(row.containsKey("items"));
    }

    @Test
    void paginatedCountsRespectExplicitAliases() {
        QueryBuilder<Root> query = query().alias("root_alias")
                .withCount("details", detail -> detail.alias("root_details"))
                .with("items", item -> item.alias("item_alias").select("id")
                        .withCount("details", detail -> detail.alias("item_details")));
        Map<String, Object> row = query.get(1, 0).getFirst();

        assertEquals(1L, query.count());
        assertEquals(3L, count(row, "detailsCount"));
        assertEquals(2L, count(child(row, "items", 10), "detailsCount"));
        assertEquals(1L, count(child(row, "items", 11), "detailsCount"));
        assertTrue(query.get(1, 1).isEmpty());
    }

    @Test
    void selectedJooqExpressionsAreExecutedWithoutLosingTheirComputation() {
        Map<String, Object> row = query().select(
                DSL.field(DSL.name("qb_roots", "id"), Integer.class),
                DSL.upper(DSL.field(DSL.name("qb_roots", "name"), String.class)).as("name"))
                .get().getFirst();

        assertEquals("PHONE", row.get("name"));
    }

    @Test
    void paginatedExpressionsKeepTheirAliasesAndValuesOnRootAndChild() {
        var rootName = DSL.field(DSL.name("r", "name"), String.class);
        var itemName = DSL.field(DSL.name("i", "name"), String.class);
        Map<String, Object> row = query().alias("r").select(
                DSL.field(DSL.name("r", "id"), Integer.class),
                rootName,
                DSL.concat(DSL.upper(rootName), DSL.val("!")).as("displayName"),
                DSL.length(rootName).as("name_length"))
                .with("items", item -> item.alias("i").select(
                        DSL.field(DSL.name("i", "id"), Integer.class),
                        DSL.lower(itemName).as("displayName")))
                .withCount("items", item -> {})
                .get(1, 0).getFirst();

        assertEquals("Phone", row.get("name"));
        assertEquals("PHONE!", row.get("displayName"));
        assertEquals(5, row.get("name_length"));
        assertEquals(2L, count(row, "itemsCount"));
        assertEquals("same name", child(row, "items", 10).get("displayName"));
        assertEquals("same name", child(row, "items", 11).get("displayName"));
    }

    @Test
    void incrementalSelectionsMapExpressionsAndChildFieldsWithFinalAliases() {
        var upperName = DSL.upper(DSL.field(DSL.name("r", "name"), String.class)).as("displayName");
        var row = query().select("id").addSelect(upperName).addSelect("name").alias("r")
                .with("items", item -> item.select("id", "name").removeSelect("name")
                        .addSelect(DSL.inline("child").as("label")).alias("i"))
                .get(1, 0).getFirst();

        assertEquals("Phone", row.get("name"));
        assertEquals("PHONE", row.get("displayName"));
        assertEquals(Map.of("id", 10, "label", "child"), child(row, "items", 10));
    }

    @Test
    void stringSelectionUsesTheFinalTableAliasAndStillValidatesNames() {
        assertThrows(IllegalArgumentException.class, () -> query().select("notAnEntityField"));
        assertEquals(Map.of("id", 1, "name", "Phone"),
                query().select("id", "name").alias("r").get().getFirst());
    }

    @ParameterizedTest
    @ValueSource(booleans = { false, true })
    void rootProjectionsWithoutIdsThrowWhenMappingRows(boolean paginated) {
        QueryBuilder<Root> query = query().select("name");

        RuntimeException exception = assertThrows(RuntimeException.class, () -> {
            if (paginated) {
                query.get(12, 0);
            } else {
                query.get();
            }
        });
        assertTrue(exception.getCause().getMessage().contains("qb_roots_id"));
    }

    @ParameterizedTest
    @ValueSource(booleans = { false, true })
    void childProjectionsWithoutIdsShouldAlsoThrow(boolean paginated) {
        QueryBuilder<Root> query = query().with("items", item -> item.select("name"))
                .with("tags", tag -> tag.select("id"));

        RuntimeException exception = assertThrows(RuntimeException.class, () -> {
            if (paginated) {
                query.get(12, 0);
            } else {
                query.get();
            }
        });
        assertTrue(exception.getCause().getMessage().contains("qb_roots_items_id"));
    }

    private QueryBuilder<Root> query() {
        EntityMetadataRegistry registry = new EntityMetadataRegistry();
        registry.register(new EntityMetadata(Root.class, "qb_roots", columns(), Map.of(
                "items", relationship("items", Item.class, "root_id"),
                "tags", relationship("tags", Tag.class, "root_id"),
                "details", relationship("details", Detail.class, "root_id"),
                "labels", new RelationshipMetadata("labels", Tag.class, RelationshipType.MANY_TO_MANY,
                        "qb_root_tags", "root_id", "tag_id", null)), false));
        registry.register(new EntityMetadata(Item.class, "qb_items", columns(), Map.of(
                "details", relationship("details", Detail.class, "item_id")), false));
        registry.register(new EntityMetadata(Tag.class, "qb_tags", columns(), Map.of(
                "details", relationship("details", Detail.class, "tag_id")), false));
        Map<String, ColumnMetadata> detailColumns = new LinkedHashMap<>(columns());
        detailColumns.put("deleted_at", new ColumnMetadata("deletedAt", "deleted_at", LocalDateTime.class));
        registry.register(new EntityMetadata(Detail.class, "qb_details", detailColumns, Map.of(
                "notes", relationship("notes", Note.class, "detail_id")), true));
        registry.register(new EntityMetadata(Note.class, "qb_notes", columns(), Map.of(), false));
        return new QueryBuilder<Root>(dsl, registry, new ObjectMapper()).query(Root.class);
    }

    private Map<String, ColumnMetadata> columns() {
        return Map.of("id", new ColumnMetadata("id", "id", Integer.class),
                "name", new ColumnMetadata("name", "name", String.class));
    }

    private RelationshipMetadata relationship(String name, Class<?> target, String joinColumn) {
        return new RelationshipMetadata(name, target, RelationshipType.ONE_TO_MANY,
                null, joinColumn, null, null);
    }

    private Map<?, ?> child(Map<?, ?> parent, String relationship, int id) {
        return ((List<?>) parent.get(relationship)).stream()
                .map(value -> (Map<?, ?>) value)
                .filter(value -> Integer.valueOf(id).equals(value.get("id")))
                .findFirst().orElseThrow();
    }

    private long count(Map<?, ?> row, String key) {
        return ((Number) row.get(key)).longValue();
    }

    private static class Root {}
    private static class Item {}
    private static class Tag {}
    private static class Detail {}
    private static class Note {}
}
