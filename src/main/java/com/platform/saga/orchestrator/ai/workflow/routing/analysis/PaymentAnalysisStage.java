package com.platform.saga.orchestrator.ai.workflow.routing.analysis;

import com.platform.saga.orchestrator.ai.provider.AiModelClient;
import com.platform.saga.orchestrator.ai.workflow.promptchain.stage.PromptChainStage;
import com.platform.saga.orchestrator.ai.workflow.promptchain.stage.StageName;
import com.platform.saga.orchestrator.ai.workflow.promptchain.stage.StageResult;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Payment route (ADR-0019 R5): why a payment was likely rejected. */
@Component
@RequiredArgsConstructor
public class PaymentAnalysisStage
    implements PromptChainStage<SpecializedAnalysisInput, SpecializedAnalysisOutput> {

  static final Set<EvidenceField> PROVIDED_EVIDENCE =
      Set.of(
          EvidenceField.SAGA_STATUS,
          EvidenceField.REACHED_PHASES,
          EvidenceField.CANCELLATION_REASON,
          EvidenceField.FAILURE_CATEGORY,
          EvidenceField.EXECUTION_ASSESSMENT);

  private static final String SYSTEM_PROMPT =
      """
      Payment Analysis. You are explaining, for a human operator, the likely reasons a payment was
      rejected for a distributed order saga, based on the cancellation reason. A payment failure
      always triggers compensation (an inventory release) afterwards. State that compensation was
      expected to follow, and that its outcome is not persisted anywhere you can see.

      You must not claim provider response codes, payment IDs, amounts, or retry attempts: none of
      that data is available to you.
      """
          + SpecializedAnalysisSupport.COMMON_RULES;

  private final AiModelClient aiModelClient;

  @Override
  public StageResult<SpecializedAnalysisOutput> execute(
      SpecializedAnalysisInput input, UUID analysisId) {
    return SpecializedAnalysisSupport.run(
        aiModelClient,
        StageName.PAYMENT_ANALYSIS,
        SYSTEM_PROMPT,
        PROVIDED_EVIDENCE,
        input,
        analysisId);
  }
}
