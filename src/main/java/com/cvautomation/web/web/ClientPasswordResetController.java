package com.cvautomation.web.web;

import com.cvautomation.web.services.PasswordResetService;
import com.cvautomation.web.services.PasswordResetService.ResetResult;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class ClientPasswordResetController {

    private final PasswordResetService passwordResetService;

    public ClientPasswordResetController(PasswordResetService passwordResetService) {
        this.passwordResetService = passwordResetService;
    }

    @GetMapping({"/forgot-password", "/client/forgot-password"})
    public String forgotPassword() {
        return "client/forgot-password";
    }

    @PostMapping({"/forgot-password", "/client/forgot-password"})
    public String requestPasswordReset(@RequestParam String email,
                                       RedirectAttributes redirectAttributes) {
        redirectAttributes.addFlashAttribute("message", passwordResetService.requestReset(email));
        return "redirect:/forgot-password";
    }

    @GetMapping({"/reset-password", "/client/reset-password"})
    public String resetPassword(@RequestParam String token,
                                Model model,
                                RedirectAttributes redirectAttributes) {
        if (!passwordResetService.isTokenUsable(token)) {
            redirectAttributes.addFlashAttribute("error", PasswordResetService.INVALID_TOKEN_MESSAGE);
            return "redirect:/login";
        }

        model.addAttribute("token", token);
        return "client/reset-password";
    }

    @PostMapping({"/reset-password", "/client/reset-password"})
    public String resetPassword(@RequestParam String token,
                                @RequestParam String newPassword,
                                @RequestParam String confirmPassword,
                                RedirectAttributes redirectAttributes) {
        ResetResult result = passwordResetService.resetPassword(token, newPassword, confirmPassword);
        if (!result.success()) {
            redirectAttributes.addFlashAttribute("error", result.errorMessage());
            return PasswordResetService.INVALID_TOKEN_MESSAGE.equals(result.errorMessage())
                    ? "redirect:/login"
                    : "redirect:/reset-password?token=" + token;
        }

        redirectAttributes.addFlashAttribute("message", "Password updated. You can now sign in.");
        return "redirect:/login";
    }
}
