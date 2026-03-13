package com.fatih.bgremover.config;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@ConditionalOnProperty(prefix = "app.queue", name = "enabled", havingValue = "true", matchIfMissing = true)
public class MediaQueueConfig {
    @Bean
    public Queue mediaJobQueue(AppProperties appProperties) {
        return new Queue(appProperties.getQueue().getName(), true);
    }

    @Bean
    public TopicExchange mediaJobExchange(AppProperties appProperties) {
        return new TopicExchange(appProperties.getQueue().getExchange(), true, false);
    }

    @Bean
    public Binding mediaJobBinding(
        Queue mediaJobQueue,
        TopicExchange mediaJobExchange,
        AppProperties appProperties
    ) {
        return BindingBuilder.bind(mediaJobQueue)
            .to(mediaJobExchange)
            .with(appProperties.getQueue().getRoutingKey());
    }
}
