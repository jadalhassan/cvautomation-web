package com.cvautomation.web.api;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class NameMaskingUtilTest {

    @Test
    void masksTwoTokenNameAsFirstNameAndLastInitial() {
        assertThat(NameMaskingUtil.mask("Karim Abdallah")).isEqualTo("Karim A.");
    }

    @Test
    void masksSingleTokenNameAsInitialOnly() {
        assertThat(NameMaskingUtil.mask("Karim")).isEqualTo("K***");
    }

    @Test
    void masksNullOrBlankNameAsUnnamedCandidate() {
        assertThat(NameMaskingUtil.mask(null)).isEqualTo("Unnamed Candidate");
        assertThat(NameMaskingUtil.mask("   ")).isEqualTo("Unnamed Candidate");
    }
}
