package com.example.spring_ai_quickstart;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = {
		"spring.ai.google.genai.api-key=test-dummy-key",
		"spring.ai.google.genai.embedding.api-key=test-dummy-key"
})
class SpringAiQuickstartApplicationTests {

	@Test
	void contextLoads() {
	}

}
