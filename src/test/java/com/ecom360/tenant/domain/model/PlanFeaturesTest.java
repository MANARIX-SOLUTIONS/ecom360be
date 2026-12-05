package com.ecom360.tenant.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class PlanFeaturesTest {

  @Test
  void overrideWinsOverPlan() {
    Plan plan = new Plan();
    plan.setFeatureReports(false);
    assertThat(PlanFeatures.effective(plan, true, PlanFeatures.REPORTS)).isTrue();
    assertThat(PlanFeatures.effective(plan, null, PlanFeatures.REPORTS)).isFalse();
  }

  @Test
  void missingPlanAndOverrideIsOff() {
    assertThat(PlanFeatures.effective(null, null, PlanFeatures.API)).isFalse();
    assertThat(PlanFeatures.effective(null, true, PlanFeatures.API)).isTrue();
  }

  @Test
  void applyRejectsUnknownKey() {
    assertThatThrownBy(() -> PlanFeatures.apply(new Plan(), "nope", true))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
