package com.platform.saga.orchestrator.ai.workflow.promptchain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.platform.saga.orchestrator.ai.model.SagaSnapshot;
import com.platform.saga.orchestrator.ai.workflow.WorkflowResult;
import com.platform.saga.orchestrator.ai.workflow.promptchain.stage.PromptChainStage;
import com.platform.saga.orchestrator.ai.workflow.promptchain.stage.StageName;
import com.platform.saga.orchestrator.ai.workflow.promptchain.stage.StageResult;
import com.platform.saga.orchestrator.ai.workflow.promptchain.stage.StageStatus;
import com.platform.saga.orchestrator.ai.workflow.promptchain.stage.classification.ExecutionAssessment;
import com.platform.saga.orchestrator.ai.workflow.promptchain.stage.classification.FailureCategory;
import com.platform.saga.orchestrator.ai.workflow.promptchain.stage.classification.FailureClassificationInput;
import com.platform.saga.orchestrator.ai.workflow.promptchain.stage.classification.FailureClassificationOutput;
import com.platform.saga.orchestrator.ai.workflow.promptchain.stage.classification.FailureClassificationStage;
import com.platform.saga.orchestrator.ai.workflow.promptchain.stage.execution.DataCompleteness;
import com.platform.saga.orchestrator.ai.workflow.promptchain.stage.execution.ExecutionAnalysisOutput;
import com.platform.saga.orchestrator.ai.workflow.promptchain.stage.execution.ExecutionAnalysisStage;
import com.platform.saga.orchestrator.ai.workflow.routing.AnalysisRoute;
import com.platform.saga.orchestrator.ai.workflow.routing.RoutingRule;
import com.platform.saga.orchestrator.ai.workflow.routing.SagaAnalysisRouter;
import com.platform.saga.orchestrator.ai.workflow.routing.analysis.CompensationAnalysisStage;
import com.platform.saga.orchestrator.ai.workflow.routing.analysis.EvidenceField;
import com.platform.saga.orchestrator.ai.workflow.routing.analysis.GeneralAnalysisStage;
import com.platform.saga.orchestrator.ai.workflow.routing.analysis.InventoryAnalysisStage;
import com.platform.saga.orchestrator.ai.workflow.routing.analysis.PaymentAnalysisStage;
import com.platform.saga.orchestrator.ai.workflow.routing.analysis.SpecializedAnalysisInput;
import com.platform.saga.orchestrator.ai.workflow.routing.analysis.SpecializedAnalysisOutput;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class SagaAnalysisPromptChainTest {

  @Mock private ExecutionAnalysisStage executionAnalysisStage;
  @Mock private FailureClassificationStage failureClassificationStage;
  @Spy private SagaAnalysisRouter router = new SagaAnalysisRouter();
  @Mock private InventoryAnalysisStage inventoryAnalysisStage;
  @Mock private PaymentAnalysisStage paymentAnalysisStage;
  @Mock private CompensationAnalysisStage compensationAnalysisStage;
  @Mock private GeneralAnalysisStage generalAnalysisStage;
  @InjectMocks private SagaAnalysisPromptChain chain;

  private static final UUID ANALYSIS_ID = UUID.randomUUID();

  // ── chain: stages 1 → 2 (unchanged behavior) ─────────────────────────────────────────────

  @Test
  void run_passesStage1OutputExactlyIntoStage2Input() {
    ExecutionAnalysisOutput executionOutput = executionOutput("PAYMENT_PENDING");
    stubExecution(executionOutput);
    FailureClassificationOutput classificationOutput =
        classification(FailureCategory.UNKNOWN, ExecutionAssessment.IN_PROGRESS);
    stubClassification(classificationOutput);
    SpecializedAnalysisOutput generalOutput = specializedOutput();
    when(generalAnalysisStage.execute(any(), eq(ANALYSIS_ID)))
        .thenReturn(StageResult.success(StageName.GENERAL_ANALYSIS, generalOutput, null));

    WorkflowResult<SagaAnalysisResult> result =
        chain.run(sagaSnapshot("PAYMENT_PENDING", "reason"), ANALYSIS_ID);

    ArgumentCaptor<FailureClassificationInput> captor =
        ArgumentCaptor.forClass(FailureClassificationInput.class);
    verify(failureClassificationStage).execute(captor.capture(), eq(ANALYSIS_ID));
    assertThat(captor.getValue().executionAnalysis()).isEqualTo(executionOutput);
    assertThat(captor.getValue().sagaStatus()).isEqualTo("PAYMENT_PENDING");
    assertThat(captor.getValue().cancellationReason()).isEqualTo("reason");
    assertThat(result.complete()).isTrue();
    assertThat(result.output().executionAnalysis()).isEqualTo(executionOutput);
    assertThat(result.output().failureClassification()).isEqualTo(classificationOutput);
    assertThat(result.output().routing().route()).isEqualTo(AnalysisRoute.GENERAL);
    assertThat(result.output().specializedAnalysis()).isEqualTo(generalOutput);
    assertThat(result.stageSummaries()).hasSize(3);
  }

  @Test
  void run_neverInvokesStage2OrRouting_whenStage1Fails() {
    when(executionAnalysisStage.execute(any(), eq(ANALYSIS_ID)))
        .thenReturn(
            StageResult.failure(
                StageName.EXECUTION_ANALYSIS, StageStatus.PROVIDER_ERROR, "boom", null));

    WorkflowResult<SagaAnalysisResult> result =
        chain.run(sagaSnapshot("PAYMENT_PENDING", null), ANALYSIS_ID);

    verify(failureClassificationStage, never()).execute(any(), any());
    verify(router, never()).route(any());
    verifyNoSpecializedStageCalled();
    assertThat(result.complete()).isFalse();
    assertThat(result.output().executionAnalysis()).isNull();
    assertThat(result.output().failureClassification()).isNull();
    assertThat(result.output().routing()).isNull();
    assertThat(result.output().specializedAnalysis()).isNull();
    assertThat(result.stageSummaries()).hasSize(1);
  }

  @Test
  void run_neverRoutes_whenStage2Fails() {
    ExecutionAnalysisOutput executionOutput = executionOutput("CANCELLED");
    stubExecution(executionOutput);
    when(failureClassificationStage.execute(any(), eq(ANALYSIS_ID)))
        .thenReturn(
            StageResult.failure(
                StageName.FAILURE_CLASSIFICATION,
                StageStatus.VALIDATION_FAILED,
                "bad output",
                null));

    WorkflowResult<SagaAnalysisResult> result =
        chain.run(sagaSnapshot("CANCELLED", null), ANALYSIS_ID);

    verify(router, never()).route(any());
    verifyNoSpecializedStageCalled();
    assertThat(result.complete()).isFalse();
    assertThat(result.output().executionAnalysis()).isEqualTo(executionOutput);
    assertThat(result.output().failureClassification()).isNull();
    assertThat(result.output().routing()).isNull();
    assertThat(result.output().specializedAnalysis()).isNull();
    assertThat(result.stageSummaries()).hasSize(2);
  }

  // ── routing → exactly one specialized stage ──────────────────────────────────────────────

  @ParameterizedTest
  @CsvSource({
    "COMPENSATING, PAYMENT_PROVIDER_FAILURE, COMPENSATING, COMPENSATION",
    "INVENTORY_FAILED, INVENTORY_FAILURE, TERMINAL_FAILURE, INVENTORY",
    "CANCELLED, PAYMENT_PROVIDER_FAILURE, TERMINAL_FAILURE, PAYMENT",
    "CANCELLED, COMPENSATION_FAILURE, TERMINAL_FAILURE, COMPENSATION",
    "COMPLETED, UNKNOWN, TERMINAL_SUCCESS, GENERAL",
  })
  void run_callsExactlyTheSelectedSpecializedStage(
      String status,
      FailureCategory category,
      ExecutionAssessment assessment,
      AnalysisRoute expectedRoute) {
    stubExecution(executionOutput(status));
    stubClassification(classification(category, assessment));
    PromptChainStage<SpecializedAnalysisInput, SpecializedAnalysisOutput> selected =
        stagesByRoute().get(expectedRoute);
    when(selected.execute(any(), eq(ANALYSIS_ID)))
        .thenReturn(StageResult.success(stageNameFor(expectedRoute), specializedOutput(), null));

    WorkflowResult<SagaAnalysisResult> result =
        chain.run(sagaSnapshot(status, "reason"), ANALYSIS_ID);

    stagesByRoute()
        .forEach(
            (route, stage) ->
                verify(stage, times(route == expectedRoute ? 1 : 0)).execute(any(), any()));
    assertThat(result.complete()).isTrue();
    assertThat(result.output().routing().route()).isEqualTo(expectedRoute);
    assertThat(result.stageSummaries().get(2).stageName()).isEqualTo(stageNameFor(expectedRoute));
  }

  @Test
  void run_passesExactStageOutputsAndRoutingIntoSpecializedInput() {
    SagaSnapshot saga = sagaSnapshot("INVENTORY_FAILED", "Insufficient stock");
    ExecutionAnalysisOutput executionOutput = executionOutput("INVENTORY_FAILED");
    stubExecution(executionOutput);
    FailureClassificationOutput classificationOutput =
        classification(FailureCategory.INVENTORY_FAILURE, ExecutionAssessment.TERMINAL_FAILURE);
    stubClassification(classificationOutput);
    when(inventoryAnalysisStage.execute(any(), eq(ANALYSIS_ID)))
        .thenReturn(StageResult.success(StageName.INVENTORY_ANALYSIS, specializedOutput(), null));

    WorkflowResult<SagaAnalysisResult> result = chain.run(saga, ANALYSIS_ID);

    ArgumentCaptor<SpecializedAnalysisInput> captor =
        ArgumentCaptor.forClass(SpecializedAnalysisInput.class);
    verify(inventoryAnalysisStage).execute(captor.capture(), eq(ANALYSIS_ID));
    assertThat(captor.getValue().saga()).isSameAs(saga);
    assertThat(captor.getValue().executionAnalysis()).isSameAs(executionOutput);
    assertThat(captor.getValue().failureClassification()).isSameAs(classificationOutput);
    assertThat(captor.getValue().routing()).isEqualTo(result.output().routing());
    assertThat(captor.getValue().routing().rule()).isEqualTo(RoutingRule.STATUS_INVENTORY_FAILED);
  }

  @Test
  void run_keepsEarlierOutputs_andDoesNotFallBack_whenSpecializedStageFails() {
    ExecutionAnalysisOutput executionOutput = executionOutput("CANCELLED");
    stubExecution(executionOutput);
    FailureClassificationOutput classificationOutput =
        classification(
            FailureCategory.PAYMENT_PROVIDER_FAILURE, ExecutionAssessment.TERMINAL_FAILURE);
    stubClassification(classificationOutput);
    when(paymentAnalysisStage.execute(any(), eq(ANALYSIS_ID)))
        .thenReturn(
            StageResult.failure(
                StageName.PAYMENT_ANALYSIS, StageStatus.PROVIDER_ERROR, "boom", null));

    WorkflowResult<SagaAnalysisResult> result =
        chain.run(sagaSnapshot("CANCELLED", "Payment declined"), ANALYSIS_ID);

    verify(paymentAnalysisStage, times(1)).execute(any(), any());
    verify(generalAnalysisStage, never()).execute(any(), any());
    verify(inventoryAnalysisStage, never()).execute(any(), any());
    verify(compensationAnalysisStage, never()).execute(any(), any());
    assertThat(result.complete()).isFalse();
    assertThat(result.output().executionAnalysis()).isEqualTo(executionOutput);
    assertThat(result.output().failureClassification()).isEqualTo(classificationOutput);
    assertThat(result.output().routing().route()).isEqualTo(AnalysisRoute.PAYMENT);
    assertThat(result.output().specializedAnalysis()).isNull();
    assertThat(result.stageSummaries()).hasSize(3);
    assertThat(result.stageSummaries().get(2).status()).isEqualTo(StageStatus.PROVIDER_ERROR);
  }

  @Test
  void run_mapsThrowingSpecializedStageToUnexpectedError() {
    stubExecution(executionOutput("COMPENSATING"));
    stubClassification(
        classification(FailureCategory.PAYMENT_PROVIDER_FAILURE, ExecutionAssessment.COMPENSATING));
    when(compensationAnalysisStage.execute(any(), eq(ANALYSIS_ID)))
        .thenThrow(new RuntimeException("bug"));

    WorkflowResult<SagaAnalysisResult> result =
        chain.run(sagaSnapshot("COMPENSATING", "Payment declined"), ANALYSIS_ID);

    assertThat(result.complete()).isFalse();
    StageResult<?> summary = result.stageSummaries().get(2);
    assertThat(summary.stageName()).isEqualTo(StageName.COMPENSATION_ANALYSIS);
    assertThat(summary.status()).isEqualTo(StageStatus.UNEXPECTED_ERROR);
  }

  @Test
  void run_returnsPartialResult_whenRouterThrows() {
    ExecutionAnalysisOutput executionOutput = executionOutput("CANCELLED");
    stubExecution(executionOutput);
    FailureClassificationOutput classificationOutput =
        classification(FailureCategory.INVENTORY_FAILURE, ExecutionAssessment.TERMINAL_FAILURE);
    stubClassification(classificationOutput);
    doThrow(new IllegalStateException("router bug")).when(router).route(any());

    WorkflowResult<SagaAnalysisResult> result =
        chain.run(sagaSnapshot("CANCELLED", null), ANALYSIS_ID);

    verifyNoSpecializedStageCalled();
    assertThat(result.complete()).isFalse();
    assertThat(result.output().executionAnalysis()).isEqualTo(executionOutput);
    assertThat(result.output().failureClassification()).isEqualTo(classificationOutput);
    assertThat(result.output().routing()).isNull();
    assertThat(result.output().specializedAnalysis()).isNull();
    assertThat(result.stageSummaries()).hasSize(2);
  }

  // ── helpers ──────────────────────────────────────────────────────────────────────────────

  private void stubExecution(ExecutionAnalysisOutput output) {
    when(executionAnalysisStage.execute(any(), eq(ANALYSIS_ID)))
        .thenReturn(StageResult.success(StageName.EXECUTION_ANALYSIS, output, null));
  }

  private void stubClassification(FailureClassificationOutput output) {
    when(failureClassificationStage.execute(any(), eq(ANALYSIS_ID)))
        .thenReturn(StageResult.success(StageName.FAILURE_CLASSIFICATION, output, null));
  }

  private void verifyNoSpecializedStageCalled() {
    stagesByRoute().values().forEach(stage -> verify(stage, never()).execute(any(), any()));
  }

  private Map<AnalysisRoute, PromptChainStage<SpecializedAnalysisInput, SpecializedAnalysisOutput>>
      stagesByRoute() {
    return Map.of(
        AnalysisRoute.INVENTORY, inventoryAnalysisStage,
        AnalysisRoute.PAYMENT, paymentAnalysisStage,
        AnalysisRoute.COMPENSATION, compensationAnalysisStage,
        AnalysisRoute.GENERAL, generalAnalysisStage);
  }

  private static StageName stageNameFor(AnalysisRoute route) {
    return switch (route) {
      case INVENTORY -> StageName.INVENTORY_ANALYSIS;
      case PAYMENT -> StageName.PAYMENT_ANALYSIS;
      case COMPENSATION -> StageName.COMPENSATION_ANALYSIS;
      case GENERAL -> StageName.GENERAL_ANALYSIS;
    };
  }

  private FailureClassificationOutput classification(
      FailureCategory category, ExecutionAssessment assessment) {
    return new FailureClassificationOutput(category, assessment, 0.7, "r");
  }

  private SpecializedAnalysisOutput specializedOutput() {
    return new SpecializedAnalysisOutput(
        "summary",
        List.of(EvidenceField.SAGA_STATUS),
        List.of("hypothesis"),
        List.of("unverifiable"),
        List.of("check logs"),
        0.6);
  }

  private ExecutionAnalysisOutput executionOutput(String status) {
    return new ExecutionAnalysisOutput(
        status,
        List.of("STARTED", "INVENTORY_PENDING"),
        "summary",
        new DataCompleteness(true, false, false, false, List.of("limitation")));
  }

  private SagaSnapshot sagaSnapshot(String status, String cancellationReason) {
    return new SagaSnapshot(
        UUID.randomUUID(),
        "order-1",
        "product-A",
        1,
        status,
        cancellationReason,
        Instant.now(),
        Instant.now(),
        List.of("STARTED", "INVENTORY_PENDING"));
  }
}
