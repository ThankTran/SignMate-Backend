package com.signmate.service;

import static org.assertj.core.api.Assertions.*;

import java.text.Normalizer;
import org.junit.jupiter.api.Test;

class PolicyHardeningTest {

    @Test
    void boundaryUsesOneRoundedPercentage() {
        assertThat(LearningService.percentage(16, 23)).isEqualTo(70);
        assertThat(LearningService.percentage(0, 0)).isZero();
        assertThat(LearningService.percentage(15, 23)).isEqualTo(65);
    }

    @Test
    void topicsIgnoreCaseWhitespaceAndUnicodeComposition() {
        assertThat(CallService.topicKey("  GIA   ĐÌNH  ")).isEqualTo(
            CallService.topicKey(Normalizer.normalize("Gia đình", Normalizer.Form.NFD))
        );
    }
}
