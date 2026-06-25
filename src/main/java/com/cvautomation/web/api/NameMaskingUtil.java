package com.cvautomation.web.api;

public final class NameMaskingUtil {

    private NameMaskingUtil() {
    }

    public static String mask(String candidateName) {
        if (candidateName == null || candidateName.isBlank()) {
            return "Unnamed Candidate";
        }

        String[] tokens = candidateName.trim().split("\\s+");
        if (tokens.length >= 2) {
            return tokens[0] + " " + tokens[1].charAt(0) + ".";
        }

        return tokens[0].charAt(0) + "***";
    }
}
