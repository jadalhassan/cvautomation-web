package com.cvautomation.web.web;

import com.cvautomation.web.services.EmailVerificationService;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class ClientEmailVerificationController {

    private final EmailVerificationService emailVerificationService;

    public ClientEmailVerificationController(EmailVerificationService emailVerificationService) {
        this.emailVerificationService = emailVerificationService;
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
}
