package com.example.spring_ai_quickstart.rag;

import java.util.List;
import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * [6단계 RAG] 내 문서(Markdown/Text/PDF) 기반 질의응답 컨트롤러.
 * - GET /ai/rag?question=...            : 문서 근거 기반 질의응답
 * - GET /ai/rag/search?query=...        : 벡터 유사도 검색 결과(청크 + 점수) 확인
 * - GET /ai/rag/add?title=...&content=... : 새 문서를 실시간으로 벡터 저장소에 추가
 * - GET /ai/rag/reload                  : 기본 문서 + rag-docs/ 폴더 다시 인덱싱
 */
@RestController
@RequestMapping("/ai/rag")
public class RagController {

	private final RagService ragService;

	public RagController(RagService ragService) {
		this.ragService = ragService;
	}

	/**
	 * 예1 (문서에 있는 내용): http://localhost:8080/ai/rag?question=재택근무는 일주일에 몇 번 가능하고 언제까지 신청해야 해?
	 * 예2 (문서에 있는 내용): http://localhost:8080/ai/rag?question=3년 근속하면 리프레시 휴가랑 지원금이 얼마야?
	 * 예3 (문서에 없는 내용): http://localhost:8080/ai/rag?question=구내식당 오늘 점심 메뉴가 뭐야?
	 */
	@GetMapping
	public String ask(
			@RequestParam(value = "question", defaultValue = "재택근무 규정이랑 자기계발비 지원 금액을 알려줘.") String question) {
		return this.ragService.ask(question);
	}

	/**
	 * 예: http://localhost:8080/ai/rag/search?query=리프레시 휴가 지원금
	 */
	@GetMapping("/search")
	public List<Map<String, Object>> search(
			@RequestParam(value = "query", defaultValue = "재택근무") String query,
			@RequestParam(value = "topK", defaultValue = "3") int topK) {
		return this.ragService.search(query, topK);
	}

	/**
	 * 브라우저에서 바로 테스트할 수 있도록 GET 제공 (실무에서는 POST 권장)
	 * 예: http://localhost:8080/ai/rag/add?title=점심 식대 지원&content=점심 식대는 하루 15,000원까지 법인카드로 지원됩니다.
	 */
	@GetMapping("/add")
	public String addDocument(
			@RequestParam("title") String title,
			@RequestParam("content") String content) {
		return this.ragService.addDocument(title, content);
	}

	/**
	 * C:\WORK\spring-ai-quickstart\rag-docs 폴더에 .txt / .md / .pdf 파일을 넣은 뒤 호출하면 즉시 반영됩니다.
	 * 예: http://localhost:8080/ai/rag/reload
	 */
	@GetMapping("/reload")
	public String reload() {
		int count = this.ragService.reloadAllDocuments();
		return "문서 재적재 완료! 총 " + count + "개 청크가 벡터 저장소에 등록되었습니다.";
	}
}
