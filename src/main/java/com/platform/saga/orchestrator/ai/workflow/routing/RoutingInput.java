package com.platform.saga.orchestrator.ai.workflow.routing;

import com.platform.saga.orchestrator.ai.workflow.promptchain.stage.classification.ExecutionAssessment;
import com.platform.saga.orchestrator.ai.workflow.promptchain.stage.classification.FailureCategory;
import com.platform.saga.orchestrator.ai.workflow.promptchain.stage.classification.FailureClassificationOutput;
import com.platform.saga.orchestrator.model.SagaStatus;

/**
 * {@code sagaStatus} is the real, persisted status ({@code null} if unrecognized). {@code
 * executionAssessment} was validated against it by Failure Classification; {@code category} was
 * not. {@code confidence} is carried for logging only and is never a routing condition.
 */
public record RoutingInput(
    SagaStatus sagaStatus,
    ExecutionAssessment executionAssessment,
    FailureCategory category,
    double confidence) {

  public static RoutingInput of(String sagaStatus, FailureClassificationOutput classification) {
    return new RoutingInput(
        parseStatus(sagaStatus),
        classification.executionAssessment(),
        classification.category(),
        classification.confidence());
  }

  private static SagaStatus parseStatus(String status) {
    if (status == null) {
      return null;
    }
    try {
      return SagaStatus.valueOf(status.trim());
    } catch (IllegalArgumentException e) {
      return null;
    }
  }
}
