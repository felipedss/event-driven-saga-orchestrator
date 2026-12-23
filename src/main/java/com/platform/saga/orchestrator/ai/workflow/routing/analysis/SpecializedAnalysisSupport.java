package com.platform.saga.orchestrator.ai.workflow.routing.analysis;

import com.platform.saga.orchestrator.ai.model.SagaSnapshot;
import com.platform.saga.orchestrator.ai.provider.AiModelClient;
import com.platform.saga.orchestrator.ai.provider.AiModelException;
import com.platform.saga.orchestrator.ai.provider.AiModelResponse;
import com.platform.saga.orchestrator.ai.provider.AiRequest;
import com.platform.saga.orchestrator.ai.workflow.promptchain.stage.StageName;
import com.platform.saga.orchestrator.ai.workflow.promptchain.stage.StageResult;
import com.platform.saga.orchestrator.ai.workflow.promptchain.stage.StageStatus;
import com.platform.saga.orchestrator.ai.workflow.promptchain.stage.StageTelemetry;
import java.net.SocketTimeoutException;
import java.util.Arrays;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;

/**
 * Provider-call, prompt-rendering and validation boilerplate shared by the four specialized stages.
 * Not a stage abstraction: each stage still owns its system prompt and its evidence set, which is
 * where the specialization lives.
 */
@Slf4j
final class SpecializedAnalysisSupport {

  /** Restated in every specialized system prompt. */
  static final String COMMON_RULES =
      """
      Rules that always apply:
      - You are given only a current-status snapshot of the saga and the outputs of two earlier
        analysis steps. There is no step-by-step event history, no DLQ contents, no retry count,
        no timeout signal and no access to other services' data.
      - Cite in evidenceUsed only the field labels given to you (for example SAGA_STATUS). Never
        cite a label you were not given.
      - unverifiableAspects must list what cannot be confirmed from the data given. With only a
        current-status snapshot there is always at least one such aspect.
      - Frame possible causes as hypotheses, not facts.
      - manualChecks are read-only investigations a human could perform (for example "look up the
        Inventory service logs for this orderId"). Never recommend retrying, compensating,
        forcing a status, or any other action on the system.
      """;

  private SpecializedAnalysisSupport() {}

  static StageResult<SpecializedAnalysisOutput> run(
      AiModelClient aiModelClient,
      StageName stageName,
      String systemPrompt,
      Set<EvidenceField> providedEvidence,
      SpecializedAnalysisInput input,
      UUID analysisId) {
    AiModelResponse<SpecializedAnalysisOutput> response;
    try {
      response =
          aiModelClient.generate(
              new AiRequest(
                  systemPrompt,
                  buildUserPrompt(providedEvidence, input),
                  SpecializedAnalysisOutput.JSON_SCHEMA),
              SpecializedAnalysisOutput.class);
    } catch (AiModelException e) {
      log.warn("[{}] {} provider call failed: {}", analysisId, stageName, e.getMessage());
      return StageResult.failure(stageName, classifyProviderFailure(e), e.getMessage(), null);
    } catch (Exception e) {
      log.error("[{}] {} stage failed unexpectedly", analysisId, stageName, e);
      return StageResult.failure(stageName, StageStatus.UNEXPECTED_ERROR, e.getMessage(), null);
    }

    StageTelemetry telemetry = telemetryFrom(response);
    SpecializedAnalysisOutput output = response.output();
    String violation = validate(providedEvidence, output);
    if (violation != null) {
      log.warn("[{}] {} output failed validation: {}", analysisId, stageName, violation);
      return StageResult.failure(stageName, StageStatus.VALIDATION_FAILED, violation, telemetry);
    }

    log.info(
        "[{}] {} succeeded, sagaId={}, model={}, latencyMs={}",
        analysisId,
        stageName,
        input.saga().sagaId(),
        telemetry.model(),
        telemetry.latencyMs());
    return StageResult.success(stageName, output, telemetry);
  }

  static String buildUserPrompt(
      Set<EvidenceField> providedEvidence, SpecializedAnalysisInput input) {
    return renderEvidence(providedEvidence, input) + "\n" + renderContext(input);
  }

  /** One {@code LABEL: value} line per provided field, in enum declaration order. */
  static String renderEvidence(
      Set<EvidenceField> providedEvidence, SpecializedAnalysisInput input) {
    return Arrays.stream(EvidenceField.values())
        .filter(providedEvidence::contains)
        .map(field -> field.name() + ": " + valueOf(field, input))
        .collect(Collectors.joining("\n", "Evidence:\n", "\n"));
  }

  /** Routing context and known data limitations — given to every route, never citable. */
  static String renderContext(SpecializedAnalysisInput input) {
    return """
        Routing rule applied: %s
        Routing notes: %s
        Known data limitations: %s
        """
        .formatted(
            input.routing().rule(),
            input.routing().notes().isEmpty() ? "none" : input.routing().notes(),
            input.executionAnalysis().dataCompleteness().limitations());
  }

  static String validate(Set<EvidenceField> providedEvidence, SpecializedAnalysisOutput output) {
    if (output.summary() == null || output.summary().isBlank()) {
      return "summary is missing";
    }
    if (output.confidence() < 0.0 || output.confidence() > 1.0) {
      return "confidence must be between 0.0 and 1.0, got " + output.confidence();
    }
    if (output.evidenceUsed() == null || output.evidenceUsed().isEmpty()) {
      return "evidenceUsed is empty — the analysis must cite the evidence it relied on";
    }
    for (EvidenceField field : output.evidenceUsed()) {
      if (!providedEvidence.contains(field)) {
        return "evidenceUsed cites " + field + ", which was not provided to this analysis";
      }
    }
    if (output.unverifiableAspects() == null || output.unverifiableAspects().isEmpty()) {
      return "unverifiableAspects is empty — a current-status snapshot always leaves something"
          + " unverifiable";
    }
    if (output.hypotheses() == null) {
      return "hypotheses is missing";
    }
    if (output.manualChecks() == null) {
      return "manualChecks is missing";
    }
    return null;
  }

  private static Object valueOf(EvidenceField field, SpecializedAnalysisInput input) {
    SagaSnapshot saga = input.saga();
    return switch (field) {
      case SAGA_STATUS -> saga.status();
      case REACHED_PHASES -> saga.reachedPhases();
      case CANCELLATION_REASON ->
          saga.cancellationReason() == null ? "none" : saga.cancellationReason();
      case PRODUCT_ID -> saga.productId();
      case QUANTITY -> saga.quantity();
      case CREATED_AT -> saga.createdAt();
      case UPDATED_AT -> saga.updatedAt();
      case EXECUTION_NARRATIVE -> input.executionAnalysis().narrativeSummary();
      case FAILURE_CATEGORY -> input.failureClassification().category();
      case EXECUTION_ASSESSMENT -> input.failureClassification().executionAssessment();
    };
  }

  private static StageStatus classifyProviderFailure(AiModelException e) {
    for (Throwable cause = e; cause != null; cause = cause.getCause()) {
      if (cause instanceof SocketTimeoutException) {
        return StageStatus.TIMEOUT;
      }
    }
    return StageStatus.PROVIDER_ERROR;
  }

  private static StageTelemetry telemetryFrom(AiModelResponse<?> response) {
    return new StageTelemetry(
        response.model(),
        response.provider(),
        response.latencyMs(),
        response.promptTokens(),
        response.completionTokens());
  }
}
