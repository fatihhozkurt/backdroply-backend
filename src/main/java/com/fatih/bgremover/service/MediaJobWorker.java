package com.fatih.bgremover.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(prefix = "app.queue", name = "enabled", havingValue = "true", matchIfMissing = true)
public class MediaJobWorker {
    private static final Logger log = LoggerFactory.getLogger(MediaJobWorker.class);

    private final MediaService mediaService;

    public MediaJobWorker(MediaService mediaService) {
        this.mediaService = mediaService;
    }

    @RabbitListener(queues = "${app.queue.name:media.jobs.queue}")
    public void consume(String payload) {
        Long jobId;
        try {
            jobId = Long.parseLong(payload.trim());
        } catch (Exception ex) {
            log.warn("Ignoring invalid media job payload: {}", payload);
            return;
        }
        mediaService.processQueuedJob(jobId);
    }
}
