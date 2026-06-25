package com.cvautomation.web.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.nio.file.Path;

@Getter
@ConfigurationProperties(prefix = "app")
public class AppProperties {

    @Setter
    private String baseUrl = "http://localhost:8080";

    private final Mail mail = new Mail();
    private final Paths paths = new Paths();
    private final Viewer viewer = new Viewer();
    private final Runner runner = new Runner();
    private final Api api = new Api();
    private final Verification verification = new Verification();
    private final Admin admin = new Admin();
    private final H2Console h2Console = new H2Console();

    @Getter
    @Setter
    public static class Runner {
        private boolean enabled = true;
        private boolean keepAlive = true;
        private long initialDelayMs = 300000;
        private long pollDelayMs = 300000;
    }

    @Getter
    @Setter
    public static class Api {
        private int rateLimitPerMinute = 30;
    }

    @Getter
    @Setter
    public static class Verification {
        private int resendRateLimitPerHour = 3;
    }

    @Getter
    @Setter
    public static class Admin {
        private String username = "admin";
        private String password = "";
        private String passwordHash;
    }

    @Getter
    @Setter
    public static class H2Console {
        private boolean enabled = true;
        private int port = 8082;
    }

    @Getter
    @Setter
    public static class Mail {
        private String provider = "imap";
        private String host;
        private String smtpHost;
        private int smtpPort = 587;
        private String imapHost;
        private int imapPort = 993;
        private String username;
        private String password;
        private String hrRecipient;
        private String expectedSender;
        private String expectedRecipient;
        private String expectedSubject;
        private final Graph graph = new Graph();
    }

    @Getter
    @Setter
    public static class Graph {
        private String clientId;
        private String clientSecret;
        private String tenant = "consumers";
        private String scopes = "https://graph.microsoft.com/Mail.ReadWrite,https://graph.microsoft.com/Mail.Send,offline_access";
    }

    @Getter
    @Setter
    public static class Paths {
        private String securityFolder = desktopPath("security");
        private String baseCvFolder = desktopPath("CVs");
        private String invalidZipFolder = desktopPath("invalid_zip");

        private static String desktopPath(String folderName) {
            return Path.of(System.getProperty("user.home"), "Desktop", folderName).toString();
        }
    }

    @Getter
    @Setter
    public static class Viewer {
        private String chromePath = "C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe";
        private String wordPath = "C:\\Program Files\\Microsoft Office\\root\\Office16\\WINWORD.EXE";
    }
}
