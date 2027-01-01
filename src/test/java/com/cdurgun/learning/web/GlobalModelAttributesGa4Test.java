package com.cdurgun.learning.web;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;

class GlobalModelAttributesGa4Test {

    @Test
    void returnsNullWhenConsentIsDisabledEvenWithValidMeasurementId() {
        GlobalModelAttributes attrs = new GlobalModelAttributes(
                "https://www.learnforgex.com", null, null, null, false, "G-ABC123XYZ");
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/en/topics/enum");

        assertThat(attrs.ga4MeasurementId(request)).isNull();
    }

    @Test
    void normalizesValidMeasurementIdAndRejectsInvalidValues() {
        assertThat(GlobalModelAttributes.normalizeGa4MeasurementId("  G-ABC123XYZ  ")).isEqualTo("G-ABC123XYZ");
        assertThat(GlobalModelAttributes.normalizeGa4MeasurementId("")).isNull();
        assertThat(GlobalModelAttributes.normalizeGa4MeasurementId("   ")).isNull();
        assertThat(GlobalModelAttributes.normalizeGa4MeasurementId(null)).isNull();
        assertThat(GlobalModelAttributes.normalizeGa4MeasurementId("UA-12345-1")).isNull();
        assertThat(GlobalModelAttributes.normalizeGa4MeasurementId("G-")).isNull();
        assertThat(GlobalModelAttributes.normalizeGa4MeasurementId("G-123\"><script>")).isNull();
    }

    @Test
    void excludesAdminPathsButAllowsPublicPaths() {
        GlobalModelAttributes attrs = new GlobalModelAttributes(
                "https://www.learnforgex.com", null, null, null, true, "G-ABC123XYZ");

        assertThat(attrs.ga4MeasurementId(new MockHttpServletRequest("GET", "/en/admin"))).isNull();
        assertThat(attrs.ga4MeasurementId(new MockHttpServletRequest("GET", "/tr/admin/questions"))).isNull();
        assertThat(attrs.ga4MeasurementId(new MockHttpServletRequest("GET", "/en/admin/ai-tutor"))).isNull();
        assertThat(attrs.ga4MeasurementId(new MockHttpServletRequest("GET", "/en"))).isEqualTo("G-ABC123XYZ");
        assertThat(attrs.ga4MeasurementId(new MockHttpServletRequest("GET", "/tr/topics/enum"))).isEqualTo("G-ABC123XYZ");
    }
}
