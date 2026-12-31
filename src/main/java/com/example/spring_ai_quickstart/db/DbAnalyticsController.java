package com.example.spring_ai_quickstart.db;

import java.util.List;
import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.example.spring_ai_quickstart.db.DbMetadataCatalog.MetadataSnapshot;

/**
 * [8단계 실무 DB 연동] AI SQL 감사 로그 및 동적 DB 메타데이터(DD/공통코드) 조회·갱신 컨트롤러.
 */
@RestController
@RequestMapping("/api/db")
public class DbAnalyticsController {

	private final DatabaseAnalyticsTools databaseAnalyticsTools;
	private final DbMetadataCatalog metadataCatalog;

	public DbAnalyticsController(
			DatabaseAnalyticsTools databaseAnalyticsTools,
			DbMetadataCatalog metadataCatalog) {
		this.databaseAnalyticsTools = databaseAnalyticsTools;
		this.metadataCatalog = metadataCatalog;
	}

	/**
	 * 최근 AI SQL 감사 로그 조회
	 * 예: http://localhost:8080/api/db/audit?limit=10
	 */
	@GetMapping("/audit")
	public List<Map<String, Object>> recentAuditLogs(
			@RequestParam(value = "limit", defaultValue = "10") int limit) {
		return this.databaseAnalyticsTools.getRecentAuditLogs(limit);
	}

	/**
	 * PostgreSQL에서 동적으로 로드한 메타데이터(컬럼 코멘트 · FK · 공통코드 · DD) 조회
	 * 예: http://localhost:8080/api/db/metadata
	 */
	@GetMapping("/metadata")
	public MetadataSnapshot metadata() {
		return this.metadataCatalog.getSnapshot();
	}

	/**
	 * DB 코멘트/공통코드/DD 변경 후 서버 재시작 없이 메타데이터 캐시 즉시 갱신
	 * 예: http://localhost:8080/api/db/metadata/refresh
	 */
	@GetMapping("/metadata/refresh")
	public Map<String, Object> refreshMetadata() {
		MetadataSnapshot refreshed = this.metadataCatalog.refresh();
		return Map.of(
				"status", "refreshed",
				"tables", refreshed.tables().size(),
				"columnLabels", refreshed.columnKoreanLabels().size(),
				"commonCodeGroups", refreshed.commonCodes().size(),
				"foreignKeys", refreshed.foreignKeys().size());
	}
}
