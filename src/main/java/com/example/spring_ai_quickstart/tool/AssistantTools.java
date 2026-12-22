package com.example.spring_ai_quickstart.tool;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

/**
 * [4단계] Tool Calling(@Tool) 예제 클래스.
 * LLM(Gemini)이 스스로 알 수 없는 실시간 정보(현재 시각)나 사내 데이터(교육 과정 가격),
 * 정확한 금액 계산이 필요할 때 이 클래스의 Java 메서드를 직접 호출합니다.
 */
@Component
public class AssistantTools {

	private static final Logger log = LoggerFactory.getLogger(AssistantTools.class);

	private static final DateTimeFormatter KOREAN_DATE_TIME = DateTimeFormatter
			.ofPattern("yyyy년 MM월 dd일 (E) HH시 mm분 ss초", Locale.KOREAN);

	private static final Map<String, CourseInfo> COURSES = Map.of(
			"Spring AI 입문", new CourseInfo("Spring AI 입문", 300_000, 20, "매주 수요일 오후 2시"),
			"Spring Boot 실전", new CourseInfo("Spring Boot 실전", 450_000, 15, "매주 목요일 오후 7시"),
			"Java 21 핵심", new CourseInfo("Java 21 핵심", 250_000, 25, "매주 화요일 오후 3시"));

	@Tool(description = "현재 한국(서울, Asia/Seoul) 기준 날짜와 시각을 조회합니다.")
	public String getCurrentDateTime() {
		String now = ZonedDateTime.now(ZoneId.of("Asia/Seoul")).format(KOREAN_DATE_TIME);
		log.info("[Tool 호출됨] getCurrentDateTime() -> {}", now);
		return now;
	}

	@Tool(description = "사내 IT 교육 과정명으로 수강료(원), 정원, 일정 정보를 조회합니다.")
	public String getCourseInfo(
			@ToolParam(description = "조회할 과정명 (예: Spring AI 입문, Spring Boot 실전, Java 21 핵심)") String courseName) {
		log.info("[Tool 호출됨] getCourseInfo(courseName={})", courseName);

		CourseInfo info = COURSES.entrySet().stream()
				.filter(e -> e.getKey().equalsIgnoreCase(courseName.trim())
						|| e.getKey().contains(courseName.trim()))
				.map(Map.Entry::getValue)
				.findFirst()
				.orElse(null);

		if (info == null) {
			return "해당 과정을 찾지 못했습니다. 개설된 과정 목록: " + String.join(", ", COURSES.keySet());
		}

		return String.format("과정명: %s, 정가: %d원, 정원: %d명, 일정: %s",
				info.name(), info.priceWon(), info.capacity(), info.schedule());
	}

	@Tool(description = "원가(원)와 할인율(%)을 입력받아 할인 금액과 최종 결제 금액을 정확하게 계산합니다.")
	public String calculateDiscountedPrice(
			@ToolParam(description = "원가 (원 단위 정수, 예: 300000)") int originalPrice,
			@ToolParam(description = "할인율 (0~100 사이의 정수 %, 예: 20)") int discountPercent) {
		log.info("[Tool 호출됨] calculateDiscountedPrice(originalPrice={}, discountPercent={})",
				originalPrice, discountPercent);

		if (discountPercent < 0 || discountPercent > 100) {
			return "할인율은 0~100 사이여야 합니다.";
		}

		int discountAmount = (int) Math.round(originalPrice * (discountPercent / 100.0));
		int finalPrice = originalPrice - discountAmount;
		return String.format("원가 %d원에서 %d%% 할인(-%d원) 적용 시 최종 결제 금액은 %d원입니다.",
				originalPrice, discountPercent, discountAmount, finalPrice);
	}

	private record CourseInfo(String name, int priceWon, int capacity, String schedule) {
	}
}
