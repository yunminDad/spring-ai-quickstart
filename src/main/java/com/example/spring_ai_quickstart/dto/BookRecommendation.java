package com.example.spring_ai_quickstart.dto;

/**
 * [3단계-2] AI 응답을 List<BookRecommendation> 형태로 매핑받기 위한 DTO.
 */
public record BookRecommendation(
		String title,
		String author,
		String reason) {
}
