package com.hexaforge.adapters.ai.config;

import com.hexaforge.adapters.ai.providers.HttpLlmAdvisorAdapter;
import com.hexaforge.adapters.ai.security.SecretScrubberAdapter;
import com.hexaforge.core.port.out.LlmAdvisorPort;
import com.hexaforge.core.port.out.SecretScrubberPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Spring configuration exposing default security and HTTP LLM advisor beans.
 */
@Configuration
public class HexaForgeAiDefaults {

    @Bean
    public EgressGuard egressGuard() {
        return new EgressGuard();
    }

    @Bean
    public SecretScrubberPort secretScrubberAdapter() {
        return new SecretScrubberAdapter();
    }

    @Bean
    public FallbackJsonParser fallbackJsonParser() {
        return new FallbackJsonParser();
    }

    @Bean
    public LlmAdvisorPort httpLlmAdvisorAdapter(
        EgressGuard egressGuard,
        SecretScrubberPort secretScrubberAdapter,
        FallbackJsonParser fallbackJsonParser
    ) {
        return new HttpLlmAdvisorAdapter(egressGuard, secretScrubberAdapter, fallbackJsonParser);
    }
}
