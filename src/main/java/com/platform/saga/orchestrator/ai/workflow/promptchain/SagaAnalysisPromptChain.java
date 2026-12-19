package com.platform.saga.orchestrator.ai.workflow.promptchain;

import com.platform.saga.orchestrator.ai.model.SagaSnapshot;
import com.platform.saga.orchestrator.ai.workflow.AiWorkflow;
import com.platform.saga.orchestrator.ai.workflow.WorkflowResult;
import com.platform.saga.orchestrator.ai.workflow.promptchain.stage.PromptChainStage;
import com.platform.saga.orchestrator.ai.workflow.promptchain.stage.StageName;
import com.platform.saga.orchestrator.ai.workflow.promptchain.stage.StageResult;
import com.platform.saga.orchestrator.ai.workflow.promptchain.stage.StageStatus;
import com.platform.saga.orchestrator.ai.workflow.promptchain.stage.classification.FailureClassificationInput;
import com.platform.saga.orchestrator.ai.workflow.promptchain.stage.classification.FailureClassificationOutput;
import com.platform.saga.orchestrator.ai.workflow.promptchain.stage.classification.FailureClassificationStage;
import com.platform.saga.orchestrator.ai.workflow.promptchain.stage.execution.ExecutionAnalysisInput;
import com.platform.saga.orchestrator.ai.workflow.promptchain.stage.execution.ExecutionAnalysisOutput;
import com.platform.saga.orchestrator.ai.workflow.promptchain.stage.execution.ExecutionAnalysisStage;
import com.platform.saga.orchestrator.ai.workflow.routing.RoutingDecision;
import com.platform.saga.orchestrator.ai.workflow.routing.RoutingInput;
import com.platform.saga.orchestrator.ai.workflow.routing.SagaAnalysisRouter;
import com.platform.saga.orchestrator.ai.workflow.routing.analysis.CompensationAnalysisStage;
import com.platform.saga.orchestrator.ai.workflow.routing.analysis.GeneralAnalysisStage;
import com.platform.saga.orchestrator.ai.workflow.routing.analysis.InventoryAnalysisStage;
import com.platform.saga.orchestrator.ai.workflow.routing.analysis.PaymentAnalysisStage;
import com.platform.saga.orchestrator.ai.workflow.routing.analysis.SpecializedAnalysisInput;
import com.platform.saga.orchestrator.ai.workflow.routing.analysis.SpecializedAnalysisOutput;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * The {@link AiWorkflow} implementation for the saga-analysis use case: a prompt chain followed by
 * deterministic routing (ADR-0019).
 *
 * <p>Runs Execution Analysis → Failure Classification → {@link SagaAnalysisRouter} → exactly one
 * specialized analysis. Any failed step short-circuits into a partial {@link WorkflowResult} that
 * keeps the earlier outputs; nothing is retried and there is no fallback to another route.
 */
@Slf4j
@Component("sagaAnalysisWorkflow")
@RequiredArgsConstructor
public class SagaAnalysisPromptChain implements AiWorkflow<SagaSnapshot, SagaAnalysisResult> {

  private final ExecutionAnalysisStage executionAnalysisStage;
  private final FailureClassificationStage failureClassificationStage;
  private final SagaAnalysisRouter router;
  private final InventoryAnalysisStage inventoryAnalysisStage;
  private final PaymentAnalysisStage paymentAnalysisStage;
  private final CompensationAnalysisStage compensationAnalysisStage;
  private final GeneralAnalysisStage generalAnalysisStage;

  @Override
  public WorkflowResult<SagaAnalysisResult> run(SagaSnapshot saga, UUID analysisId) {
    StageResult<ExecutionAnalysisOutput> executionResult = runExecutionAnalysis(saga, analysisId);
    if (!executionResult.isSuccess()) {
      return new WorkflowResult<>(
          analysisId,
          false,
          List.of(executionResult),
          new SagaAnalysisResult(null, null, null, null));
    }
    ExecutionAnalysisOutput executionAnalysis = executionResult.output();

    StageResult<FailureClassificationOutput> classificationResult =
        runFailureClassification(saga, executionAnalysis, analysisId);
    if (!classificationResult.isSuccess()) {
      // No status-only fallback routing: a degraded classification must not look routed.
      return new WorkflowResult<>(
          analysisId,
          false,
          List.of(executionResult, classificationResult),
          new SagaAnalysisResult(executionAnalysis, null, null, null));
    }
    FailureClassificationOutput classification = classificationResult.output();

    RoutingDecision routing = route(saga, classification, analysisId);
    if (routing == null) {
      return new WorkflowResult<>(
          analysisId,
          false,
          List.of(executionResult, classificationResult),
          new SagaAnalysisResult(executionAnalysis, classification, null, null));
    }

    StageResult<SpecializedAnalysisOutput> specializedResult =
        runSpecializedAnalysis(
            new SpecializedAnalysisInput(saga, executionAnalysis, classification, routing),
            analysisId);

    boolean complete = specializedResult.isSuccess();
    SagaAnalysisResult result =
        new SagaAnalysisResult(
            executionAnalysis,
            classification,
            routing,
            complete ? specializedResult.output() : null);
    List<StageResult<?>> stageSummaries =
        List.of(executionResult, classificationResult, specializedResult);
    return new WorkflowResult<>(analysisId, complete, stageSummaries, result);
  }

  private StageResult<ExecutionAnalysisOutput> runExecutionAnalysis(
      SagaSnapshot saga, UUID analysisId) {
    try {
      return executionAnalysisStage.execute(new ExecutionAnalysisInput(saga), analysisId);
    } catch (Exception e) {
      log.error("[{}] Execution Analysis stage threw unexpectedly", analysisId, e);
      return StageResult.failure(
          StageName.EXECUTION_ANALYSIS, StageStatus.UNEXPECTED_ERROR, e.getMessage(), null);
    }
  }

  private StageResult<FailureClassificationOutput> runFailureClassification(
      SagaSnapshot saga, ExecutionAnalysisOutput executionAnalysis, UUID analysisId) {
    try {
      return failureClassificationStage.execute(
          new FailureClassificationInput(
              executionAnalysis, saga.status(), saga.cancellationReason()),
          analysisId);
    } catch (Exception e) {
      log.error("[{}] Failure Classification stage threw unexpectedly", analysisId, e);
      return StageResult.failure(
          StageName.FAILURE_CLASSIFICATION, StageStatus.UNEXPECTED_ERROR, e.getMessage(), null);
    }
  }

  /** Returns {@code null} only if the router itself throws, which would be a bug. */
  private RoutingDecision route(
      SagaSnapshot saga, FailureClassificationOutput classification, UUID analysisId) {
    RoutingInput input;
    RoutingDecision decision;
    try {
      input = RoutingInput.of(saga.status(), classification);
      decision = router.route(input);
    } catch (Exception e) {
      log.error("[{}] Routing failed unexpectedly, sagaId={}", analysisId, saga.sagaId(), e);
      return null;
    }
    log.info(
        "[{}] Routing decision sagaId={} sagaStatus={} executionAssessment={} category={}"
            + " confidence={} route={} rule={} notes={}",
        analysisId,
        saga.sagaId(),
        input.sagaStatus(),
        input.executionAssessment(),
        input.category(),
        input.confidence(),
        decision.route(),
        decision.rule(),
        decision.notes());
    return decision;
  }

  private StageResult<SpecializedAnalysisOutput> runSpecializedAnalysis(
      SpecializedAnalysisInput input, UUID analysisId) {
    // Exhaustive switch: a new AnalysisRoute without a stage does not compile.
    record Selected(
        StageName stageName,
        PromptChainStage<SpecializedAnalysisInput, SpecializedAnalysisOutput> stage) {}
    Selected selected =
        switch (input.routing().route()) {
          case INVENTORY -> new Selected(StageName.INVENTORY_ANALYSIS, inventoryAnalysisStage);
          case PAYMENT -> new Selected(StageName.PAYMENT_ANALYSIS, paymentAnalysisStage);
          case COMPENSATION ->
              new Selected(StageName.COMPENSATION_ANALYSIS, compensationAnalysisStage);
          case GENERAL -> new Selected(StageName.GENERAL_ANALYSIS, generalAnalysisStage);
        };
    try {
      return selected.stage().execute(input, analysisId);
    } catch (Exception e) {
      log.error("[{}] {} stage threw unexpectedly", analysisId, selected.stageName(), e);
      return StageResult.failure(
          selected.stageName(), StageStatus.UNEXPECTED_ERROR, e.getMessage(), null);
    }
  }
}
