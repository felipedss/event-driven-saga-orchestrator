package com.platform.saga.orchestrator.ai.controller.dto;

import com.platform.saga.orchestrator.ai.workflow.WorkflowResult;
import com.platform.saga.orchestrator.ai.workflow.promptchain.SagaAnalysisResult;
import com.platform.saga.orchestrator.ai.workflow.promptchain.stage.classification.FailureClassificationOutput;
import com.platform.saga.orchestrator.ai.workflow.promptchain.stage.execution.ExecutionAnalysisOutput;
import com.platform.saga.orchestrator.ai.workflow.routing.RoutingDecision;
import com.platform.saga.orchestrator.ai.workflow.routing.analysis.SpecializedAnalysisOutput;
import java.util.List;
import java.util.UUID;

/**
 * The endpoint's response envelope, chosen to stay stable as the internal workflow evolves. New
 * workflow steps add fields (ADR-0019 added {@code routing} and {@code specializedAnalysis}); none
 * should ever require a breaking API change.
 */
public record SagaAnalysisResponse(
    UUID analysisId,
    boolean complete,
    ExecutionAnalysisOutput executionAnalysis,
    FailureClassificationOutput failureClassification,
    RoutingDecision routing,
    SpecializedAnalysisOutput specializedAnalysis,
    List<StageSummary> stageSummaries) {

  public static SagaAnalysisResponse from(WorkflowResult<SagaAnalysisResult> result) {
    SagaAnalysisResult output = result.output();
    return new SagaAnalysisResponse(
        result.analysisId(),
        result.complete(),
        output != null ? output.executionAnalysis() : null,
        output != null ? output.failureClassification() : null,
        output != null ? output.routing() : null,
        output != null ? output.specializedAnalysis() : null,
        result.stageSummaries().stream().map(StageSummary::from).toList());
  }
}
