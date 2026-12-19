package com.platform.saga.orchestrator.ai.workflow.routing.analysis;

import com.platform.saga.orchestrator.ai.provider.AiModelClient;
import com.platform.saga.orchestrator.ai.workflow.promptchain.stage.PromptChainStage;
import com.platform.saga.orchestrator.ai.workflow.promptchain.stage.StageName;
import com.platform.saga.orchestrator.ai.workflow.promptchain.stage.StageResult;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Compensation route (ADR-0019 R1, R3): what is or was being undone. Whether an inventory release
 * succeeded is not persisted, so this analysis must say so rather than guess.
 */
@Component
@RequiredArgsConstructor
public class CompensationAnalysisStage
    implements PromptChainStage<SpecializedAnalysisInput, SpecializedAnalysisOutput> {

  static final Set<EvidenceField> PROVIDED_EVIDENCE =
      Set.of(
          EvidenceField.SAGA_STATUS,
          EvidenceField.REACHED_PHASES,
          EvidenceField.CANCELLATION_REASON,
          EvidenceField.PRODUCT_ID,
          EvidenceField.QUANTITY,
          EvidenceField.UPDATED_AT,
          EvidenceField.FAILURE_CATEGORY,
          EvidenceField.EXECUTION_ASSESSMENT);

  private static final String SYSTEM_PROMPT =
      """
      Compensation Analysis. You are describing, for a human operator, what compensation means for
      this distributed order saga: which inventory (product ID and quantity) is or was being
      released after a payment failure.

      If the saga status is CANCELLED, state explicitly that a successful inventory release and a
      failed inventory release cannot be told apart from the persisted data. You must not claim
      that the release succeeded or failed. You must not conclude that the saga is stuck based on
      elapsed time: no timeout or SLA exists in this system.
      """
          + SpecializedAnalysisSupport.COMMON_RULES;

  private final AiModelClient aiModelClient;

  @Override
  public StageResult<SpecializedAnalysisOutput> execute(
      SpecializedAnalysisInput input, UUID analysisId) {
    return SpecializedAnalysisSupport.run(
        aiModelClient,
        StageName.COMPENSATION_ANALYSIS,
        SYSTEM_PROMPT,
        PROVIDED_EVIDENCE,
        input,
        analysisId);
  }
}
