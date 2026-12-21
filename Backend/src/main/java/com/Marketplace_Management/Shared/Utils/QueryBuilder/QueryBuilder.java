package com.Marketplace_Management.Shared.Utils.QueryBuilder;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.regex.Pattern;

import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.JoinType;
import org.jooq.Result;
import org.jooq.SQLDialect;
import org.jooq.SelectQuery;
import org.jooq.SortField;
import org.jooq.SortOrder;
import org.jooq.Table;
import org.jooq.conf.ParamType;
import org.jooq.impl.DSL;

import lombok.Data;
import tools.jackson.databind.ObjectMapper;

@Data
public class QueryBuilder<E> {

	private final DSLContext dsl;
	private final EntityMetadataRegistry registry;
	private final RelationshipBuilder relationships;
	private EntityMetadata metadata;
	private String alias;
	private String path;
	// Each output column has one slot. Only string paths follow later table alias changes.
	private record Selection(String path, Field<?> field) {}

	@lombok.Getter(lombok.AccessLevel.NONE)
	@lombok.Setter(lombok.AccessLevel.NONE)
	private Map<String, Selection> selections = new LinkedHashMap<>();
	private Condition condition;
	private final ObjectMapper objectMapper;
	private boolean countMode;
	private boolean withDeleted = false;
	private final Map<String, QueryBuilder<?>> countChildren = new LinkedHashMap<>();

	private final List<SortField<?>> orderFields = new ArrayList<>();

	private final Map<String, QueryBuilder<?>> children = new LinkedHashMap<>();

	public QueryBuilder(DSLContext dsl, EntityMetadataRegistry registry, ObjectMapper objectMapper) {
		this.dsl = dsl;
		this.registry = registry;
		this.objectMapper = objectMapper;
		this.relationships = new RelationshipBuilder(registry);
	}

	// =========================================================
	// QUERY
	// =========================================================

	public QueryBuilder<E> query(Class<?> entityClass) {
		metadata = registry.require(entityClass);

		if (path == null) {
			path = metadata.getTableName();
		}

		return this;
	}

	public QueryBuilder<E> alias(String alias) {
		this.alias = alias;
		return this;
	}

	QueryBuilder<E> path(String path) {
		this.path = path;
		return this;
	}

	public String getRawSql() {
		var query = Objects.requireNonNull(
				DSL.using(SQLDialect.POSTGRES)
						.parser()
						.parseQuery(this.build().getSQL(ParamType.INLINED)),
				"Parsed query must not be null");

		return query.getSQL(ParamType.INLINED)
				.replace("\"", "");
	}

	public long count() {

		SelectQuery<?> query = dsl.selectQuery();
		Table<?> rootTable = resolveTable();
		query.addSelect(DSL.countDistinct(resolveField("id")).as("total"));
		query.addFrom(rootTable);
		addJoins(query, rootTable, metadata, this);

		if (condition != null) {
			query.addConditions(condition);
		}

		query.addConditions(softDeleteCondition());
		Long total = query.fetchOne("total", Long.class);

		return total != null ? total : 0L;
	}

	public QueryBuilder<E> withDeleted() {
		this.withDeleted = true;
		return this;
	}

	String getEffectiveAlias() {
		if (alias != null && !alias.isBlank()) {
			return sanitizeAlias(alias);
		}

		if (path != null && !path.isBlank()) {
			return sanitizeAlias(path);
		}

		return sanitizeAlias(metadata.getTableName());
	}

	private String sanitizeAlias(String value) {
		return value.replace(".", "_")
				.replace("-", "_")
				.replace(" ", "_");
	}

	// =========================================================
	// SELECT
	// =========================================================

	public QueryBuilder<E> select(String... fields) {
		selections = resolveSelections(fields);
		return this;
	}

	/** Use as(...) to give computed fields a stable key in the mapped result. */
	public QueryBuilder<E> select(Field<?>... fields) {
		setSelectedFields(fields);
		return this;
	}

	public void setSelectedFields(Field<?>[] fields) {
		selections.clear();
		if (fields != null) {
			addSelect(fields);
		}
	}

	public Field<?>[] getSelectedFields() {
		return selections.isEmpty() ? null : projectionFields();
	}

	private Map<String, Selection> resolveSelections(String[] fields) {
		Map<String, Selection> resolved = new LinkedHashMap<>();
		for (String path : fields) {
			Field<?> field = resolveField(path);
			resolved.putIfAbsent(field.getName(), new Selection(path, field));
		}
		return resolved;
	}

	/** Appends to the explicit selection, keeping the first occurrence of each output name. */
	public QueryBuilder<E> addSelect(String... fields) {
		resolveSelections(fields).forEach(selections::putIfAbsent);
		return this;
	}

	public QueryBuilder<E> addSelect(Field<?>... fields) {
		for (Field<?> field : fields) {
			selections.putIfAbsent(field.getName(), new Selection(null, field));
		}
		return this;
	}

	/** Removes entity fields or expression aliases. Without select(), starts from all entity columns. */
	public QueryBuilder<E> removeSelect(String... fields) {
		var current = selections.isEmpty()
				? resolveSelections(metadata.getColumns().keySet().toArray(String[]::new))
				: selections;
		List<String> columns = Arrays.stream(fields)
				.map(name -> current.containsKey(name) ? name : resolveField(name).getName())
				.toList();
		if (columns.containsAll(current.keySet())) {
			throw new IllegalArgumentException("Cannot remove all selected fields");
		}
		current.keySet().removeAll(columns);
		selections = current;
		return this;
	}

	public QueryBuilder<E> removeSelect(Field<?>... fields) {
		return removeSelect(Arrays.stream(fields).map(Field::getName).toArray(String[]::new));
	}

	Field<?>[] projectionFields() {
		if (selections.isEmpty()) {
			return metadata.getColumns().values().stream()
					.map(column -> DSL.field(DSL.name(getEffectiveAlias(), column.getColumnName())))
					.toArray(Field<?>[]::new);
		}
		return selections.values().stream()
				.map(selection -> selection.path() == null ? selection.field() : resolveField(selection.path()))
				.toArray(Field<?>[]::new);
	}

	// =========================================================
	// WHERE
	// =========================================================

	public QueryBuilder<E> where(Condition condition) {
		this.condition = this.condition == null
				? condition
				: this.condition.and(condition);

		return this;
	}

	public QueryBuilder<E> where(String field, String operator, Object value) {
		return where(buildCondition(field, operator, value));
	}

	public QueryBuilder<E> orWhere(Condition condition) {
		this.condition = this.condition == null ? condition : this.condition.or(condition);
		return this;
	}

	public QueryBuilder<E> orWhere(String field, String operator, Object value) {
		return orWhere(buildCondition(field, operator, value));
	}

	/** Adds the callback's conditions as an AND group. Empty groups are ignored. */
	public QueryBuilder<E> whereGroup(Consumer<QueryBuilder<E>> callback) {
		Condition groupCondition = buildGroupCondition(callback);
		return groupCondition == null ? this : where(groupCondition);
	}

	/** Adds the callback's conditions as an OR group. Empty groups are ignored. */
	public QueryBuilder<E> orWhereGroup(Consumer<QueryBuilder<E>> callback) {
		Condition groupCondition = buildGroupCondition(callback);
		return groupCondition == null ? this : orWhere(groupCondition);
	}

	private Condition buildGroupCondition(Consumer<QueryBuilder<E>> callback) {
		QueryBuilder<E> group = new QueryBuilder<>(dsl, registry, objectMapper);
		group.metadata = metadata;
		group.alias = alias;
		group.path = path;
		// Groups resolve fields against relationships already configured on this query.
		group.children.putAll(children);
		callback.accept(group);
		return group.condition;
	}

	// =========================================================
	// ORDER BY
	// =========================================================

	public QueryBuilder<E> orderBy(String field, String direction) {

		SortOrder order = switch (direction.toUpperCase()) {
			case "ASC" -> SortOrder.ASC;
			case "DESC" -> SortOrder.DESC;
			default -> throw new IllegalArgumentException(
					"Unsupported sort direction: " + direction);
		};

		Field<?> resolvedField = resolveField(field);
		orderFields.add(resolvedField.sort(order));

		return this;
	}

	public QueryBuilder<E> orderBy(SortField<?>... fields) {
		orderFields.addAll(Arrays.asList(fields));
		return this;
	}

	// =========================================================
	// RELATIONSHIPS
	// =========================================================

	public QueryBuilder<E> with(String relationshipName, Consumer<QueryBuilder<?>> callback) {
		if (metadata == null) {
			throw new IllegalStateException("Call query() before with()");
		}

		RelationshipMetadata relationship = metadata.getRelationships().get(relationshipName);

		if (relationship == null) {
			throw new IllegalArgumentException("Unknown relationship: " + relationshipName);
		}

		String childPath = buildChildPath(relationshipName);

		QueryBuilder<?> child = new QueryBuilder<>(dsl, registry, objectMapper)
				.query(relationship.getTargetEntity())
				.path(childPath);

		callback.accept(child);
		children.put(relationshipName, child);

		return this;
	}

	public QueryBuilder<E> withCount(String relationshipName, Consumer<QueryBuilder<?>> callback) {
		if (metadata == null) {
			throw new IllegalStateException("Call query() before withCount()");
		}

		RelationshipMetadata relationship = metadata.getRelationships().get(relationshipName);

		if (relationship == null) {
			throw new IllegalArgumentException(
					"Unknown relationship: " + relationshipName);
		}

		String childPath = buildChildPath(relationshipName);

		QueryBuilder<?> child = new QueryBuilder<>(dsl, registry, objectMapper)
				.query(relationship.getTargetEntity())
				.path(childPath);

		callback.accept(child);

		countChildren.put(relationshipName, child);

		return this;
	}

	public QueryBuilder<E> when(boolean condition, Consumer<QueryBuilder<E>> callback) {
		if (condition) {
			callback.accept(this);
		}

		return this;
	}

	private String buildChildPath(String relationshipName) {
		return getEffectiveAlias() + "_" + relationshipName;
	}

	public SelectQuery<?> build() {
		if (metadata == null) {
			throw new IllegalStateException(
					"Entity is not specified. Call query() first.");
		}

		SelectQuery<?> query = dsl.selectQuery();
		Table<?> rootTable = resolveTable();

		if (countMode) {
			query.addSelect(DSL.countDistinct(resolveField("id")).as("total"));

			query.addFrom(rootTable);
			addJoins(query, rootTable, metadata, this);

			if (condition != null) {
				query.addConditions(condition);
			}

			query.addConditions(softDeleteCondition());

			return query;
		}

		applySelect(query);
		query.addFrom(rootTable);
		addJoins(query, rootTable, metadata, this);

		if (condition != null) {
			query.addConditions(condition);
		}

		query.addConditions(softDeleteCondition());

		if (!orderFields.isEmpty()) {
			query.addOrderBy(orderFields);
		}

		return query;
	}

	// =========================================================
	// EXECUTION
	// =========================================================

	public Result<?> execute() {
		return build().fetch();
	}

	public Result<?> execute(int limit, int offset) {
		SelectQuery<?> query = build();
		query.addLimit(limit);
		query.addOffset(offset);
		return query.fetch();
	}

	public List<Map<String, Object>> get() {
		return structureResult(execute());
	}

	public List<Map<String, Object>> get(int limit, int offset) {

		List<?> ids = fetchPageIds(limit, offset);

		if (ids.isEmpty()) {
			return List.of();
		}

		Condition pageCondition = resolveField("id").in(ids);

		SelectQuery<?> query = build();
		query.addConditions(pageCondition);

		Map<Object, Map<String, Object>> entitiesById = new LinkedHashMap<>();
		String primaryKeyField = resolvePrimaryKeyFieldName(metadata);
		for (Map<String, Object> entity : structureResult(query.fetch())) {
			entitiesById.put(entity.get(primaryKeyField), entity);
		}

		List<Map<String, Object>> page = new ArrayList<>(ids.size());
		for (Object id : ids) {
			Map<String, Object> entity = entitiesById.get(id);
			if (entity != null) {
				page.add(entity);
			}
		}
		return page;
	}

	public <T> T to(Map<String, Object> data, Class<T> clazz) {
		return objectMapper.convertValue(data, clazz);
	}

	private List<?> fetchPageIds(int limit, int offset) {

		SelectQuery<?> candidates = dsl.selectQuery();
		Table<?> rootTable = resolveTable();
		Field<?> rootId = resolveField("id");
		candidates.addSelect(rootId.as("qb_page_id"));

		List<SortField<?>> pageOrder = new ArrayList<>();
		for (int i = 0; i < orderFields.size(); i++) {
			SortField<?> order = orderFields.get(i);
			String sortAlias = "qb_page_sort_" + i;
			candidates.addSelect(order.$field().as(sortAlias));
			pageOrder.add(order.$field(DSL.field(DSL.name("qb_page", sortAlias))));
		}

		List<SortField<?>> candidateOrder = new ArrayList<>(orderFields);
		candidateOrder.add(rootId.asc());
		// Keep the first joined row per root in the requested sort order before paging.
		candidates.addSelect(DSL.rowNumber().over().partitionBy(rootId)
				.orderBy(candidateOrder).as("qb_page_row"));
		candidates.addFrom(rootTable);

		addJoins(candidates, rootTable, metadata, this);

		if (condition != null) {
			candidates.addConditions(condition);
		}

		candidates.addConditions(softDeleteCondition());

		SelectQuery<?> query = dsl.selectQuery();
		Field<?> pageId = DSL.field(DSL.name("qb_page", "qb_page_id"));
		query.addSelect(pageId);
		query.addFrom(candidates.asTable("qb_page"));
		query.addConditions(DSL.field(DSL.name("qb_page", "qb_page_row"), Integer.class).eq(DSL.inline(1)));
		pageOrder.add(pageId.asc());
		query.addOrderBy(pageOrder);

		query.addLimit(limit);
		query.addOffset(offset);

		return query.fetch(pageId);
	}

	private void applySelect(SelectQuery<?> query) {

		if (countMode) {
			query.addSelect(
					resolveField("id").as(
							getEffectiveAlias()
									+ "_"
									+ resolvePrimaryKeyColumn(metadata)));
			return;
		}

		List<Field<?>> fields = new ArrayList<>();
		addNodeSelectFields(fields, this);

		if (fields.isEmpty()) {
			query.addSelect(DSL.field("*"));
		} else {
			query.addSelect(fields);
		}
	}

	private void addNodeSelectFields(List<Field<?>> fields, QueryBuilder<?> node) {
		String nodeAlias = node.getEffectiveAlias();
		for (Field<?> field : node.projectionFields()) {
			fields.add(field.as(nodeAlias + "_" + field.getName()));
		}

		addCountFields(fields, node);

		for (QueryBuilder<?> child : node.children.values()) {
			addNodeSelectFields(fields, child);
		}
	}

	// =========================================================
	// JOINS
	// =========================================================

	private void addJoins(SelectQuery<?> query, Table<?> sourceTable, EntityMetadata sourceMetadata,
			QueryBuilder<?> parent) {

		for (Map.Entry<String, QueryBuilder<?>> entry : parent.children.entrySet()) {
			String relationshipName = entry.getKey();
			QueryBuilder<?> child = entry.getValue();

			RelationshipMetadata relationship = sourceMetadata
					.getRelationships()
					.get(relationshipName);

			if (relationship == null) {
				throw new IllegalArgumentException("Unknown relationship: " + relationshipName);
			}

			addJoin(query, sourceTable, sourceMetadata, child, relationship);
		}

	}

	private void addCountFields(List<Field<?>> fields, QueryBuilder<?> node) {

		for (Map.Entry<String, QueryBuilder<?>> entry : node.countChildren.entrySet()) {

			String relationshipName = entry.getKey();
			QueryBuilder<?> child = entry.getValue();
			RelationshipMetadata relationship = node.metadata.getRelationships().get(relationshipName);

			// Correlate each count with its node so eager joins cannot split or multiply it.
			Table<?> sourceTable = DSL.table(DSL.name(node.metadata.getTableName()))
					.as(node.getEffectiveAlias() + "_count_source");
			SelectQuery<?> countQuery = dsl.selectQuery();
			countQuery.addSelect(DSL.countDistinct(child.resolveField("id")));
			countQuery.addFrom(sourceTable);
			addJoin(countQuery, sourceTable, node.metadata, child, relationship);
			countQuery.addConditions(DSL.condition("{0} = {1}",
					relationships.field(sourceTable, resolvePrimaryKeyColumn(node.metadata)),
					node.resolveField("id")));

			fields.add(countQuery.asField(countFieldAlias(node, relationshipName)));
		}
	}

	private String countFieldAlias(QueryBuilder<?> node, String relationshipName) {
		String columnName = relationshipName + "_count";
		return node == this ? columnName : node.getEffectiveAlias() + "_" + columnName;
	}

	private void addJoin(SelectQuery<?> query, Table<?> sourceTable, EntityMetadata sourceMetadata,
			QueryBuilder<?> child, RelationshipMetadata relationship) {

		Table<?> targetTable = relationships.resolveTargetTable(relationship, child.getEffectiveAlias());

		switch (relationship.getType()) {
			case ONE_TO_ONE, MANY_TO_ONE, ONE_TO_MANY -> {
				Condition joinCondition = relationships.buildJoinCondition(sourceTable, targetTable, sourceMetadata,
						relationship);

				if (child.condition != null) {
					joinCondition = joinCondition.and(child.condition);
				}

				joinCondition = joinCondition.and(child.softDeleteCondition());

				query.addJoin(targetTable, JoinType.LEFT_OUTER_JOIN, joinCondition);

				addJoins(query, targetTable, child.metadata, child);
			}

			case MANY_TO_MANY -> {
				Table<?> joinTable = relationships.resolveJoinTable(relationship);

				if (joinTable == null) {
					throw new IllegalArgumentException(
							"Many-to-many relationship requires join table: "
									+ relationship.getFieldName());
				}

				Condition sourceToJoin = relationships.buildSourceToJoinCondition(sourceTable, joinTable,
						sourceMetadata, relationship);

				query.addJoin(joinTable, JoinType.LEFT_OUTER_JOIN, sourceToJoin);

				EntityMetadata targetMetadata = registry.require(
						relationship.getTargetEntity());

				Condition joinToTarget = relationships.buildJoinToTargetCondition(joinTable, targetTable,
						targetMetadata, relationship);

				if (child.condition != null) {
					joinToTarget = joinToTarget.and(child.condition);
				}

				joinToTarget = joinToTarget.and(child.softDeleteCondition());

				query.addJoin(targetTable, JoinType.LEFT_OUTER_JOIN, joinToTarget);

				addJoins(query, targetTable, targetMetadata, child);
			}
		}
	}

	// =========================================================
	// CONDITION
	// =========================================================

	private Condition buildCondition(String fieldName, String operator, Object value) {
		Field<?> field = resolveField(fieldName);

		return switch (operator.toUpperCase()) {
			case "=" -> DSL.condition("{0} = {1}", field, value);
			case "!=" -> DSL.condition("{0} <> {1}", field, value);
			case ">" -> DSL.condition("{0} > {1}", field, value);
			case ">=" -> DSL.condition("{0} >= {1}", field, value);
			case "<" -> DSL.condition("{0} < {1}", field, value);
			case "<=" -> DSL.condition("{0} <= {1}", field, value);
			case "LIKE" -> field.like(value.toString());
			case "ILIKE" -> field.likeIgnoreCase(value.toString());
			case "NOT LIKE" -> field.notLike(value.toString());
			case "NOT ILIKE" -> field.notLikeIgnoreCase(value.toString());
			case "IN" -> field.in((Collection<?>) value);
			case "NOT IN" -> field.notIn((Collection<?>) value);
			case "IS NULL" -> field.isNull();
			case "IS NOT NULL" -> field.isNotNull();
			default -> throw new IllegalArgumentException("Unsupported operator: " + operator);
		};
	}

	private Condition softDeleteCondition() {
		if (withDeleted || !metadata.hasSoftDelete()) {
			return DSL.noCondition();
		}

		ColumnMetadata deletedAt = metadata.getColumns().get("deleted_at");

		if (deletedAt == null) {
			return DSL.noCondition();
		}

		return DSL.field(DSL.name(getEffectiveAlias(), deletedAt.getColumnName())).isNull();
	}

	// =========================================================
	// FIELD RESOLUTION
	// =========================================================

	private Field<?> resolveField(String fieldName) {
		if (fieldName.contains(".")) {
			String[] parts = fieldName.split("\\.", 2);
			String relationshipName = parts[0];
			String targetField = parts[1];

			QueryBuilder<?> child = children.get(relationshipName);

			if (child == null) {
				throw new IllegalArgumentException("Unknown relationship: " + relationshipName);
			}

			return child.resolveField(targetField);
		}

		ColumnMetadata column = metadata.getColumns().get(fieldName);

		if (column == null) {
			throw new IllegalArgumentException(
					"Unknown field: " + fieldName + " for entity " + metadata.getTableName());
		}

		return DSL.field(DSL.name(getEffectiveAlias(), column.getColumnName()));
	}

	// =========================================================
	// TABLE
	// =========================================================

	private Table<?> resolveTable() {
		Table<?> table = DSL.table(DSL.name(metadata.getTableName()));
		return table.as(getEffectiveAlias());
	}

	// =========================================================
	// RESULT STRUCTURING
	// =========================================================

	private List<Map<String, Object>> structureResult(Result<?> result) {
		Map<Object, Map<String, Object>> grouped = new LinkedHashMap<>();

		String rootAlias = getEffectiveAlias();
		String rootPrimaryKey = resolvePrimaryKeyColumn(metadata);

		try {
			for (org.jooq.Record record : result) {
				String rootIdField = rootAlias + "_" + rootPrimaryKey;
				Object rootId = record.get(rootIdField);

				if (rootId == null) {
					continue;
				}

				Map<String, Object> entity = grouped.computeIfAbsent(rootId, k -> new LinkedHashMap<>());

				extractNodeFields(record, this, entity);
				extractChildren(record, this, entity);
			}
		} catch (Exception e) {
			System.err.println("Error in structureResult: " + e.getMessage());
			throw new RuntimeException("Failed to structure result", e);
		}

		return new ArrayList<>(grouped.values());
	}

	private void extractNodeFields(org.jooq.Record record, QueryBuilder<?> node, Map<String, Object> target) {
		String nodeAlias = node.getEffectiveAlias();

		if (!node.selections.isEmpty()) {

			for (String columnName : node.selections.keySet()) {

				String fieldName = node.metadata.getColumns().values().stream()
						.filter(c -> c.getColumnName().equals(columnName))
						.map(ColumnMetadata::getFieldName)
						.findFirst()
						.orElse(columnName);
				String fieldAlias = nodeAlias + "_" + columnName;

				Object value = record.get(fieldAlias);

				if (value != null) {
					target.put(fieldName, value);
				}
			}

		} else {

			for (ColumnMetadata column : node.metadata.getColumns().values()) {

				String fieldName = column.getFieldName();
				String columnName = column.getColumnName();

				Object value = record.get(nodeAlias + "_" + columnName);

				if (value != null) {
					target.put(fieldName, value);
				}
			}
		}

		addCountResults(record, node, target);
	}

	private void addCountResults(org.jooq.Record record, QueryBuilder<?> node, Map<String, Object> target) {

		for (String relationshipName : node.countChildren.keySet()) {

			String columnName = relationshipName + "_count";
			Object value = record.get(countFieldAlias(node, relationshipName));

			if (value != null) {
				target.put(
						Pattern.compile("_(.)").matcher(columnName).replaceAll(match -> match.group(1).toUpperCase()),
						value);
			}
		}
	}

	private void extractChildren(org.jooq.Record record, QueryBuilder<?> parent, Map<String, Object> parentData) {

		for (Map.Entry<String, QueryBuilder<?>> entry : parent.children.entrySet()) {
			String relationshipName = entry.getKey();
			QueryBuilder<?> child = entry.getValue();

			RelationshipMetadata relationship = parent.metadata.getRelationships().get(relationshipName);

			if (relationship == null) {
				continue;
			}

			String primaryKeyField = resolvePrimaryKeyFieldName(child.metadata);
			String childIdField = child.getEffectiveAlias() + "_" + resolvePrimaryKeyColumn(child.metadata);
			// A missing ID column must fail; a null ID represents an absent LEFT JOIN row.
			Object childId = record.get(childIdField);
			if (childId == null) {
				continue;
			}

			Map<String, Object> childData = new LinkedHashMap<>();
			extractNodeFields(record, child, childData);

			if (relationship.getType() == RelationshipType.ONE_TO_MANY
					|| relationship.getType() == RelationshipType.MANY_TO_MANY) {

				@SuppressWarnings("unchecked")
				List<Map<String, Object>> relatedList = (List<Map<String, Object>>) parentData
						.computeIfAbsent(relationshipName, k -> new ArrayList<>());

				Map<String, Object> existingChild = findEntity(relatedList, childId, primaryKeyField);

				if (existingChild == null) {
					relatedList.add(childData);
				} else {
					existingChild.putAll(childData);
					childData = existingChild;
				}
			} else {
				@SuppressWarnings("unchecked")
				Map<String, Object> existingChild = (Map<String, Object>) parentData.get(relationshipName);

				if (existingChild == null) {
					parentData.put(relationshipName, childData);
				} else {
					existingChild.putAll(childData);
					childData = existingChild;
				}
			}

			// Merge descendants into the retained child across all rows of the join.
			extractChildren(record, child, childData);
		}
	}

	private Map<String, Object> findEntity(List<Map<String, Object>> entities, Object id, String primaryKeyField) {
		if (id == null) {
			return null;
		}

		for (Map<String, Object> entity : entities) {
			Object existingId = entity.get(primaryKeyField);

			if (id.equals(existingId)) {
				return entity;
			}
		}

		return null;
	}

	private String resolvePrimaryKeyColumn(EntityMetadata entityMetadata) {
		ColumnMetadata id = entityMetadata.getColumns().get("id");

		if (id == null) {
			throw new IllegalStateException(
					"Entity " + entityMetadata.getTableName() + " does not contain an 'id' field.");
		}

		return id.getColumnName();
	}

	private String resolvePrimaryKeyFieldName(EntityMetadata entityMetadata) {
		ColumnMetadata id = entityMetadata.getColumns().get("id");
		return id != null ? id.getFieldName() : "id";
	}
}
