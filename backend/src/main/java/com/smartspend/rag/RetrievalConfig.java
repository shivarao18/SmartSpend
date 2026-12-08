package com.smartspend.rag;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RetrievalConfig {

    private static final Logger log = LoggerFactory.getLogger(RetrievalConfig.class);

    @Bean
    QueryExpander queryExpander() {
        return new QueryExpander();
    }

    @Bean
    CrossEncoder crossEncoder() {
        try {
            OnnxCrossEncoder encoder = OnnxCrossEncoder.fromClasspath();
            log.info("Reranking with {}", encoder.name());
            return encoder;
        } catch (Exception ex) {
            log.warn("ONNX cross-encoder did not load ({}). Using the lexical cross-encoder.", ex.toString());
            return new LexicalCrossEncoder();
        }
    }
}
