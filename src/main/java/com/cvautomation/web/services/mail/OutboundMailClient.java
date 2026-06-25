package com.cvautomation.web.services.mail;

import com.cvautomation.web.config.AppProperties;
import jakarta.mail.Message;
import jakarta.mail.Session;
import jakarta.mail.Transport;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import org.springframework.stereotype.Service;

import java.util.Properties;

@Service
public class OutboundMailClient {

    private final AppProperties.Mail mailProperties;

    public OutboundMailClient(AppProperties appProperties) {
        this.mailProperties = appProperties.getMail();
    }

    public void sendMail(String recipient, String subject, String body) {
        try {
            Properties properties = new Properties();
            properties.put("mail.smtp.auth", "true");
            properties.put("mail.smtp.starttls.enable", "true");
            properties.put("mail.smtp.host", valueOrFallback(mailProperties.getSmtpHost(), mailProperties.getHost()));
            properties.put("mail.smtp.port", String.valueOf(mailProperties.getSmtpPort()));

            Session session = Session.getInstance(properties);
            MimeMessage message = new MimeMessage(session);
            message.setFrom(new InternetAddress(mailProperties.getUsername()));
            message.setRecipients(Message.RecipientType.TO, InternetAddress.parse(recipient));
            message.setSubject(subject);
            message.setText(body);

            try (Transport transport = session.getTransport("smtp")) {
                transport.connect(
                        valueOrFallback(mailProperties.getSmtpHost(), mailProperties.getHost()),
                        mailProperties.getSmtpPort(),
                        mailProperties.getUsername(),
                        mailProperties.getPassword());
                transport.sendMessage(message, message.getAllRecipients());
            }
        } catch (Exception e) {
            throw new IllegalStateException("Failed to send outbound email", e);
        }
    }

    private String valueOrFallback(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }
}
