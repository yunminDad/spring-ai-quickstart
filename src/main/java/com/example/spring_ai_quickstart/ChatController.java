package com.example.spring_ai_quickstart;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Spring AI 공식 Getting Started 따라하기 컨트롤러.
 * - 1단계: /ai (기본 질문과 답변)
 * - 2단계: /ai/role (역할 부여 + 인라인 템플릿), /ai/template (외부 .st 프롬프트 템플릿 파일)
 */
@RestController
public class ChatController {

	private final ChatClient chatClient;

	@Value("classpath:/prompts/java-mentor.st")
	private Resource javaMentorPrompt;

	public ChatController(ChatClient.Builder chatClientBuilder) {
		this.chatClient = chatClientBuilder.build();
	}

	/**
	 * [1단계] 가장 기본적인 ChatClient 호출
	 * 예: http://localhost:8080/ai?message=Spring AI를 한 문장으로 설명해 줘
	 */
	@GetMapping("/ai")
	public String chat(
			@RequestParam(value = "message", defaultValue = "Spring AI를 한 문장으로 설명해 줘.") String message) {
		return this.chatClient.prompt()
				.user(message)
				.call()
				.content();
	}

	/**
	 * [2단계-1] System Prompt(역할 부여) + 인라인 프롬프트 템플릿({변수} 바인딩)
	 * 예: http://localhost:8080/ai/role?role=친절한 시니어 자바 멘토&topic=의존성 주입(DI)
	 */
	@GetMapping("/ai/role")
	public String chatWithRole(
			@RequestParam(value = "role", defaultValue = "친절한 시니어 자바 멘토") String role,
			@RequestParam(value = "topic", defaultValue = "의존성 주입(DI)") String topic) {
		return this.chatClient.prompt()
				.system(s -> s
						.text("당신은 {role}입니다. 핵심만 명확하게 한국어로 3줄 이내로 설명하세요.")
						.param("role", role))
				.user(u -> u
						.text("{topic}이 무엇인지 쉽게 설명해 주세요.")
						.param("topic", topic))
				.call()
				.content();
	}

	/**
	 * [2단계-2] 프롬프트를 별도 리소스 파일(prompts/java-mentor.st)로 분리해서 관리
	 * 예: http://localhost:8080/ai/template?topic=Spring AI ChatClient&level=자바 백엔드 개발자
	 */
	@GetMapping("/ai/template")
	public String chatWithTemplate(
			@RequestParam(value = "topic", defaultValue = "Spring AI ChatClient") String topic,
			@RequestParam(value = "level", defaultValue = "자바 백엔드 개발자") String level) {
		return this.chatClient.prompt()
				.system("당신은 실무 경험이 풍부한 Spring 프레임워크 전문 강사입니다.")
				.user(u -> u
						.text(this.javaMentorPrompt)
						.param("topic", topic)
						.param("level", level))
				.call()
				.content();
	}
}
