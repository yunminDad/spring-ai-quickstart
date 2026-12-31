package com.example.spring_ai_quickstart.db;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

import jakarta.annotation.PreDestroy;

/**
 * [8단계 실무 DB 연동] PostgreSQL Text-to-SQL 도구 + 5중 보안 가드레일 + SQL 감사 로그.
 *
 * - getDatabaseSchema(): 업무 6개 테이블 스키마(컬럼 코멘트 포함) + 사람이 정리한 '주요 조인 관계 및 코드값' 제공
 * - 표/그래프 한글명: Java 하드코딩 대신 DB 컬럼 코멘트(col_description) + data_dictionary + common_codes에서 조회
 */
@Component
public class DatabaseAnalyticsTools {

	public static final String QUERY_RESULTS_CONTEXT_KEY = "queryResults";

	private static final Logger log = LoggerFactory.getLogger(DatabaseAnalyticsTools.class);

	private static final int MAX_ROWS = 100;
	private static final int QUERY_TIMEOUT_SECONDS = 5;

	private static final Pattern FORBIDDEN_SQL_KEYWORDS = Pattern.compile(
			"\\b(INSERT|UPDATE|DELETE|DROP|ALTER|TRUNCATE|CREATE|GRANT|REVOKE|COPY|EXECUTE|CALL|DO|MERGE|LOCK|VACUUM|SET|RESET|PG_SLEEP|PG_READ_FILE|PG_TERMINATE_BACKEND)\\b",
			Pattern.CASE_INSENSITIVE);

	private final JdbcTemplate auditJdbcTemplate;
	private final HikariDataSource readOnlyDataSource;
	private final JdbcTemplate readOnlyJdbcTemplate;

	// DB 컬럼 코멘트 + data_dictionary + common_codes 경량 캐시 (최초 1회 로드)
	private volatile Map<String, String> columnLabelsCache;
	private volatile Map<String, Map<String, String>> commonCodesCache;

	public DatabaseAnalyticsTools(
			JdbcTemplate primaryJdbcTemplate,
			@Value("${app.db.readonly.url}") String readOnlyUrl,
			@Value("${app.db.readonly.username}") String readOnlyUser,
			@Value("${app.db.readonly.password}") String readOnlyPassword) {
		this.auditJdbcTemplate = primaryJdbcTemplate;

		HikariConfig config = new HikariConfig();
		config.setPoolName("ai-readonly-pool");
		config.setJdbcUrl(readOnlyUrl);
		config.setUsername(readOnlyUser);
		config.setPassword(readOnlyPassword);
		config.setReadOnly(true);
		config.setMaximumPoolSize(5);
		config.setConnectionTimeout(5_000L);
		this.readOnlyDataSource = new HikariDataSource(config);

		this.readOnlyJdbcTemplate = new JdbcTemplate(this.readOnlyDataSource);
		this.readOnlyJdbcTemplate.setQueryTimeout(QUERY_TIMEOUT_SECONDS);
		this.readOnlyJdbcTemplate.setMaxRows(MAX_ROWS);
	}

	@PreDestroy
	public void shutdown() {
		if (this.readOnlyDataSource != null && !this.readOnlyDataSource.isClosed()) {
			this.readOnlyDataSource.close();
		}
	}

	@Tool(description = "PostgreSQL 사내 ERP 데이터베이스의 테이블, 컬럼(한글 코멘트 포함), 외래키(FK) 관계 및 상태 코드 정보를 조회합니다. SQL을 작성하기 전에 반드시 먼저 호출해 정확한 테이블명과 컬럼명을 확인하세요.")
	public String getDatabaseSchema() {
		log.info("[DB-Tool 호출됨] getDatabaseSchema()");

		String sql = """
				SELECT c.table_name,
				       c.column_name,
				       c.data_type,
				       COALESCE(obj_description((quote_ident(c.table_schema) || '.' || quote_ident(c.table_name))::regclass, 'pg_class'), '') AS table_comment,
				       COALESCE(col_description((quote_ident(c.table_schema) || '.' || quote_ident(c.table_name))::regclass, c.ordinal_position), '') AS column_comment
				FROM information_schema.columns c
				WHERE c.table_schema = 'public'
				  AND c.table_name IN ('departments', 'employees', 'customers', 'products', 'orders', 'order_items')
				ORDER BY c.table_name, c.ordinal_position
				""";

		List<Map<String, Object>> rows = this.readOnlyJdbcTemplate.queryForList(sql);
		Map<String, StringBuilder> grouped = new LinkedHashMap<>();
		for (Map<String, Object> row : rows) {
			String table = String.valueOf(row.get("table_name"));
			String col = String.valueOf(row.get("column_name"));
			String type = String.valueOf(row.get("data_type"));
			String tComment = String.valueOf(row.get("table_comment"));
			String cComment = String.valueOf(row.get("column_comment"));

			String colText = cComment.isBlank()
					? col + "(" + type + ")"
					: col + "(" + type + ", " + cComment + ")";

			grouped.computeIfAbsent(table, k -> new StringBuilder()
					.append("- ").append(k)
					.append(tComment.isBlank() ? "" : " (" + tComment + ")")
					.append(": "))
					.append(colText).append(", ");
		}

		StringBuilder sb = new StringBuilder();
		sb.append("=== PostgreSQL ERP 스키마 (데이터 기간: 2026-01-01 ~ 2026-12-31) ===\n");
		grouped.values().forEach(line -> sb.append(line).append("\n"));
		sb.append("""
				=== 주요 조인 관계 및 코드값 ===
				- employees.dept_id -> departments.dept_id
				- orders.customer_id -> customers.customer_id
				- orders.emp_id -> employees.emp_id
				- order_items.order_id -> orders.order_id
				- order_items.product_id -> products.product_id
				- orders.status 값: 'COMPLETED'(완료 매출), 'RETURNED'(반품), 'CANCELLED'(취소), 'PENDING'(대기)
				- customers.grade 값: 'VIP', 'GOLD', 'SILVER', 'BRONZE'
				- 매출 집계 시 보통 status = 'COMPLETED'를 기준으로 하며, 금액 단위는 원(KRW)입니다.
				""");
		return sb.toString();
	}

	@Tool(description = "PostgreSQL 사내 ERP DB에서 읽기 전용 SELECT SQL을 실행해 결과(최대 100행)를 반환합니다. INSERT/UPDATE/DELETE/DROP 등은 보안 가드레일로 차단됩니다. PostgreSQL 문법을 사용하세요.")
	public String executeReadOnlySql(
			@ToolParam(description = "실행할 PostgreSQL SELECT 쿼리 (세미콜론 없이 단일 SELECT 또는 WITH ... SELECT 문만 허용)") String sql,
			ToolContext toolContext) {
		long startMs = System.currentTimeMillis();
		String sanitized = sql == null ? "" : sql.trim();
		if (sanitized.endsWith(";")) {
			sanitized = sanitized.substring(0, sanitized.length() - 1).trim();
		}

		log.info("[DB-SQL 요청] {}", sanitized);

		// 1단계 보안 가드레일: 앱 레벨 SELECT 화이트리스트 및 금지 키워드 검증
		String violation = validateReadOnlySql(sanitized);
		if (violation != null) {
			log.warn("[DB-SQL 차단] 사유={} | SQL={}", violation, sanitized);
			recordAuditLog(sanitized, "BLOCKED", 0, System.currentTimeMillis() - startMs, violation);
			return "[보안 가드레일 차단] " + violation + " (읽기 전용 SELECT 조회만 허용됩니다.)";
		}

		// 2~4단계 보안 가드레일: ai_readonly 계정 + readOnly 커넥션 + 5초 타임아웃 + 최대 100행 제한
		try {
			List<Map<String, Object>> rows = this.readOnlyJdbcTemplate.queryForList(sanitized);
			long elapsed = System.currentTimeMillis() - startMs;
			log.info("[DB-SQL 성공] {}행 반환 ({}ms)", rows.size(), elapsed);
			recordAuditLog(sanitized, "SUCCESS", rows.size(), elapsed, null);

			if (rows.isEmpty()) {
				return "조회 결과가 0건입니다. 조건이나 코드값(예: status='COMPLETED')을 확인해 보세요.";
			}

			captureQueryResult(toolContext, sanitized, rows);

			StringBuilder result = new StringBuilder();
			result.append("실행된 SQL: ").append(sanitized).append("\n");
			result.append("조회 건수: ").append(rows.size()).append("건");
			if (rows.size() >= MAX_ROWS) {
				result.append(" (보안상 최대 ").append(MAX_ROWS).append("건까지만 반환됨)");
			}
			result.append("\n결과 데이터:\n");
			for (int i = 0; i < rows.size(); i++) {
				result.append(i + 1).append(". ").append(rows.get(i)).append("\n");
			}
			return result.toString();
		}
		catch (Exception ex) {
			long elapsed = System.currentTimeMillis() - startMs;
			Throwable root = NestedExceptionUtils.getMostSpecificCause(ex);
			String rootMsg = root.getMessage() != null ? root.getMessage() : ex.getMessage();
			log.warn("[DB-SQL 오류] ({}ms) {} | SQL={}", elapsed, rootMsg, sanitized);
			recordAuditLog(sanitized, "ERROR", 0, elapsed, rootMsg);
			return "SQL 실행 오류: " + rootMsg
					+ "\ngetDatabaseSchema()로 테이블/컬럼명을 다시 확인하고 PostgreSQL 문법에 맞게 SQL을 수정해 재시도하세요.";
		}
	}

	/**
	 * 최근 AI가 실행(또는 차단)한 SQL 감사 로그 조회
	 */
	public List<Map<String, Object>> getRecentAuditLogs(int limit) {
		int safeLimit = Math.max(1, Math.min(limit, 50));
		return this.auditJdbcTemplate.queryForList("""
				SELECT audit_id,
				       to_char(executed_at AT TIME ZONE 'Asia/Seoul', 'YYYY-MM-DD HH24:MI:SS') AS executed_at,
				       status,
				       row_count,
				       duration_ms,
				       sql_text,
				       error_message
				FROM ai_sql_audit_log
				ORDER BY audit_id DESC
				LIMIT ?
				""", safeLimit);
	}

	private String validateReadOnlySql(String sql) {
		if (sql.isEmpty()) {
			return "SQL이 비어 있습니다.";
		}
		if (sql.contains("--") || sql.contains("/*") || sql.contains("*/")) {
			return "SQL 주석(-- 또는 /* */)은 보안상 허용되지 않습니다.";
		}
		if (sql.contains(";")) {
			return "세미콜론(;)을 이용한 다중 SQL 문장은 허용되지 않습니다.";
		}
		String upper = sql.toUpperCase(Locale.ROOT);
		if (!upper.matches("(?s)^(SELECT|WITH)\\s+.*")) {
			return "SELECT 또는 WITH 문으로 시작하는 조회 쿼리만 허용됩니다.";
		}
		if (FORBIDDEN_SQL_KEYWORDS.matcher(sql).find()) {
			return "데이터 변경 또는 위험 SQL 키워드가 감지되었습니다.";
		}
		return null;
	}

	private void recordAuditLog(String sql, String status, int rowCount, long durationMs, String errorMessage) {
		try {
			this.auditJdbcTemplate.update("""
					INSERT INTO ai_sql_audit_log (sql_text, status, row_count, duration_ms, error_message)
					VALUES (?, ?, ?, ?, ?)
					""", sql, status, rowCount, durationMs, errorMessage);
		}
		catch (Exception e) {
			log.warn("[DB-Audit] 감사 로그 저장 실패: {}", e.getMessage());
		}
	}

	@SuppressWarnings("unchecked")
	private void captureQueryResult(ToolContext toolContext, String sql, List<Map<String, Object>> rows) {
		if (toolContext == null || toolContext.getContext() == null) {
			return;
		}
		Object holder = toolContext.getContext().get(QUERY_RESULTS_CONTEXT_KEY);
		if (!(holder instanceof List<?>)) {
			return;
		}

		List<String> rawColumns = new ArrayList<>(rows.get(0).keySet());

		// AI가 JOIN을 빠뜨리고 ID만 조회한 경우에만 마스터 테이블에서 이름 보강
		boolean hasDeptName = hasAnyColumn(rawColumns, "dept_name", "부서명", "부서");
		boolean hasEmpName = hasAnyColumn(rawColumns, "emp_name", "사원명", "직원명", "담당자", "담당직원");
		boolean hasProductName = hasAnyColumn(rawColumns, "product_name", "상품명", "제품명");
		boolean hasCustomerName = hasAnyColumn(rawColumns, "customer_name", "고객명", "고객사명", "고객사");

		Map<Long, String> deptNames = (!hasDeptName && hasAnyColumn(rawColumns, "dept_id"))
				? loadIdNameMap("SELECT dept_id, dept_name FROM departments") : Map.of();
		Map<Long, String> empNames = (!hasEmpName && hasAnyColumn(rawColumns, "emp_id"))
				? loadIdNameMap("SELECT emp_id, emp_name FROM employees") : Map.of();
		Map<Long, String> productNames = (!hasProductName && hasAnyColumn(rawColumns, "product_id"))
				? loadIdNameMap("SELECT product_id, product_name FROM products") : Map.of();
		Map<Long, String> customerNames = (!hasCustomerName && hasAnyColumn(rawColumns, "customer_id"))
				? loadIdNameMap("SELECT customer_id, customer_name FROM customers") : Map.of();

		Map<String, String> colLabels = getColumnLabels();
		Map<String, Map<String, String>> codeGroups = getCommonCodes();

		List<String> displayColumns = new ArrayList<>(rawColumns.size());
		Map<String, String> rawToDisplay = new LinkedHashMap<>();
		for (String rawCol : rawColumns) {
			String baseLabel = resolveColumnLabel(rawCol, colLabels,
					!deptNames.isEmpty(), !empNames.isEmpty(), !productNames.isEmpty(), !customerNames.isEmpty());
			String uniqueLabel = baseLabel;
			int suffix = 2;
			while (displayColumns.contains(uniqueLabel)) {
				uniqueLabel = baseLabel + "(" + suffix++ + ")";
			}
			displayColumns.add(uniqueLabel);
			rawToDisplay.put(rawCol, uniqueLabel);
		}

		List<Map<String, Object>> normalizedRows = new ArrayList<>(rows.size());
		for (Map<String, Object> row : rows) {
			Map<String, Object> clean = new LinkedHashMap<>();
			for (String rawCol : rawColumns) {
				String displayCol = rawToDisplay.get(rawCol);
				Object resolved = resolveDisplayValue(rawCol, row.get(rawCol), codeGroups,
						deptNames, empNames, productNames, customerNames);
				clean.put(displayCol, resolved);
			}
			normalizedRows.add(clean);
		}

		List<String> numericCols = new ArrayList<>();
		List<String> labelCols = new ArrayList<>();
		for (int i = 0; i < rawColumns.size(); i++) {
			String rawCol = rawColumns.get(i);
			String displayCol = displayColumns.get(i);
			boolean hasValue = false;
			boolean allNumeric = true;
			for (Map<String, Object> row : normalizedRows) {
				Object v = row.get(displayCol);
				if (v == null) {
					continue;
				}
				hasValue = true;
				if (!(v instanceof Number)) {
					allNumeric = false;
					break;
				}
			}

			String lowerRaw = rawCol.toLowerCase(Locale.ROOT);
			String lowerDisp = displayCol.toLowerCase(Locale.ROOT);
			boolean looksLikeIdOrPeriod = lowerRaw.equals("id") || lowerRaw.endsWith("_id")
					|| lowerRaw.contains("year") || lowerRaw.contains("quarter") || lowerRaw.contains("month")
					|| lowerDisp.endsWith("id") || lowerDisp.contains("연도") || lowerDisp.contains("분기")
					|| lowerDisp.equals("월") || lowerDisp.endsWith("월");

			if (hasValue && allNumeric && !looksLikeIdOrPeriod) {
				numericCols.add(displayCol);
			}
			else {
				labelCols.add(displayCol);
			}
		}

		if (labelCols.isEmpty() && displayColumns.size() >= 2) {
			String first = displayColumns.get(0);
			labelCols.add(first);
			numericCols.remove(first);
		}

		String recommended = "table";
		if (!numericCols.isEmpty() && !labelCols.isEmpty() && normalizedRows.size() >= 2 && normalizedRows.size() <= 30) {
			String xCol = labelCols.get(0).toLowerCase(Locale.ROOT);
			boolean timeSeries = xCol.contains("date") || xCol.contains("month") || xCol.contains("quarter")
					|| xCol.contains("year") || xCol.contains("week")
					|| xCol.contains("분기") || xCol.contains("월") || xCol.contains("연도") || xCol.contains("일");
			recommended = timeSeries ? "line" : "bar";
		}

		((List<QueryResultData>) holder).add(
				new QueryResultData(sql, displayColumns, labelCols, numericCols, recommended, normalizedRows));
	}

	/**
	 * PostgreSQL 컬럼 코멘트(col_description) + data_dictionary에서 컬럼 한글명 1회 로드
	 */
	private Map<String, String> getColumnLabels() {
		if (this.columnLabelsCache != null) {
			return this.columnLabelsCache;
		}
		synchronized (this) {
			if (this.columnLabelsCache != null) {
				return this.columnLabelsCache;
			}
			Map<String, String> labels = new LinkedHashMap<>();
			try {
				List<Map<String, Object>> colComments = this.readOnlyJdbcTemplate.queryForList("""
						SELECT c.column_name,
						       COALESCE(col_description((quote_ident(c.table_schema) || '.' || quote_ident(c.table_name))::regclass, c.ordinal_position), '') AS col_comment
						  FROM information_schema.columns c
						 WHERE c.table_schema = 'public'
						   AND c.table_name IN ('departments', 'employees', 'customers', 'products', 'orders', 'order_items')
						""");
				for (Map<String, Object> r : colComments) {
					String col = String.valueOf(r.get("column_name")).toLowerCase(Locale.ROOT);
					String comment = String.valueOf(r.get("col_comment"));
					if (!comment.isBlank()) {
						labels.putIfAbsent(col, comment);
					}
				}
				List<Map<String, Object>> ddRows = this.readOnlyJdbcTemplate.queryForList(
						"SELECT term_key, korean_name FROM data_dictionary");
				for (Map<String, Object> r : ddRows) {
					labels.putIfAbsent(
							String.valueOf(r.get("term_key")).toLowerCase(Locale.ROOT),
							String.valueOf(r.get("korean_name")));
				}
			}
			catch (Exception e) {
				log.warn("[DB-Tool] 컬럼 코멘트/DD 조회 건너뜀: {}", e.getMessage());
			}
			this.columnLabelsCache = labels;
			return labels;
		}
	}

	/**
	 * common_codes 테이블에서 공통코드 한글명 1회 로드
	 */
	private Map<String, Map<String, String>> getCommonCodes() {
		if (this.commonCodesCache != null) {
			return this.commonCodesCache;
		}
		synchronized (this) {
			if (this.commonCodesCache != null) {
				return this.commonCodesCache;
			}
			Map<String, Map<String, String>> groups = new LinkedHashMap<>();
			try {
				List<Map<String, Object>> rows = this.readOnlyJdbcTemplate.queryForList(
						"SELECT group_code, code_value, code_name FROM common_codes");
				for (Map<String, Object> r : rows) {
					String group = String.valueOf(r.get("group_code"));
					String val = String.valueOf(r.get("code_value")).toUpperCase(Locale.ROOT);
					String name = String.valueOf(r.get("code_name"));
					groups.computeIfAbsent(group, k -> new LinkedHashMap<>()).put(val, name);
				}
			}
			catch (Exception e) {
				log.warn("[DB-Tool] common_codes 조회 건너뜀: {}", e.getMessage());
			}
			this.commonCodesCache = groups;
			return groups;
		}
	}

	private String resolveColumnLabel(String rawCol, Map<String, String> colLabels,
			boolean replacedDept, boolean replacedEmp, boolean replacedProduct, boolean replacedCustomer) {
		String lower = rawCol.toLowerCase(Locale.ROOT);
		if (lower.equals("dept_id") && replacedDept) {
			return colLabels.getOrDefault("dept_name", "부서명");
		}
		if (lower.equals("emp_id") && replacedEmp) {
			return colLabels.getOrDefault("emp_name", "사원명");
		}
		if (lower.equals("product_id") && replacedProduct) {
			return colLabels.getOrDefault("product_name", "상품명");
		}
		if (lower.equals("customer_id") && replacedCustomer) {
			return colLabels.getOrDefault("customer_name", "고객사명");
		}
		return colLabels.getOrDefault(lower, rawCol);
	}

	private boolean hasAnyColumn(List<String> columns, String... candidates) {
		for (String col : columns) {
			String lower = col.toLowerCase(Locale.ROOT);
			for (String candidate : candidates) {
				if (lower.equals(candidate.toLowerCase(Locale.ROOT))) {
					return true;
				}
			}
		}
		return false;
	}

	private Map<Long, String> loadIdNameMap(String sql) {
		Map<Long, String> map = new LinkedHashMap<>();
		try {
			List<Map<String, Object>> list = this.readOnlyJdbcTemplate.queryForList(sql);
			for (Map<String, Object> row : list) {
				List<Object> vals = new ArrayList<>(row.values());
				if (vals.size() >= 2 && vals.get(0) instanceof Number idNum && vals.get(1) != null) {
					map.put(idNum.longValue(), vals.get(1).toString());
				}
			}
		}
		catch (Exception e) {
			log.warn("[DB-Tool] ID->명칭 매핑 로드 건너뜀: {}", e.getMessage());
		}
		return map;
	}

	private Object resolveDisplayValue(String rawCol, Object val, Map<String, Map<String, String>> codeGroups,
			Map<Long, String> deptNames, Map<Long, String> empNames,
			Map<Long, String> productNames, Map<Long, String> customerNames) {
		if (val == null) {
			return null;
		}
		String lower = rawCol.toLowerCase(Locale.ROOT);
		if (val instanceof Number num) {
			long id = num.longValue();
			if (lower.equals("dept_id") && deptNames.containsKey(id)) {
				return deptNames.get(id);
			}
			if (lower.equals("emp_id") && empNames.containsKey(id)) {
				return empNames.get(id);
			}
			if (lower.equals("product_id") && productNames.containsKey(id)) {
				return productNames.get(id);
			}
			if (lower.equals("customer_id") && customerNames.containsKey(id)) {
				return customerNames.get(id);
			}
			return val;
		}
		if (val instanceof String str) {
			String key = str.trim().toUpperCase(Locale.ROOT);
			if ((lower.equals("status") || lower.contains("상태")) && codeGroups.containsKey("ORDER_STATUS")) {
				return codeGroups.get("ORDER_STATUS").getOrDefault(key, str);
			}
			if ((lower.equals("grade") || lower.contains("등급")) && codeGroups.containsKey("CUSTOMER_GRADE")) {
				return codeGroups.get("CUSTOMER_GRADE").getOrDefault(key, str);
			}
			return str;
		}
		if (val instanceof Boolean) {
			return val;
		}
		return val.toString();
	}
}
