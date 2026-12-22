package com.example.spring_ai_quickstart;

import java.util.List;
import java.util.Map;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.api.Advisor;
import org.springframework.ai.session.CreateSessionRequest;
import org.springframework.ai.session.DefaultSessionService;
import org.springframework.ai.session.InMemorySessionRepository;
import org.springframework.ai.session.SessionService;
import org.springframework.ai.session.advisor.SessionAdvisors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.core.io.Resource;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.example.spring_ai_quickstart.dto.BookRecommendation;
import com.example.spring_ai_quickstart.dto.StudyGuideResponse;
import com.example.spring_ai_quickstart.tool.AssistantTools;

/**
 * Spring AI 공식 Getting Started 따라하기 컨트롤러.
 * - 1단계: /ai (기본 질문과 답변)
 * - 2단계: /ai/role (역할 부여 + 인라인 템플릿), /ai/template (외부 .st 프롬프트 템플릿 파일)
 * - 3단계: /ai/structured (단일 Java record 매핑), /ai/books (List<record> 매핑)
 * - 4단계: /ai/tools (Tool Calling - AI가 Java @Tool 메서드를 직접 호출)
 * - 5단계: /ai/memory (Spring AI 2.1 Session API - 세션별 이전 대화 기억), /ai/memory/history, /ai/memory/clear
 */
@RestController
public class ChatController {

	private final ChatClient chatClient;
	private final AssistantTools assistantTools;
	private final SessionService sessionService;
	private final List<Advisor> sessionAdvisors;

	@Value("classpath:/prompts/java-mentor.st")
	private Resource javaMentorPrompt;

	public ChatController(ChatClient.Builder chatClientBuilder, AssistantTools assistantTools) {
		this.chatClient = chatClientBuilder.build();
		this.assistantTools = assistantTools;
		// Spring AI 2.1 최신 Session API (기존 ChatMemory 대체, 경고 없음)
		this.sessionService = DefaultSessionService.builder()
				.sessionRepository(InMemorySessionRepository.builder().build())
				.build();
		this.sessionAdvisors = SessionAdvisors.builder(this.sessionService).build();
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

	/**
	 * [3단계-1] 구조화된 출력 (Structured Output) - 단일 Java record(DTO)로 바로 매핑
	 * .content() 대신 .entity(StudyGuideResponse.class)만 호출하면 JSON -> Java 객체 자동 변환!
	 * 예: http://localhost:8080/ai/structured?topic=Spring Boot 트랜잭션
	 */
	@GetMapping("/ai/structured")
	public StudyGuideResponse structuredGuide(
			@RequestParam(value = "topic", defaultValue = "Spring Boot 트랜잭션(@Transactional)") String topic) {
		return this.chatClient.prompt()
				.system("당신은 자바 백엔드 멘토입니다. 모든 필드의 값은 반드시 한국어로 작성하세요.")
				.user(u -> u
						.text("{topic}에 대한 학습 가이드를 만들어 주세요. difficulty는 '입문', '중급', '고급' 중 하나로 답하고, keyPoints와 recommendedSteps는 각각 3개씩 작성하세요.")
						.param("topic", topic))
				.call()
				.entity(StudyGuideResponse.class);
	}

	/**
	 * [3단계-2] 구조화된 출력 (Structured Output) - List<record> 형태로 바로 매핑
	 * 예: http://localhost:8080/ai/books?topic=Spring Boot&count=3
	 */
	@GetMapping("/ai/books")
	public List<BookRecommendation> recommendBooks(
			@RequestParam(value = "topic", defaultValue = "Spring Boot") String topic,
			@RequestParam(value = "count", defaultValue = "3") int count) {
		return this.chatClient.prompt()
				.system("당신은 IT 기술서적 전문 큐레이터입니다. 추천 이유(reason)는 한국어 한 문장으로 작성하세요.")
				.user(u -> u
						.text("{topic} 공부에 도움이 되는 책 {count}권을 추천해 주세요.")
						.param("topic", topic)
						.param("count", count))
				.call()
				.entity(new ParameterizedTypeReference<List<BookRecommendation>>() {
				});
	}

	/**
	 * [4단계] Tool Calling(@Tool) - AI가 필요할 때 Java 메서드를 직접 호출해서 답변
	 * 예1: http://localhost:8080/ai/tools?message=지금 몇 시야?
	 * 예2: http://localhost:8080/ai/tools?message=Spring AI 입문 과정 가격이 얼마고, 20% 할인받으면 얼마야?
	 */
	@GetMapping("/ai/tools")
	public String chatWithTools(
			@RequestParam(value = "message", defaultValue = "Spring AI 입문 과정 가격과 일정을 알려주고, 20% 할인받으면 얼마인지 계산해 줘.") String message) {
		return this.chatClient.prompt()
				.system("당신은 친절한 사내 교육 도우미입니다. 현재 시각, 교육 과정 정보, 할인 금액 계산이 필요하면 추측하지 말고 반드시 제공된 도구(Tool)를 호출해 정확한 값으로 한국어로 답변하세요.")
				.user(message)
				.tools(this.assistantTools)
				.call()
				.content();
	}

	/**
	 * [5단계-1] 대화 기억 (Spring AI 2.1 Session API) - sessionId별로 이전 대화 맥락을 기억하는 챗봇
	 * 예1: http://localhost:8080/ai/memory?sessionId=user1&message=안녕, 나는 자바 10년차 개발자 민수야.
	 * 예2: http://localhost:8080/ai/memory?sessionId=user1&message=내 이름이랑 경력이 뭐라고 했지?
	 * 예3: http://localhost:8080/ai/memory?sessionId=user2&message=내 이름이 뭐야? (다른 세션이므로 모름!)
	 */
	@GetMapping("/ai/memory")
	public String chatWithMemory(
			@RequestParam(value = "sessionId", defaultValue = "user1") String sessionId,
			@RequestParam(value = "message", defaultValue = "안녕! 내 이름은 민수야.") String message) {
		this.sessionService.findOrCreate(CreateSessionRequest.builder().id(sessionId).build());
		return this.chatClient.prompt()
				.system("당신은 사용자의 이전 대화 내용을 잘 기억하고 자연스럽게 이어서 답하는 친절한 한국어 비서입니다.")
				.user(message)
				.advisors(this.sessionAdvisors)
				.advisors(SessionAdvisors.session(sessionId))
				.call()
				.content();
	}

	/**
	 * [5단계-2] 현재 세션에 저장된 대화 이력 확인
	 * 예: http://localhost:8080/ai/memory/history?sessionId=user1
	 */
	@GetMapping("/ai/memory/history")
	public List<Map<String, String>> memoryHistory(
			@RequestParam(value = "sessionId", defaultValue = "user1") String sessionId) {
		if (this.sessionService.findById(sessionId) == null) {
			return List.of();
		}
		return this.sessionService.getMessages(sessionId).stream()
				.map(msg -> Map.of(
						"role", msg.getMessageType().getValue(),
						"text", msg.getText() != null ? msg.getText() : ""))
				.toList();
	}

	/**
	 * [5단계-3] 특정 세션의 대화 기억 초기화 (브라우저 테스트 편의를 위해 GET 사용, 실무에서는 DELETE 권장)
	 * 예: http://localhost:8080/ai/memory/clear?sessionId=user1
	 */
	@GetMapping("/ai/memory/clear")
	public String clearMemory(
			@RequestParam(value = "sessionId", defaultValue = "user1") String sessionId) {
		this.sessionService.delete(sessionId);
		return "세션 '" + sessionId + "'의 대화 기억을 초기화했습니다.";
	}
}
