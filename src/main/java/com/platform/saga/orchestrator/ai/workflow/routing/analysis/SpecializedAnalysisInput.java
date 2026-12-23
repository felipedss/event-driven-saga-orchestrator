package com.platform.saga.orchestrator.ai.workflow.routing.analysis;

import com.platform.saga.orchestrator.ai.model.SagaSnapshot;
import com.platform.saga.orchestrator.ai.workflow.promptchain.stage.classification.FailureClassificationOutput;
import com.platform.saga.orchestrator.ai.workflow.promptchain.stage.execution.ExecutionAnalysisOutput;
import com.platform.saga.orchestrator.ai.workflow.routing.RoutingDecision;

/**
 * Shared by all four specialized stages. Each stage passes only its own subset of these facts to
 * the model — see each stage's {@code PROVIDED_EVIDENCE}.
 */
public record SpecializedAnalysisInput(
    SagaSnapshot saga,
    ExecutionAnalysisOutput executionAnalysis,
    FailureClassificationOutput failureClassification,
    RoutingDecision routing) {}
