package com.platform.saga.orchestrator.ai.workflow.routing;

import com.platform.saga.orchestrator.ai.workflow.promptchain.stage.classification.ExecutionAssessment;
import com.platform.saga.orchestrator.ai.workflow.promptchain.stage.classification.FailureCategory;
import com.platform.saga.orchestrator.model.SagaStatus;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * Deterministic dispatch from Failure Classification to one specialized analysis (ADR-0019). No
 * LLM, no dependencies, no state: the same input always yields the same decision.
 *
 * <p>The persisted {@link SagaStatus} wins over the model-produced {@link FailureCategory}; the
 * category is consulted only for {@code CANCELLED}, where status alone cannot tell which path led
 * there, and only when the classifier's assessment is not {@code UNKNOWN}. Rules match explicit
 * values only, so a new status or category falls through to {@link AnalysisRoute#GENERAL}.
 */
@Component
public class SagaAnalysisRouter {

  public RoutingDecision route(RoutingInput input) {
    SagaStatus status = input.sagaStatus();
    FailureCategory category = input.category();
    ExecutionAssessment assessment = input.executionAssessment();

    if (status == SagaStatus.PAYMENT_FAILED || status == SagaStatus.COMPENSATING) {
      List<String> notes = new ArrayList<>();
      if (category == FailureCategory.INVENTORY_FAILURE) {
        notes.add(disagreement(category, status));
      }
      addUnknownAssessmentNote(notes, assessment, status);
      return decision(AnalysisRoute.COMPENSATION, RoutingRule.STATUS_COMPENSATION, notes);
    }

    if (status == SagaStatus.INVENTORY_FAILED) {
      List<String> notes = new ArrayList<>();
      if (category == FailureCategory.PAYMENT_PROVIDER_FAILURE
          || category == FailureCategory.COMPENSATION_FAILURE) {
        notes.add(disagreement(category, status));
      }
      addUnknownAssessmentNote(notes, assessment, status);
      return decision(AnalysisRoute.INVENTORY, RoutingRule.STATUS_INVENTORY_FAILED, notes);
    }

    if (status == null) {
      return fallback("saga status unrecognized");
    }

    if (status != SagaStatus.CANCELLED) {
      return fallback("status " + status + " has no specialized route");
    }

    if (assessment == ExecutionAssessment.UNKNOWN) {
      return fallback("executionAssessment UNKNOWN; category not used for routing");
    }

    if (category == FailureCategory.COMPENSATION_FAILURE) {
      return decision(
          AnalysisRoute.COMPENSATION, RoutingRule.CATEGORY_COMPENSATION_FAILURE, List.of());
    }
    if (category == FailureCategory.INVENTORY_FAILURE) {
      return decision(AnalysisRoute.INVENTORY, RoutingRule.CATEGORY_INVENTORY_FAILURE, List.of());
    }
    if (category == FailureCategory.PAYMENT_PROVIDER_FAILURE) {
      return decision(AnalysisRoute.PAYMENT, RoutingRule.CATEGORY_PAYMENT_FAILURE, List.of());
    }
    return fallback("category " + category + " has no specialized route");
  }

  private static void addUnknownAssessmentNote(
      List<String> notes, ExecutionAssessment assessment, SagaStatus status) {
    if (assessment == ExecutionAssessment.UNKNOWN) {
      notes.add("executionAssessment UNKNOWN ignored; route decided by status " + status);
    }
  }

  private static String disagreement(FailureCategory category, SagaStatus status) {
    return "category " + category + " disagrees with status " + status;
  }

  private static RoutingDecision fallback(String reason) {
    return decision(AnalysisRoute.GENERAL, RoutingRule.FALLBACK_GENERAL, List.of(reason));
  }

  private static RoutingDecision decision(
      AnalysisRoute route, RoutingRule rule, List<String> notes) {
    return new RoutingDecision(route, rule, List.copyOf(notes));
  }
}
