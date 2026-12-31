package com.example.spring_ai_quickstart;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import com.example.spring_ai_quickstart.db.DbMetadataCatalog;

@SpringBootTest(properties = {
		"spring.ai.google.genai.api-key=test-dummy-key",
		"spring.ai.google.genai.embedding.api-key=test-dummy-key"
})
class SpringAiQuickstartApplicationTests {

	@Autowired
	private DbMetadataCatalog metadataCatalog;

	@Test
	void contextLoads() {
	}

	@Test
	void dynamicDbMetadataCatalogLoadsFromPostgres() {
		DbMetadataCatalog.MetadataSnapshot meta = this.metadataCatalog.refresh();
		assertThat(meta.tables()).hasSize(6);
		assertThat(meta.foreignKeys()).hasSize(5);
		assertThat(this.metadataCatalog.resolveColumnLabel("dept_name")).isEqualTo("부서명");
		assertThat(this.metadataCatalog.resolveColumnLabel("total_sales")).isEqualTo("총매출");
		assertThat(this.metadataCatalog.resolveCodeLabel("status", "COMPLETED")).isEqualTo("완료");
		assertThat(this.metadataCatalog.resolveCodeLabel("grade", "VIP")).isEqualTo("최우수(VIP)");
	}

}
