package com.thang.nihongo_user.gamification.report;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

/** The producer template is shared with the wallet ({@code WalletKafkaConfig}). */
@Configuration
public class ReportKafkaConfig {
    @Bean
    public NewTopic studyEventsTopic(@Value("${study.events.topic:study.events.v1}") String topic,
                                     @Value("${study.events.partitions:3}") int partitions,
                                     @Value("${study.events.replicas:1}") int replicas) {
        return TopicBuilder.name(topic).partitions(partitions).replicas(replicas).build();
    }
}
