package com.smartspend.pii;

import java.util.Arrays;
import java.util.List;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Wraps every LLM gateway call and sanitizes string inputs before the model sees them.
 */
@Aspect
@Component
public class PiiRedactionAspect {

    private static final Logger log = LoggerFactory.getLogger(PiiRedactionAspect.class);

    private final PiiRedactor redactor;

    public PiiRedactionAspect(PiiRedactor redactor) {
        this.redactor = redactor;
    }

    @Around("target(com.smartspend.ai.LlmGateway) && (execution(* embed(..)) || execution(* embedAll(..)) || execution(* complete(..)))")
    public Object redactModelInputs(ProceedingJoinPoint joinPoint) throws Throwable {
        Object[] redacted = Arrays.stream(joinPoint.getArgs()).map(this::redactArg).toArray();
        return joinPoint.proceed(redacted);
    }

    private Object redactArg(Object arg) {
        if (arg instanceof String text) {
            return redactString(text);
        }
        if (arg instanceof List<?> list && list.stream().allMatch(item -> item == null || item instanceof String)) {
            return list.stream()
                    .map(item -> item == null ? null : redactString((String) item))
                    .toList();
        }
        return arg;
    }

    private String redactString(String text) {
        RedactionResult result = redactor.redact(text);
        if (result.total() > 0) {
            log.info("Redacted {} sensitive value(s) on {} before the model call",
                    result.total(), result.counts().keySet());
        }
        return result.text();
    }
}
