package com.example.spring_ai_quickstart.db;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * [8단계 실무 리팩터링] 하드코딩 Map 대신 PostgreSQL 메타데이터(Single Source of Truth)를
 * 동적으로 읽어 캐싱하는 데이터 사전(Data Dictionary) 카탈로그.
 *
 * 동적 로드 대상 4가지:
 * 1) PostgreSQL COMMENT ON TABLE / COMMENT ON COLUMN (pg_description)
 * 2) PostgreSQL 외래키(FK) 조인 관계 (information_schema)
 * 3) common_codes 공통코드 테이블 (코드값 -> 한글명)
 * 4) data_dictionary 표준 용어/파생 KPI 사전 테이블 (집계 컬럼 한글명 + 사내 KPI 공식)
 */
@Component
public class DbMetadataCatalog {

	private static final Logger log = LoggerFactory.getLogger(DbMetadataCatalog.class);

	private static final List<String> BUSINESS_TABLES = List.of(
			"departments", "employees", "customers", "products", "orders", "order_items");

	private final JdbcTemplate jdbcTemplate;

	private volatile MetadataSnapshot snapshot;

	public DbMetadataCatalog(JdbcTemplate jdbcTemplate) {
		this.jdbcTemplate = jdbcTemplate;
	}

	/**
	 * 현재 캐시된 메타데이터 반환 (최초 호출 시 자동 로드)
	 */
	public MetadataSnapshot getSnapshot() {
		MetadataSnapshot current = this.snapshot;
		if (current == null) {
			synchronized (this) {
				current = this.snapshot;
				if (current == null) {
					current = loadFromDatabase();
					this.snapshot = current;
				}
			}
		}
		return current;
	}

	/**
	 * DBA가 DB 코멘트/공통코드/용어사전을 수정했을 때 재배포 없이 캐시 즉시 갱신
	 */
	public synchronized MetadataSnapshot refresh() {
		MetadataSnapshot fresh = loadFromDatabase();
		this.snapshot = fresh;
		log.info("[DB-Metadata] 메타데이터 카탈로그 갱신 완료 — 테이블 {}개, 컬럼/용어 매핑 {}건, 공통코드 그룹 {}개, FK {}건",
				fresh.tables().size(),
				fresh.columnKoreanLabels().size(),
				fresh.commonCodes().size(),
				fresh.foreignKeys().size());
		return fresh;
	}

	/**
	 * AI(getDatabaseSchema)에 전달할 실시간 DB 스키마 + FK + 공통코드 + KPI 공식 프롬프트 생성
	 */
	public String buildSchemaPromptText() {
		MetadataSnapshot meta = getSnapshot();
		StringBuilder sb = new StringBuilder();
		sb.append("=== PostgreSQL ERP 스키마 (DB 메타데이터 실시간 조회, 데이터 기간: 2026-01-01 ~ 2026-12-31) ===\n");

		for (TableMeta table : meta.tables()) {
			sb.append("\n[테이블] ").append(table.tableName());
			if (!table.comment().isBlank()) {
				sb.append(" — ").append(table.comment());
			}
			sb.append("\n");
			for (ColumnMeta col : table.columns()) {
				sb.append("  - ").append(col.columnName())
						.append(" (").append(col.dataType()).append(")");
				if (!col.comment().isBlank()) {
					sb.append(" : ").append(col.comment());
				}
				sb.append("\n");
			}
		}

		if (!meta.foreignKeys().isEmpty()) {
			sb.append("\n=== 외래키(JOIN) 관계 (DB 제약조건 메타데이터) ===\n");
			for (String fk : meta.foreignKeys()) {
				sb.append("  - ").append(fk).append("\n");
			}
		}

		if (!meta.commonCodes().isEmpty()) {
			sb.append("\n=== 공통코드 마스터 (common_codes 테이블) ===\n");
			for (Map.Entry<String, Map<String, String>> entry : meta.commonCodes().entrySet()) {
				sb.append("  - ").append(entry.getKey()).append(": ").append(entry.getValue()).append("\n");
			}
		}

		if (!meta.kpiRules().isEmpty()) {
			sb.append("\n=== 표준 파생 지표 및 KPI 공식 (data_dictionary 테이블) ===\n");
			for (Map<String, String> rule : meta.kpiRules()) {
				sb.append("  - ").append(rule.get("termKey"))
						.append(" (").append(rule.get("koreanName")).append("): ")
						.append(rule.get("businessRule")).append("\n");
			}
		}

		return sb.toString();
	}

	/**
	 * 영문 컬럼명을 DB 컬럼 코멘트 + data_dictionary 기반으로 한글명 변환
	 */
	public String resolveColumnLabel(String rawCol) {
		if (rawCol == null) {
			return "";
		}
		String lower = rawCol.toLowerCase(Locale.ROOT);
		return getSnapshot().columnKoreanLabels().getOrDefault(lower, rawCol);
	}

	/**
	 * 컬럼명과 코드값을 common_codes 기반으로 한글명 변환 (예: status='COMPLETED' -> '완료')
	 */
	public String resolveCodeLabel(String rawCol, String rawValue) {
		if (rawCol == null || rawValue == null) {
			return rawValue;
		}
		String lowerCol = rawCol.toLowerCase(Locale.ROOT);
		String codeKey = rawValue.trim().toUpperCase(Locale.ROOT);
		Map<String, Map<String, String>> groups = getSnapshot().commonCodes();

		if ((lowerCol.equals("status") || lowerCol.contains("상태")) && groups.containsKey("ORDER_STATUS")) {
			return groups.get("ORDER_STATUS").getOrDefault(codeKey, rawValue);
		}
		if ((lowerCol.equals("grade") || lowerCol.contains("등급")) && groups.containsKey("CUSTOMER_GRADE")) {
			return groups.get("CUSTOMER_GRADE").getOrDefault(codeKey, rawValue);
		}
		return rawValue;
	}

	private MetadataSnapshot loadFromDatabase() {
		// 1) PostgreSQL 테이블·컬럼 코멘트 동적 조회
		List<Map<String, Object>> colRows = this.jdbcTemplate.queryForList("""
				SELECT c.table_name,
				       c.column_name,
				       c.data_type,
				       COALESCE(obj_description((quote_ident(c.table_schema) || '.' || quote_ident(c.table_name))::regclass, 'pg_class'), '') AS table_comment,
				       COALESCE(col_description((quote_ident(c.table_schema) || '.' || quote_ident(c.table_name))::regclass, c.ordinal_position), '') AS column_comment
				  FROM information_schema.columns c
				 WHERE c.table_schema = 'public'
				   AND c.table_name IN ('departments', 'employees', 'customers', 'products', 'orders', 'order_items')
				 ORDER BY c.table_name, c.ordinal_position
				""");

		Map<String, String> tableComments = new LinkedHashMap<>();
		Map<String, List<ColumnMeta>> tableColsMap = new LinkedHashMap<>();
		Map<String, String> columnLabels = new LinkedHashMap<>();

		for (Map<String, Object> row : colRows) {
			String table = String.valueOf(row.get("table_name"));
			String col = String.valueOf(row.get("column_name"));
			String type = String.valueOf(row.get("data_type"));
			String tComment = String.valueOf(row.get("table_comment"));
			String cComment = String.valueOf(row.get("column_comment"));

			tableComments.putIfAbsent(table, tComment);
			tableColsMap.computeIfAbsent(table, k -> new ArrayList<>())
					.add(new ColumnMeta(col, type, cComment));

			if (!cComment.isBlank()) {
				columnLabels.putIfAbsent(col.toLowerCase(Locale.ROOT), cComment);
			}
		}

		List<TableMeta> tables = new ArrayList<>();
		for (String tName : BUSINESS_TABLES) {
			if (tableColsMap.containsKey(tName)) {
				tables.add(new TableMeta(
						tName,
						tableComments.getOrDefault(tName, ""),
						Collections.unmodifiableList(tableColsMap.get(tName))));
			}
		}

		// 2) PostgreSQL FK 제약조건 동적 조회 (업무 6개 테이블만 허용 — ai_session 등 내부 테이블 제외)
		List<String> foreignKeys = this.jdbcTemplate.queryForList("""
				SELECT kcu.table_name || '.' || kcu.column_name || ' -> ' || ccu.table_name || '.' || ccu.column_name AS fk_rel
				  FROM information_schema.table_constraints tc
				  JOIN information_schema.key_column_usage kcu
				    ON tc.constraint_name = kcu.constraint_name AND tc.table_schema = kcu.table_schema
				  JOIN information_schema.constraint_column_usage ccu
				    ON ccu.constraint_name = tc.constraint_name AND ccu.table_schema = tc.table_schema
				 WHERE tc.constraint_type = 'FOREIGN KEY'
				   AND tc.table_schema = 'public'
				   AND kcu.table_name IN ('departments', 'employees', 'customers', 'products', 'orders', 'order_items')
				 ORDER BY kcu.table_name, kcu.column_name
				""", String.class);

		// 3) common_codes 공통코드 동적 조회
		Map<String, Map<String, String>> commonCodes = new LinkedHashMap<>();
		try {
			List<Map<String, Object>> codeRows = this.jdbcTemplate.queryForList("""
					SELECT group_code, code_value, code_name
					  FROM common_codes
					 ORDER BY group_code, sort_order, code_value
					""");
			for (Map<String, Object> row : codeRows) {
				String group = String.valueOf(row.get("group_code"));
				String val = String.valueOf(row.get("code_value"));
				String name = String.valueOf(row.get("code_name"));
				commonCodes.computeIfAbsent(group, k -> new LinkedHashMap<>()).put(val, name);
			}
		}
		catch (Exception e) {
			log.warn("[DB-Metadata] common_codes 조회 건너뜀: {}", e.getMessage());
		}

		// 4) data_dictionary 표준 용어/KPI 사전 동적 조회
		List<Map<String, String>> kpiRules = new ArrayList<>();
		try {
			List<Map<String, Object>> ddRows = this.jdbcTemplate.queryForList("""
					SELECT term_key, korean_name, category, COALESCE(business_rule, '') AS business_rule
					  FROM data_dictionary
					 ORDER BY category, term_key
					""");
			for (Map<String, Object> row : ddRows) {
				String termKey = String.valueOf(row.get("term_key"));
				String korName = String.valueOf(row.get("korean_name"));
				String rule = String.valueOf(row.get("business_rule"));
				columnLabels.putIfAbsent(termKey.toLowerCase(Locale.ROOT), korName);
				if (!rule.isBlank()) {
					kpiRules.add(Map.of(
							"termKey", termKey,
							"koreanName", korName,
							"businessRule", rule));
				}
			}
		}
		catch (Exception e) {
			log.warn("[DB-Metadata] data_dictionary 조회 건너뜀: {}", e.getMessage());
		}

		return new MetadataSnapshot(
				Collections.unmodifiableList(tables),
				Collections.unmodifiableList(foreignKeys),
				Collections.unmodifiableMap(columnLabels),
				Collections.unmodifiableMap(commonCodes),
				Collections.unmodifiableList(kpiRules));
	}

	public record ColumnMeta(String columnName, String dataType, String comment) {
	}

	public record TableMeta(String tableName, String comment, List<ColumnMeta> columns) {
	}

	public record MetadataSnapshot(
			List<TableMeta> tables,
			List<String> foreignKeys,
			Map<String, String> columnKoreanLabels,
			Map<String, Map<String, String>> commonCodes,
			List<Map<String, String>> kpiRules) {
	}
}
