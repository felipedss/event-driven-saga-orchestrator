package com.platform.saga.orchestrator.ai.workflow.routing.analysis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.platform.saga.orchestrator.ai.model.SagaSnapshot;
import com.platform.saga.orchestrator.ai.provider.AiModelClient;
import com.platform.saga.orchestrator.ai.provider.AiModelException;
import com.platform.saga.orchestrator.ai.provider.AiModelResponse;
import com.platform.saga.orchestrator.ai.provider.AiRequest;
import com.platform.saga.orchestrator.ai.workflow.promptchain.stage.PromptChainStage;
import com.platform.saga.orchestrator.ai.workflow.promptchain.stage.StageName;
import com.platform.saga.orchestrator.ai.workflow.promptchain.stage.StageResult;
import com.platform.saga.orchestrator.ai.workflow.promptchain.stage.StageStatus;
import com.platform.saga.orchestrator.ai.workflow.promptchain.stage.classification.ExecutionAssessment;
import com.platform.saga.orchestrator.ai.workflow.promptchain.stage.classification.FailureCategory;
import com.platform.saga.orchestrator.ai.workflow.promptchain.stage.classification.FailureClassificationOutput;
import com.platform.saga.orchestrator.ai.workflow.promptchain.stage.execution.DataCompleteness;
import com.platform.saga.orchestrator.ai.workflow.promptchain.stage.execution.ExecutionAnalysisOutput;
import com.platform.saga.orchestrator.ai.workflow.routing.AnalysisRoute;
import com.platform.saga.orchestrator.ai.workflow.routing.RoutingDecision;
import com.platform.saga.orchestrator.ai.workflow.routing.RoutingRule;
import java.net.SocketTimeoutException;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * The behavior every specialized stage must share. Each concrete subclass supplies its stage, its
 * {@link StageName} and its evidence set; the per-route difference that matters — which facts reach
 * the model — is asserted against that set.
 */
@ExtendWith(MockitoExtension.class)
abstract class SpecializedAnalysisStageTestBase {

  @Mock protected AiModelClient aiModelClient;

  protected static final UUID ANALYSIS_ID = UUID.randomUUID();

  protected abstract PromptChainStage<SpecializedAnalysisInput, SpecializedAnalysisOutput> stage();

  protected abstract StageName expectedStageName();

  protected abstract Set<EvidenceField> providedEvidence();

  @Test
  void execute_succeeds_withTelemetry() {
    SpecializedAnalysisOutput output = validOutput(List.of(EvidenceField.SAGA_STATUS));
    stubResponse(output);

    StageResult<SpecializedAnalysisOutput> result = stage().execute(input(), ANALYSIS_ID);

    assertThat(result.isSuccess()).isTrue();
    assertThat(result.stageName()).isEqualTo(expectedStageName());
    assertThat(result.output()).isEqualTo(output);
    assertThat(result.telemetry().model()).isEqualTo("gpt-4o-mini");
  }

  @Test
  void execute_returnsValidationFailed_whenCitingEvidenceNotProvided() {
    List<EvidenceField> notProvided =
        java.util.Arrays.stream(EvidenceField.values())
            .filter(field -> !providedEvidence().contains(field))
            .toList();
    if (notProvided.isEmpty()) {
      return; // General receives every field; nothing it could cite is foreign to it.
    }
    stubResponse(validOutput(List.of(EvidenceField.SAGA_STATUS, notProvided.get(0))));

    var result = stage().execute(input(), ANALYSIS_ID);

    assertThat(result.status()).isEqualTo(StageStatus.VALIDATION_FAILED);
    assertThat(result.errorMessage()).contains(notProvided.get(0).name());
  }

  @Test
  void execute_returnsValidationFailed_whenEvidenceUsedIsEmpty() {
    stubResponse(validOutput(List.of()));

    assertThat(stage().execute(input(), ANALYSIS_ID).status())
        .isEqualTo(StageStatus.VALIDATION_FAILED);
  }

  @Test
  void execute_returnsValidationFailed_whenUnverifiableAspectsIsEmpty() {
    stubResponse(
        new SpecializedAnalysisOutput(
            "summary", List.of(EvidenceField.SAGA_STATUS), List.of(), List.of(), List.of(), 0.5));

    assertThat(stage().execute(input(), ANALYSIS_ID).status())
        .isEqualTo(StageStatus.VALIDATION_FAILED);
  }

  @Test
  void execute_returnsValidationFailed_whenConfidenceOutOfRange() {
    stubResponse(
        new SpecializedAnalysisOutput(
            "summary",
            List.of(EvidenceField.SAGA_STATUS),
            List.of(),
            List.of("unverifiable"),
            List.of(),
            1.5));

    assertThat(stage().execute(input(), ANALYSIS_ID).status())
        .isEqualTo(StageStatus.VALIDATION_FAILED);
  }

  @Test
  void execute_returnsTimeout_whenProviderTimesOut() {
    when(aiModelClient.generate(any(), eq(SpecializedAnalysisOutput.class)))
        .thenThrow(new AiModelException("timed out", new SocketTimeoutException("read timed out")));

    assertThat(stage().execute(input(), ANALYSIS_ID).status()).isEqualTo(StageStatus.TIMEOUT);
  }

  @Test
  void execute_returnsProviderError_whenProviderFails() {
    when(aiModelClient.generate(any(), eq(SpecializedAnalysisOutput.class)))
        .thenThrow(new AiModelException("boom"));

    assertThat(stage().execute(input(), ANALYSIS_ID).status())
        .isEqualTo(StageStatus.PROVIDER_ERROR);
  }

  @Test
  void execute_returnsUnexpectedError_ratherThanThrowing() {
    when(aiModelClient.generate(any(), eq(SpecializedAnalysisOutput.class)))
        .thenThrow(new IllegalStateException("bug"));

    assertThat(stage().execute(input(), ANALYSIS_ID).status())
        .isEqualTo(StageStatus.UNEXPECTED_ERROR);
  }

  @Test
  void execute_sendsOnlyThisRoutesEvidence_withTheSharedSchema() {
    stubResponse(validOutput(List.of(EvidenceField.SAGA_STATUS)));

    stage().execute(input(), ANALYSIS_ID);

    ArgumentCaptor<AiRequest> captor = ArgumentCaptor.forClass(AiRequest.class);
    verify(aiModelClient).generate(captor.capture(), eq(SpecializedAnalysisOutput.class));
    AiRequest request = captor.getValue();
    for (EvidenceField field : EvidenceField.values()) {
      if (providedEvidence().contains(field)) {
        assertThat(request.userPrompt()).contains(field.name() + ":");
      } else {
        assertThat(request.userPrompt()).doesNotContain(field.name() + ":");
      }
    }
    assertThat(request.userPrompt()).contains("Known data limitations: [limitation]");
    assertThat(request.systemPrompt()).contains("Never recommend retrying");
    assertThat(request.outputJsonSchema()).isSameAs(SpecializedAnalysisOutput.JSON_SCHEMA);
  }

  protected void stubResponse(SpecializedAnalysisOutput output) {
    when(aiModelClient.generate(any(), eq(SpecializedAnalysisOutput.class)))
        .thenReturn(new AiModelResponse<>(output, "{}", 100, 50, 200L, "gpt-4o-mini", "openai"));
  }

  protected static SpecializedAnalysisOutput validOutput(List<EvidenceField> evidenceUsed) {
    return new SpecializedAnalysisOutput(
        "summary",
        evidenceUsed,
        List.of("hypothesis"),
        List.of("release outcome is not persisted"),
        List.of("check service logs for order-1"),
        0.6);
  }

  protected static SpecializedAnalysisInput input() {
    SagaSnapshot saga =
        new SagaSnapshot(
            UUID.randomUUID(),
            "order-1",
            "product-A",
            3,
            "CANCELLED",
            "Insufficient stock",
            Instant.parse("2026-01-01T10:00:00Z"),
            Instant.parse("2026-01-01T10:00:05Z"),
            List.of("STARTED", "INVENTORY_PENDING", "CANCELLED"));
    ExecutionAnalysisOutput executionAnalysis =
        new ExecutionAnalysisOutput(
            "CANCELLED",
            saga.reachedPhases(),
            "narrative",
            new DataCompleteness(true, false, false, false, List.of("limitation")));
    FailureClassificationOutput classification =
        new FailureClassificationOutput(
            FailureCategory.INVENTORY_FAILURE, ExecutionAssessment.TERMINAL_FAILURE, 0.8, "r");
    RoutingDecision routing =
        new RoutingDecision(
            AnalysisRoute.INVENTORY, RoutingRule.CATEGORY_INVENTORY_FAILURE, List.of());
    return new SpecializedAnalysisInput(saga, executionAnalysis, classification, routing);
  }
}
