package com.example.spring_ai_quickstart;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import com.example.spring_ai_quickstart.db.DatabaseAnalyticsTools;

@SpringBootTest(properties = {
		"spring.ai.google.genai.api-key=test-dummy-key",
		"spring.ai.google.genai.embedding.api-key=test-dummy-key"
})
class SpringAiQuickstartApplicationTests {

	@Autowired
	private DatabaseAnalyticsTools databaseAnalyticsTools;

	@Test
	void contextLoads() {
	}

	@Test
	void databaseSchemaIncludesColumnCommentsAndJoinGuide() {
		String schema = this.databaseAnalyticsTools.getDatabaseSchema();
		assertThat(schema).contains("부서명");
		assertThat(schema).contains("연간목표매출");
		assertThat(schema).contains("=== 주요 조인 관계 및 코드값 ===");
	}

}
