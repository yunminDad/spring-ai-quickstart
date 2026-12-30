package com.example.spring_ai_quickstart.config;

import org.springframework.ai.session.DefaultSessionService;
import org.springframework.ai.session.SessionRepository;
import org.springframework.ai.session.SessionService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * [5단계 / 7단계 / 8단계 공용] Spring AI 2.1 SessionService 빈 설정.
 * 8단계부터는 spring-ai-starter-model-session-jdbc가 자동 구성한 PostgreSQL
 * JdbcSessionRepository를 주입받아 서버를 재시작해도 대화 기억이 DB에 영구 보존됩니다.
 */
@Configuration
public class SessionConfig {

	@Bean
	public SessionService sessionService(SessionRepository sessionRepository) {
		return DefaultSessionService.builder()
				.sessionRepository(sessionRepository)
				.build();
	}
}
