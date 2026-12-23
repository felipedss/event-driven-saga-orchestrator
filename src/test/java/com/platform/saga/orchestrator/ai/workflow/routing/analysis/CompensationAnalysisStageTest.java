package com.platform.saga.orchestrator.ai.workflow.routing.analysis;

import com.platform.saga.orchestrator.ai.workflow.promptchain.stage.PromptChainStage;
import com.platform.saga.orchestrator.ai.workflow.promptchain.stage.StageName;
import java.util.Set;

class CompensationAnalysisStageTest extends SpecializedAnalysisStageTestBase {

  @Override
  protected PromptChainStage<SpecializedAnalysisInput, SpecializedAnalysisOutput> stage() {
    return new CompensationAnalysisStage(aiModelClient);
  }

  @Override
  protected StageName expectedStageName() {
    return StageName.COMPENSATION_ANALYSIS;
  }

  @Override
  protected Set<EvidenceField> providedEvidence() {
    return CompensationAnalysisStage.PROVIDED_EVIDENCE;
  }
}
