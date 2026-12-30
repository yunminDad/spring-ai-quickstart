package com.example.spring_ai_quickstart.db;

import java.util.List;
import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * [8단계 실무 DB 연동] AI가 실행한 SQL 감사 로그 조회 컨트롤러.
 * 웹 채팅 화면의 '실행된 SQL 감사 로그 보기' 버튼 또는 브라우저에서 직접 확인 가능합니다.
 */
@RestController
@RequestMapping("/api/db")
public class DbAnalyticsController {

	private final DatabaseAnalyticsTools databaseAnalyticsTools;

	public DbAnalyticsController(DatabaseAnalyticsTools databaseAnalyticsTools) {
		this.databaseAnalyticsTools = databaseAnalyticsTools;
	}

	/**
	 * 예: http://localhost:8080/api/db/audit?limit=10
	 */
	@GetMapping("/audit")
	public List<Map<String, Object>> recentAuditLogs(
			@RequestParam(value = "limit", defaultValue = "10") int limit) {
		return this.databaseAnalyticsTools.getRecentAuditLogs(limit);
	}
}
