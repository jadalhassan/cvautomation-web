package com.cvautomation.web.web;

import com.cvautomation.web.config.AppProperties;
import com.cvautomation.web.model.AdminUser;
import com.cvautomation.web.repository.AdminUserRepository;
import com.cvautomation.web.security.PasswordHashService;
import org.springframework.stereotype.Service;

import java.util.Optional;

@Service
public class AdminAuthenticationService {

    private final AdminUserRepository adminUserRepository;
    private final PasswordHashService passwordHashService;
    private final AppProperties properties;

    public AdminAuthenticationService(AdminUserRepository adminUserRepository,
                                      PasswordHashService passwordHashService,
                                      AppProperties properties) {
        this.adminUserRepository = adminUserRepository;
        this.passwordHashService = passwordHashService;
        this.properties = properties;
    }

    public boolean matchesCredentials(String username, String password) {
        return usernameMatches(username) && passwordMatches(password);
    }

    public boolean passwordMatches(String password) {
        Optional<AdminUser> adminUser = adminUserRepository.findFirstByOrderByIdAsc();
        if (adminUser.isPresent()) {
            return passwordHashService.matches(password, adminUser.get().getPasswordHash());
        }

        String configuredHash = properties.getAdmin().getPasswordHash();
        if (configuredHash != null && !configuredHash.isBlank()) {
            return passwordHashService.matches(password, configuredHash);
        }
        return properties.getAdmin().getPassword() != null
                && !properties.getAdmin().getPassword().isBlank()
                && properties.getAdmin().getPassword().equals(password);
    }

    private boolean usernameMatches(String username) {
        String trimmedUsername = username == null ? "" : username.trim();
        return adminUserRepository.findFirstByOrderByIdAsc()
                .map(adminUser -> adminUser.getUsername().equalsIgnoreCase(trimmedUsername))
                .orElseGet(() -> properties.getAdmin().getUsername().equals(trimmedUsername));
    }
}
