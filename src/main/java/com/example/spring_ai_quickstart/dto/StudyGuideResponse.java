package com.example.spring_ai_quickstart.dto;

import java.util.List;

/**
 * [3단계-1] AI 응답을 단일 Java 객체(record)로 자동 매핑받기 위한 DTO.
 */
public record StudyGuideResponse(
		String topic,
		String summary,
		String difficulty,
		List<String> keyPoints,
		List<String> recommendedSteps) {
}
