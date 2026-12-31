package com.example.spring_ai_quickstart.stream;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.api.Advisor;
import org.springframework.ai.session.CreateSessionRequest;
import org.springframework.ai.session.SessionService;
import org.springframework.ai.session.advisor.SessionAdvisors;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.example.spring_ai_quickstart.db.DatabaseAnalyticsTools;
import com.example.spring_ai_quickstart.db.QueryResultData;
import com.example.spring_ai_quickstart.rag.RagService;
import com.example.spring_ai_quickstart.tool.AssistantTools;

import reactor.core.publisher.Flux;

/**
 * [7단계] 실시간 스트리밍(SSE) 채팅 컨트롤러.
 * static/index.html 웹 채팅 화면에서 3가지 모드(대화 기억 / Tool 호출 / 내 문서 RAG)를
 * ChatClient.stream()으로 실시간 타이핑 응답받기 위한 엔드포인트입니다.
 */
@RestController
@RequestMapping("/api/chat")
public class StreamChatController {

	private static final Logger log = LoggerFactory.getLogger(StreamChatController.class);

	private final ChatClient chatClient;
	private final AssistantTools assistantTools;
	private final DatabaseAnalyticsTools databaseAnalyticsTools;
	private final RagService ragService;
	private final SessionService sessionService;
	private final List<Advisor> sessionAdvisors;

	public StreamChatController(
			ChatClient.Builder chatClientBuilder,
			AssistantTools assistantTools,
			DatabaseAnalyticsTools databaseAnalyticsTools,
			RagService ragService,
			SessionService sessionService) {
		this.chatClient = chatClientBuilder.build();
		this.assistantTools = assistantTools;
		this.databaseAnalyticsTools = databaseAnalyticsTools;
		this.ragService = ragService;
		this.sessionService = sessionService;
		this.sessionAdvisors = SessionAdvisors.builder(this.sessionService).build();
	}

	/**
	 * SSE(Server-Sent Events) 실시간 스트리밍 엔드포인트.
	 * 각 토큰 조각을 {"text": "..."} JSON으로 감싸 전송해 줄바꿈·공백이 깨지지 않게 보존합니다.
	 *
	 * @param mode      memory(5단계 대화 기억) | tools(4단계 @Tool 호출) | rag(6단계 내 문서 RAG)
	 * @param sessionId memory 모드에서 사용할 세션 ID
	 * @param message   사용자 질문
	 */
	@GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
	public Flux<Map<String, Object>> stream(
			@RequestParam(value = "mode", defaultValue = "memory") String mode,
			@RequestParam(value = "sessionId", defaultValue = "web-user") String sessionId,
			@RequestParam("message") String message) {

		log.info("[Chat 입력] mode={}, sessionId={}, message={}", mode, sessionId, message);

		if (message == null || message.isBlank()) {
			return Flux.just(Map.of("error", "질문 내용을 입력해 주세요."));
		}

		List<QueryResultData> capturedQueryResults = new CopyOnWriteArrayList<>();

		Flux<String> tokenStream = switch (mode) {
			case "tools" -> this.chatClient.prompt()
					.system("당신은 친절한 사내 교육 도우미입니다. 현재 시각, 교육 과정 정보, 할인 금액 계산이 필요하면 추측하지 말고 반드시 제공된 도구(Tool)를 호출해 정확한 값으로 한국어로 답변하세요.")
					.user(message)
					.tools(this.assistantTools)
					.stream()
					.content();

			case "rag" -> this.ragService.streamAsk(message);

			case "db" -> this.chatClient.prompt()
					.system("""
							당신은 PostgreSQL 실무 데이터 분석가 AI입니다.
							1. 사용자의 업무 질문을 받으면 먼저 getDatabaseSchema 도구를 호출해 정확한 테이블·컬럼·관계 구조를 확인하세요.
							2. executeReadOnlySql 도구로 PostgreSQL SELECT 쿼리를 실행해 정확한 수치 근거를 확보하세요. (오류가 나면 SQL을 고쳐 재시도하세요.)
							3. [중요 - 명칭 JOIN 규칙] 부서(dept_id), 사원(emp_id), 고객(customer_id), 상품(product_id)이 조회 대상일 때는 절대로 숫자 ID만 출력하지 말고, 반드시 해당 마스터 테이블과 JOIN하여 부서명(dept_name), 사원명(emp_name), 고객사명(customer_name), 상품명(product_name) 등 사람이 읽기 쉬운 이름 컬럼을 SELECT하세요.
							4. [중요 - 한글 컬럼 별칭 규칙] SELECT 절의 모든 출력 컬럼에는 반드시 PostgreSQL 큰따옴표로 감싼 보기 좋은 한글 별칭을 붙이세요.
							   (예: d.dept_name AS "부서명", e.emp_name AS "사원명", p.product_name AS "상품명", SUM(o.total_amount) AS "총매출", COUNT(*) AS "주문건수")
							5. 사용자가 삭제/수정/변경을 요청하더라도 executeReadOnlySql을 통해 보안 정책을 확인하고 읽기 전용 정책을 안내하세요.
							6. 최종 답변은 한국어로 핵심 인사이트를 알기 쉽게 정리하세요. (조회된 원본 데이터는 화면에 자동으로 표와 그래프로 시각화되므로, 숫자를 핵심 요약 위주로 깔끔하게 설명하면 됩니다.)
							""")
					.user(message)
					.tools(this.databaseAnalyticsTools)
					.toolContext(Map.of(DatabaseAnalyticsTools.QUERY_RESULTS_CONTEXT_KEY, capturedQueryResults))
					.stream()
					.content();

			default -> {
				String effectiveSession = (sessionId == null || sessionId.isBlank()) ? "web-user" : sessionId.trim();
				this.sessionService.findOrCreate(CreateSessionRequest.builder().id(effectiveSession).build());
				yield this.chatClient.prompt()
						.system("당신은 사용자의 이전 대화 내용을 잘 기억하고 친절하고 명확하게 답하는 한국어 AI 어시스턴트입니다.")
						.user(message)
						.advisors(this.sessionAdvisors)
						.advisors(SessionAdvisors.session(effectiveSession))
						.stream()
						.content();
			}
		};

		Flux<Map<String, Object>> textEvents = tokenStream
				.filter(chunk -> chunk != null && !chunk.isEmpty())
				.map(chunk -> Map.<String, Object>of("text", chunk));

		Flux<Map<String, Object>> chartEvents = Flux.defer(() -> Flux.fromIterable(capturedQueryResults)
				.map(data -> Map.<String, Object>of("table", data)));

		return textEvents
				.concatWith(chartEvents)
				.onErrorResume(ex -> {
					log.error("[Stream] 스트리밍 응답 중 오류 발생 (mode={}): {}", mode, ex.getMessage(), ex);
					String msg = ex.getMessage() != null ? ex.getMessage() : ex.getClass().getSimpleName();
					return Flux.just(Map.of("error", "응답 생성 중 오류가 발생했습니다: " + msg));
				});
	}
}
