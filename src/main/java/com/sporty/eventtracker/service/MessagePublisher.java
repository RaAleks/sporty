package com.sporty.eventtracker.service;

import com.sporty.eventtracker.dto.ScoreMessage;
import io.github.resilience4j.retry.annotation.Retry;
import org.apache.rocketmq.spring.core.RocketMQTemplate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Publishes score updates to the RocketMQ topic "score-updates".
 *
 * Retry logic (3 attempts, 500 ms delay) handles transient broker
 * unavailability without losing messages. Permanent failures are
 * logged and should feed into a DLQ / alerting pipeline in production.
 */
@Service
public class MessagePublisher {

    private static final Logger log = LoggerFactory.getLogger(MessagePublisher.class);
    static final String TOPIC = "score-updates";

    private final RocketMQTemplate rocketMQTemplate;

    public MessagePublisher(RocketMQTemplate rocketMQTemplate) {
        this.rocketMQTemplate = rocketMQTemplate;
    }

    @Retry(name = "messagePublisher", fallbackMethod = "publishFallback")
    public void publish(ScoreMessage message) {
        rocketMQTemplate.convertAndSend(TOPIC, message);
        log.info("Published score update: eventId={} score={}", message.eventId(), message.currentScore());
    }

    private void publishFallback(ScoreMessage message, Exception ex) {
        log.error("Failed to publish score message after retries. eventId={} error={}",
                message.eventId(), ex.getMessage());
        // Production: forward to a dead-letter queue or alert on-call.
    }
}
