package com.example.spring_ai_quickstart.rag;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.vectorstore.QuestionAnswerAdvisor;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.reader.pdf.PagePdfDocumentReader;
import org.springframework.ai.reader.tika.TikaDocumentReader;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.SimpleVectorStore;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.FileSystemResource;
import org.springframework.stereotype.Service;

/**
 * [6단계 RAG] 문서를 임베딩해 SimpleVectorStore에 저장하고,
 * 질문 시 관련 문서 청크를 찾아 Gemini가 근거 기반으로 답변하도록 처리하는 서비스.
 *
 * - 기본 문서: src/main/resources/docs/company-policy.md
 * - 사용자 추가 문서 폴더: 프로젝트 루트의 rag-docs/ (.txt, .md, .pdf, MS Office .docx/.xlsx/.pptx 등 지원)
 */
@Service
public class RagService {

	private static final Logger log = LoggerFactory.getLogger(RagService.class);
	private static final Path LOCAL_DOCS_DIR = Paths.get("rag-docs");

	private final ChatClient chatClient;
	private final EmbeddingModel embeddingModel;
	private SimpleVectorStore vectorStore;
	private volatile boolean initialized = false;

	public RagService(ChatClient.Builder chatClientBuilder, EmbeddingModel embeddingModel) {
		this.chatClient = chatClientBuilder.build();
		this.embeddingModel = embeddingModel;
		this.vectorStore = SimpleVectorStore.builder(embeddingModel).build();
	}

	/**
	 * [6단계-1] RAG 질의응답: 질문과 유사한 문서 조각을 검색한 뒤, 그 내용에 근거해 답변 생성
	 */
	public String ask(String question) {
		ensureInitialized();

		QuestionAnswerAdvisor qaAdvisor = QuestionAnswerAdvisor.builder(this.vectorStore)
				.searchRequest(SearchRequest.builder()
						.topK(3)
						.similarityThreshold(0.3)
						.build())
				.build();

		return this.chatClient.prompt()
				.system("""
						당신은 사내 규정 및 문서 안내 AI 어시스턴트입니다.
						반드시 제공된 참고 문서(Context)의 내용에 근거해서만 한국어로 정확하고 친절하게 답변하세요.
						문서에 나오지 않은 내용은 절대 추측하거나 지어내지 말고,
						"제공된 문서에서 해당 내용을 찾을 수 없습니다."라고 답하세요.
						""")
				.user(question)
				.advisors(qaAdvisor)
				.call()
				.content();
	}

	/**
	 * [6단계-2] 벡터 유사도 검색 결과 직접 조회 (어떤 문서 청크가 몇 점으로 검색됐는지 확인)
	 */
	public List<Map<String, Object>> search(String query, int topK) {
		ensureInitialized();

		List<Document> results = this.vectorStore.similaritySearch(
				SearchRequest.builder()
						.query(query)
						.topK(topK)
						.build());

		List<Map<String, Object>> response = new ArrayList<>();
		for (Document doc : results) {
			Map<String, Object> item = new LinkedHashMap<>();
			item.put("score", doc.getScore());
			item.put("source", doc.getMetadata().getOrDefault("source", "unknown"));
			item.put("section", doc.getMetadata().getOrDefault("section", ""));
			item.put("content", doc.getText());
			response.add(item);
		}
		return response;
	}

	/**
	 * [6단계-3] 새로운 문장/규정을 실시간으로 벡터 저장소에 추가
	 */
	public String addDocument(String title, String content) {
		ensureInitialized();

		Document doc = new Document(
				"## " + title + "\n" + content,
				Map.of("source", "user-input", "section", title));
		this.vectorStore.add(List.of(doc));
		log.info("[RAG] 사용자 문서 추가 완료: title={}", title);
		return "문서 '" + title + "'을(를) 벡터 저장소에 추가했습니다. 이제 /ai/rag로 바로 질문해 보세요!";
	}

	/**
	 * [6단계-4] 기본 문서 + rag-docs 폴더의 .txt/.md/.pdf 파일 전체 다시 적재
	 */
	public synchronized int reloadAllDocuments() {
		this.vectorStore = SimpleVectorStore.builder(this.embeddingModel).build();
		List<Document> allChunks = new ArrayList<>();

		// 1) 기본 사내 규정 샘플 문서 로드 (## 제목 단위로 깔끔하게 분할)
		allChunks.addAll(loadMarkdownSectionsFromClasspath("docs/company-policy.md"));

		// 2) 프로젝트 루트 rag-docs/ 폴더에 사용자가 넣은 .txt, .md, .pdf 파일 로드
		allChunks.addAll(loadLocalFolderDocuments());

		if (!allChunks.isEmpty()) {
			this.vectorStore.add(allChunks);
		}
		this.initialized = true;
		log.info("[RAG] 총 {}개 문서 청크를 벡터화하여 SimpleVectorStore에 적재했습니다.", allChunks.size());
		return allChunks.size();
	}

	private void ensureInitialized() {
		if (!this.initialized) {
			synchronized (this) {
				if (!this.initialized) {
					reloadAllDocuments();
				}
			}
		}
	}

	private List<Document> loadMarkdownSectionsFromClasspath(String classpathLocation) {
		List<Document> docs = new ArrayList<>();
		try {
			ClassPathResource resource = new ClassPathResource(classpathLocation);
			String fullText = resource.getContentAsString(StandardCharsets.UTF_8);
			docs.addAll(splitMarkdownByHeading(fullText, classpathLocation));
		}
		catch (IOException e) {
			log.error("[RAG] 기본 문서 로드 실패: {}", classpathLocation, e);
		}
		return docs;
	}

	private List<Document> loadLocalFolderDocuments() {
		List<Document> docs = new ArrayList<>();
		if (!Files.isDirectory(LOCAL_DOCS_DIR)) {
			return docs;
		}

		TokenTextSplitter splitter = TokenTextSplitter.builder().build();
		try (Stream<Path> paths = Files.list(LOCAL_DOCS_DIR)) {
			List<Path> files = paths.filter(Files::isRegularFile).toList();
			for (Path file : files) {
				String fileName = file.getFileName().toString();
				// Word/Excel/PowerPoint를 열어둔 상태에서 생기는 임시 잠금 파일(~$...)은 건너뜀
				if (fileName.startsWith("~$")) {
					continue;
				}
				String lower = fileName.toLowerCase();
				try {
					if (lower.endsWith(".md")) {
						String text = Files.readString(file, StandardCharsets.UTF_8);
						List<Document> mdDocs = splitMarkdownByHeading(text, fileName);
						docs.addAll(mdDocs);
						log.info("[RAG] 로컬 문서 로드 완료: {} ({}개 청크)", fileName, mdDocs.size());
					}
					else if (lower.endsWith(".txt")) {
						String text = Files.readString(file, StandardCharsets.UTF_8);
						Document raw = new Document(text, Map.of("source", fileName, "section", fileName));
						List<Document> txtDocs = splitter.apply(List.of(raw));
						docs.addAll(txtDocs);
						log.info("[RAG] 로컬 문서 로드 완료: {} ({}개 청크)", fileName, txtDocs.size());
					}
					else if (lower.endsWith(".pdf")) {
						PagePdfDocumentReader pdfReader = new PagePdfDocumentReader(new FileSystemResource(file));
						List<Document> pdfDocs = splitter.apply(pdfReader.get());
						for (Document d : pdfDocs) {
							d.getMetadata().put("source", fileName);
						}
						docs.addAll(pdfDocs);
						log.info("[RAG] 로컬 문서 로드 완료: {} ({}개 청크)", fileName, pdfDocs.size());
					}
					else if (isMsOfficeFile(lower)) {
						// Apache Tika 기반 리더로 Word/Excel/PowerPoint 텍스트 자동 추출
						TikaDocumentReader tikaReader = new TikaDocumentReader(new FileSystemResource(file));
						List<Document> officeDocs = splitter.apply(tikaReader.get());
						for (Document d : officeDocs) {
							d.getMetadata().put("source", fileName);
							d.getMetadata().putIfAbsent("section", fileName);
						}
						docs.addAll(officeDocs);
						log.info("[RAG] MS Office 문서 로드 완료: {} ({}개 청크)", fileName, officeDocs.size());
					}
				}
				catch (Exception e) {
					log.warn("[RAG] 로컬 문서 로드 건너뜀 ({}): {}", fileName, e.getMessage());
				}
			}
		}
		catch (IOException e) {
			log.warn("[RAG] rag-docs 폴더 조회 실패: {}", e.getMessage());
		}
		return docs;
	}

	private boolean isMsOfficeFile(String lowerFileName) {
		return lowerFileName.endsWith(".docx")
				|| lowerFileName.endsWith(".doc")
				|| lowerFileName.endsWith(".xlsx")
				|| lowerFileName.endsWith(".xls")
				|| lowerFileName.endsWith(".pptx")
				|| lowerFileName.endsWith(".ppt");
	}

	private List<Document> splitMarkdownByHeading(String markdown, String source) {
		List<Document> chunks = new ArrayList<>();
		String[] sections = markdown.split("(?m)(?=^##\\s+)", -1);
		for (String raw : sections) {
			String trimmed = raw.trim();
			if (trimmed.isEmpty() || !trimmed.startsWith("##")) {
				continue;
			}
			String firstLine = trimmed.lines().findFirst().orElse("").replaceFirst("^##\\s*", "").trim();
			chunks.add(new Document(trimmed, Map.of("source", source, "section", firstLine)));
		}
		if (chunks.isEmpty() && !markdown.isBlank()) {
			chunks.add(new Document(markdown.trim(), Map.of("source", source, "section", source)));
		}
		return chunks;
	}
}
