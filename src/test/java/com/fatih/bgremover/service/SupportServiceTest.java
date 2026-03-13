package com.fatih.bgremover.service;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.fatih.bgremover.domain.SupportRequest;
import com.fatih.bgremover.repo.SupportRequestRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class SupportServiceTest {
    @Mock
    private SupportRequestRepository supportRequestRepository;

    @Test
    void submit_sanitizesMailSubjectAgainstHeaderInjection() {
        CapturingMailSender mailSender = new CapturingMailSender();
        mailSender.setHost("smtp.test.local");
        when(supportRequestRepository.save(any(SupportRequest.class))).thenAnswer(invocation -> {
            SupportRequest row = invocation.getArgument(0);
            ReflectionTestUtils.setField(row, "id", 77L);
            return row;
        });

        SupportService service = new SupportService(
            supportRequestRepository,
            mailSender,
            "support@backdroply.app",
            "kvkk@backdroply.app",
            "",
            "",
            48,
            "/legal/privacy.html",
            "no-reply@backdroply.app"
        );

        service.submit(new SupportService.ContactSubmission(
            "Test User",
            "user@test.local",
            "Hello\r\nBcc:attacker@test.local",
            "message",
            "en",
            "web",
            "127.0.0.1",
            "ua"
        ));

        assertNotNull(mailSender.lastMessage);
        String subject = mailSender.lastMessage.getSubject();
        assertNotNull(subject);
        assertTrue(!subject.contains("\r") && !subject.contains("\n"));
        assertTrue(subject.contains("Bcc:attacker@test.local"));
    }

    private static final class CapturingMailSender extends JavaMailSenderImpl {
        private SimpleMailMessage lastMessage;

        @Override
        public void send(SimpleMailMessage simpleMessage) {
            this.lastMessage = simpleMessage;
        }
    }
}
