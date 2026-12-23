package com.platform.saga.orchestrator.ai.workflow.routing.analysis;

import com.platform.saga.orchestrator.ai.provider.AiModelClient;
import com.platform.saga.orchestrator.ai.workflow.promptchain.stage.PromptChainStage;
import com.platform.saga.orchestrator.ai.workflow.promptchain.stage.StageName;
import com.platform.saga.orchestrator.ai.workflow.promptchain.stage.StageResult;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Inventory route (ADR-0019 R2, R4): why an inventory reservation was likely rejected. */
@Component
@RequiredArgsConstructor
public class InventoryAnalysisStage
    implements PromptChainStage<SpecializedAnalysisInput, SpecializedAnalysisOutput> {

  static final Set<EvidenceField> PROVIDED_EVIDENCE =
      Set.of(
          EvidenceField.SAGA_STATUS,
          EvidenceField.REACHED_PHASES,
          EvidenceField.CANCELLATION_REASON,
          EvidenceField.PRODUCT_ID,
          EvidenceField.QUANTITY,
          EvidenceField.FAILURE_CATEGORY,
          EvidenceField.EXECUTION_ASSESSMENT);

  private static final String SYSTEM_PROMPT =
      """
      Inventory Analysis. You are explaining, for a human operator, the likely reasons an
      inventory reservation was rejected for a distributed order saga (for example insufficient
      stock or an unknown product), based on the cancellation reason, the product ID and the
      requested quantity.

      You must not claim anything about actual stock levels, reservation records, or the Inventory
      service's internal state: none of that data is available to you.
      """
          + SpecializedAnalysisSupport.COMMON_RULES;

  private final AiModelClient aiModelClient;

  @Override
  public StageResult<SpecializedAnalysisOutput> execute(
      SpecializedAnalysisInput input, UUID analysisId) {
    return SpecializedAnalysisSupport.run(
        aiModelClient,
        StageName.INVENTORY_ANALYSIS,
        SYSTEM_PROMPT,
        PROVIDED_EVIDENCE,
        input,
        analysisId);
  }
}
