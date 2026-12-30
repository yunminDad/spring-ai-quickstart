package com.example.spring_ai_quickstart.config;

import org.springframework.ai.session.DefaultSessionService;
import org.springframework.ai.session.InMemorySessionRepository;
import org.springframework.ai.session.SessionService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * [5단계 / 7단계 공용] Spring AI 2.1 SessionService 빈 설정.
 * ChatController(/ai/memory)와 StreamChatController(웹 채팅 화면)가 같은 세션 저장소를 공유합니다.
 */
@Configuration
public class SessionConfig {

	@Bean
	public SessionService sessionService() {
		return DefaultSessionService.builder()
				.sessionRepository(InMemorySessionRepository.builder().build())
				.build();
	}
}
