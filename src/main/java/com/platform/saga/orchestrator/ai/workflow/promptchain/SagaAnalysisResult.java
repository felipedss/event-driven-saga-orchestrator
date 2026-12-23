package com.platform.saga.orchestrator.ai.workflow.promptchain;

import com.platform.saga.orchestrator.ai.workflow.promptchain.stage.classification.FailureClassificationOutput;
import com.platform.saga.orchestrator.ai.workflow.promptchain.stage.execution.ExecutionAnalysisOutput;
import com.platform.saga.orchestrator.ai.workflow.routing.RoutingDecision;
import com.platform.saga.orchestrator.ai.workflow.routing.analysis.SpecializedAnalysisOutput;

/**
 * Aggregates the workflow's outputs. Each field is {@code null} if its step was not reached or did
 * not succeed — a later field is never fabricated when an earlier step failed.
 */
public record SagaAnalysisResult(
    ExecutionAnalysisOutput executionAnalysis,
    FailureClassificationOutput failureClassification,
    RoutingDecision routing,
    SpecializedAnalysisOutput specializedAnalysis) {}
