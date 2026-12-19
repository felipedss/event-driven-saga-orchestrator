package com.platform.saga.orchestrator.ai.workflow.routing.analysis;

import com.platform.saga.orchestrator.ai.workflow.promptchain.stage.PromptChainStage;
import com.platform.saga.orchestrator.ai.workflow.promptchain.stage.StageName;
import java.util.Set;

class InventoryAnalysisStageTest extends SpecializedAnalysisStageTestBase {

  @Override
  protected PromptChainStage<SpecializedAnalysisInput, SpecializedAnalysisOutput> stage() {
    return new InventoryAnalysisStage(aiModelClient);
  }

  @Override
  protected StageName expectedStageName() {
    return StageName.INVENTORY_ANALYSIS;
  }

  @Override
  protected Set<EvidenceField> providedEvidence() {
    return InventoryAnalysisStage.PROVIDED_EVIDENCE;
  }
}
