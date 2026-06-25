package com.cvautomation.web.web;

import com.cvautomation.web.repository.ClientRepository;
import com.cvautomation.web.services.EmailVerificationService;
import com.cvautomation.web.services.VerificationEmailResendLimiter;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.Locale;

@Controller
public class ClientEmailVerificationController {

    public static final String GENERIC_RESEND_MESSAGE =
            "If an account exists and still needs verification, a new verification email has been sent.";

    private static final Logger logger = LoggerFactory.getLogger(ClientEmailVerificationController.class);

    private final EmailVerificationService emailVerificationService;
    private final ClientRepository clientRepository;
    private final VerificationEmailResendLimiter verificationEmailResendLimiter;

    public ClientEmailVerificationController(EmailVerificationService emailVerificationService,
                                             ClientRepository clientRepository,
                                             VerificationEmailResendLimiter verificationEmailResendLimiter) {
        this.emailVerificationService = emailVerificationService;
        this.clientRepository = clientRepository;
        this.verificationEmailResendLimiter = verificationEmailResendLimiter;
    }

    @GetMapping({"/verify-email", "/client/verify-email"})
    public String verifyEmail(@RequestParam String token, RedirectAttributes redirectAttributes) {
        if (!emailVerificationService.verifyEmail(token)) {
            redirectAttributes.addFlashAttribute("error", EmailVerificationService.INVALID_TOKEN_MESSAGE);
            return "redirect:/login";
        }

        redirectAttributes.addFlashAttribute("message", "Email verified. You can now sign in.");
        return "redirect:/login";
    }

    @GetMapping({"/resend-verification", "/client/resend-verification"})
    public String resendVerification() {
        return "client/resend-verification";
    }

    @PostMapping({"/resend-verification", "/client/resend-verification"})
    public String resendVerification(@RequestParam(defaultValue = "") String email,
                                     HttpServletRequest request,
                                     RedirectAttributes redirectAttributes) {
        String trimmedEmail = email.trim();
        String rateLimitKey = rateLimitKey(trimmedEmail, request);
        if (verificationEmailResendLimiter.isRateLimited(rateLimitKey)) {
            redirectAttributes.addFlashAttribute("error", "Too many verification email requests. Wait a while and try again.");
            return "redirect:/resend-verification";
        }

        try {
            clientRepository.findByEmailIgnoreCase(trimmedEmail)
                    .ifPresent(emailVerificationService::resendVerificationEmailIfNeeded);
        } catch (Exception exception) {
            logger.error("Failed to process verification resend request", exception);
        }

        redirectAttributes.addFlashAttribute("message", GENERIC_RESEND_MESSAGE);
        return "redirect:/resend-verification";
    }

    private String rateLimitKey(String email, HttpServletRequest request) {
        if (!email.isBlank()) {
            return email.toLowerCase(Locale.ROOT);
        }
        String remoteAddress = request.getRemoteAddr();
        return remoteAddress == null || remoteAddress.isBlank() ? "unknown" : remoteAddress;
    }
}
