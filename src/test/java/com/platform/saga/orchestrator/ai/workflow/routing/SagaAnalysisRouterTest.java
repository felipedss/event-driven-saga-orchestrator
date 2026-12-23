package com.platform.saga.orchestrator.ai.workflow.routing;

import static org.assertj.core.api.Assertions.assertThat;

import com.platform.saga.orchestrator.ai.workflow.promptchain.stage.classification.ExecutionAssessment;
import com.platform.saga.orchestrator.ai.workflow.promptchain.stage.classification.FailureCategory;
import com.platform.saga.orchestrator.ai.workflow.promptchain.stage.classification.FailureClassificationOutput;
import com.platform.saga.orchestrator.model.SagaStatus;
import java.lang.reflect.Constructor;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class SagaAnalysisRouterTest {

  private final SagaAnalysisRouter router = new SagaAnalysisRouter();

  // ── the rules table (ADR-0019 R1–R6) ────────────────────────────────────────────────────────

  @ParameterizedTest
  @CsvSource({
    "PAYMENT_FAILED, PAYMENT_PROVIDER_FAILURE, COMPENSATING, COMPENSATION, STATUS_COMPENSATION",
    "COMPENSATING, COMPENSATION_FAILURE, COMPENSATING, COMPENSATION, STATUS_COMPENSATION",
    "INVENTORY_FAILED, INVENTORY_FAILURE, TERMINAL_FAILURE, INVENTORY, STATUS_INVENTORY_FAILED",
    "CANCELLED, COMPENSATION_FAILURE, TERMINAL_FAILURE, COMPENSATION,"
        + " CATEGORY_COMPENSATION_FAILURE",
    "CANCELLED, INVENTORY_FAILURE, TERMINAL_FAILURE, INVENTORY, CATEGORY_INVENTORY_FAILURE",
    "CANCELLED, PAYMENT_PROVIDER_FAILURE, TERMINAL_FAILURE, PAYMENT, CATEGORY_PAYMENT_FAILURE",
    "CANCELLED, TIMEOUT, TERMINAL_FAILURE, GENERAL, FALLBACK_GENERAL",
    "CANCELLED, UNKNOWN, TERMINAL_FAILURE, GENERAL, FALLBACK_GENERAL",
    "CANCELLED, PAYMENT_PROVIDER_FAILURE, UNKNOWN, GENERAL, FALLBACK_GENERAL",
    "COMPLETED, UNKNOWN, TERMINAL_SUCCESS, GENERAL, FALLBACK_GENERAL",
    "PAYMENT_PENDING, PAYMENT_PROVIDER_FAILURE, IN_PROGRESS, GENERAL, FALLBACK_GENERAL",
    "STARTED, UNKNOWN, IN_PROGRESS, GENERAL, FALLBACK_GENERAL",
  })
  void route_followsRulesTable(
      SagaStatus status,
      FailureCategory category,
      ExecutionAssessment assessment,
      AnalysisRoute expectedRoute,
      RoutingRule expectedRule) {
    RoutingDecision decision = router.route(new RoutingInput(status, assessment, category, 0.8));

    assertThat(decision.route()).isEqualTo(expectedRoute);
    assertThat(decision.rule()).isEqualTo(expectedRule);
  }

  @Test
  void route_statusWinsOverContradictingCategory_forInventoryFailed() {
    RoutingDecision decision =
        router.route(
            new RoutingInput(
                SagaStatus.INVENTORY_FAILED,
                ExecutionAssessment.TERMINAL_FAILURE,
                FailureCategory.PAYMENT_PROVIDER_FAILURE,
                0.9));

    assertThat(decision.route()).isEqualTo(AnalysisRoute.INVENTORY);
    assertThat(decision.rule()).isEqualTo(RoutingRule.STATUS_INVENTORY_FAILED);
    assertThat(decision.notes())
        .containsExactly(
            "category PAYMENT_PROVIDER_FAILURE disagrees with status INVENTORY_FAILED");
  }

  @Test
  void route_statusWinsOverContradictingCategory_forCompensating() {
    RoutingDecision decision =
        router.route(
            new RoutingInput(
                SagaStatus.COMPENSATING,
                ExecutionAssessment.COMPENSATING,
                FailureCategory.INVENTORY_FAILURE,
                0.9));

    assertThat(decision.route()).isEqualTo(AnalysisRoute.COMPENSATION);
    assertThat(decision.rule()).isEqualTo(RoutingRule.STATUS_COMPENSATION);
    assertThat(decision.notes())
        .containsExactly("category INVENTORY_FAILURE disagrees with status COMPENSATING");
  }

  @Test
  void route_consistentCategoryOnStatusRule_addsNoNote() {
    RoutingDecision decision =
        router.route(
            new RoutingInput(
                SagaStatus.PAYMENT_FAILED,
                ExecutionAssessment.COMPENSATING,
                FailureCategory.PAYMENT_PROVIDER_FAILURE,
                0.9));

    assertThat(decision.notes()).isEmpty();
  }

  @Test
  void route_statusRuleIgnoresUnknownAssessment_butNotesIt() {
    RoutingDecision decision =
        router.route(
            new RoutingInput(
                SagaStatus.INVENTORY_FAILED,
                ExecutionAssessment.UNKNOWN,
                FailureCategory.INVENTORY_FAILURE,
                0.9));

    assertThat(decision.route()).isEqualTo(AnalysisRoute.INVENTORY);
    assertThat(decision.notes())
        .containsExactly(
            "executionAssessment UNKNOWN ignored; route decided by status INVENTORY_FAILED");
  }

  @Test
  void route_unrecognizedStatus_fallsBackToGeneral() {
    RoutingInput input =
        RoutingInput.of(
            "SOME_FUTURE_STATUS",
            new FailureClassificationOutput(
                FailureCategory.INVENTORY_FAILURE, ExecutionAssessment.UNKNOWN, 0.9, "r"));

    RoutingDecision decision = router.route(input);

    assertThat(input.sagaStatus()).isNull();
    assertThat(decision.route()).isEqualTo(AnalysisRoute.GENERAL);
    assertThat(decision.rule()).isEqualTo(RoutingRule.FALLBACK_GENERAL);
    assertThat(decision.notes()).containsExactly("saga status unrecognized");
  }

  @Test
  void route_isIndependentOfConfidence() {
    RoutingDecision low =
        router.route(
            new RoutingInput(
                SagaStatus.CANCELLED,
                ExecutionAssessment.TERMINAL_FAILURE,
                FailureCategory.PAYMENT_PROVIDER_FAILURE,
                0.0));
    RoutingDecision high =
        router.route(
            new RoutingInput(
                SagaStatus.CANCELLED,
                ExecutionAssessment.TERMINAL_FAILURE,
                FailureCategory.PAYMENT_PROVIDER_FAILURE,
                1.0));

    assertThat(low).isEqualTo(high);
    assertThat(low.route()).isEqualTo(AnalysisRoute.PAYMENT);
  }

  @Test
  void route_isTotal_andEveryFallbackExplainsItself() {
    List<SagaStatus> statuses = new ArrayList<>(Arrays.asList(SagaStatus.values()));
    statuses.add(null);

    int combinations = 0;
    for (SagaStatus status : statuses) {
      for (FailureCategory category : FailureCategory.values()) {
        for (ExecutionAssessment assessment : ExecutionAssessment.values()) {
          RoutingDecision decision =
              router.route(new RoutingInput(status, assessment, category, 0.5));

          assertThat(decision).isNotNull();
          assertThat(decision.route()).isNotNull();
          assertThat(decision.rule()).isNotNull();
          assertThat(decision.notes()).isNotNull();
          if (decision.rule() == RoutingRule.FALLBACK_GENERAL) {
            assertThat(decision.route()).isEqualTo(AnalysisRoute.GENERAL);
            assertThat(decision.notes()).hasSize(1);
          }
          combinations++;
        }
      }
    }
    assertThat(combinations).isEqualTo(11 * 7 * 5);
  }

  @Test
  void router_hasNoDependencies_soItCannotCallAModel() {
    Constructor<?>[] constructors = SagaAnalysisRouter.class.getDeclaredConstructors();
    assertThat(constructors).hasSize(1);
    assertThat(constructors[0].getParameterCount()).isZero();
    assertThat(SagaAnalysisRouter.class.getDeclaredFields())
        .allMatch(field -> Modifier.isStatic(field.getModifiers()));
  }
}
