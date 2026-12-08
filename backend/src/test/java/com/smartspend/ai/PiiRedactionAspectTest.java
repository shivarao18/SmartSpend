package com.smartspend.ai;

import static org.assertj.core.api.Assertions.assertThat;

import com.smartspend.pii.PiiRedactionAspect;
import com.smartspend.pii.PiiRedactor;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.EnableAspectJAutoProxy;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

@SpringJUnitConfig(PiiRedactionAspectTest.Config.class)
class PiiRedactionAspectTest {

    @Autowired
    LlmGateway gateway;

    @Autowired
    RecordingGateway recorder;

    @Autowired
    EchoService echo;

    @Test
    void completeRedactsCardBeforeTheModelSeesIt() {
        gateway.complete("system", "card 4111111111111111 on file");
        assertThat(recorder.seen()).contains("[REDACTED_CARD]");
        assertThat(recorder.seen()).doesNotContain("4111111111111111");
    }

    @Test
    void embedRedactsEmail() {
        gateway.embed("mail alex@example.com thanks");
        assertThat(recorder.seen()).contains("[REDACTED_EMAIL]");
        assertThat(recorder.seen()).doesNotContain("alex@example.com");
    }

    @Test
    void embedAllRedactsEveryString() {
        gateway.embedAll(List.of("ssn 219-09-1847", "plain lunch"));
        assertThat(recorder.batch().get(0)).contains("[REDACTED_SSN]");
        assertThat(recorder.batch().get(1)).isEqualTo("plain lunch");
    }

    @Test
    void nonGatewayBeansAreNotRedacted() {
        assertThat(echo.echo("4111111111111111")).isEqualTo("4111111111111111");
    }

    @Configuration
    @EnableAspectJAutoProxy(proxyTargetClass = true)
    static class Config {
        @Bean
        PiiRedactor piiRedactor() {
            return new PiiRedactor();
        }

        @Bean
        PiiRedactionAspect piiRedactionAspect(PiiRedactor redactor) {
            return new PiiRedactionAspect(redactor);
        }

        @Bean
        RecordingGateway recordingGateway() {
            return new RecordingGateway();
        }

        @Bean
        EchoService echoService() {
            return new EchoService();
        }
    }

    static class RecordingGateway implements LlmGateway {
        String lastUser;
        List<String> lastBatch = List.of();

        @Override
        public float[] embed(String text) {
            lastUser = text;
            return new float[] {1f};
        }

        @Override
        public List<float[]> embedAll(List<String> texts) {
            lastBatch = texts;
            return texts.stream().map(text -> new float[] {1f}).toList();
        }

        @Override
        public String complete(String systemPrompt, String userMessage) {
            lastUser = userMessage;
            return "ok";
        }

        public String seen() {
            return lastUser;
        }

        public List<String> batch() {
            return lastBatch;
        }
    }

    static class EchoService {
        String echo(String value) {
            return value;
        }
    }
}
