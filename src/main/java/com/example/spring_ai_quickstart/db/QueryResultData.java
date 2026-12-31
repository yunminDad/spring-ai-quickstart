package com.example.spring_ai_quickstart.db;

import java.util.List;
import java.util.Map;

/**
 * [8단계 확장] SQL 조회 결과를 프론트엔드 표/막대/꺾은선 그래프로 시각화하기 위한 DTO.
 */
public record QueryResultData(
		String sql,
		List<String> columns,
		List<String> labelColumns,
		List<String> numericColumns,
		String recommendedChart,
		List<Map<String, Object>> rows) {
}
